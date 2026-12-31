package cn.tanshao.albionmk1;

import static cn.tanshao.albionmk1.BladeState.Stage;

/** Client-only handoffs, measured on the same clock as TaCZ's animation runners. */
final class BladeClock {
    // An input may arrive part-way through the first server tick. Do not wait
    // out a long network stall or seek over the fifth cut's 42 ms sound cue.
    private static final long EARLY_LIMIT = 75_000_000L;
    private static final long LATE_LIMIT = 18_000_000L;
    private static final long MAX_SEEK = 33_000_000L;

    record Start(Stage stage, long offsetNs, boolean seamless) {
        String input() {
            String name = "lake_" + stage.clip();
            return seamless ? name + ":" + offsetNs : name;
        }
    }

    private Stage playing = Stage.OFF;
    private long started, epoch, gate;
    private Stage pending;

    void clear() {
        playing = Stage.OFF;
        pending = null;
    }

    boolean waiting() { return pending != null; }

    // Only the opening attack and its continuations use the artist's 60°
    // vertical lens. Use the same clock as the linked clips, including a
    // partial render frame already consumed by setAnimationProgress.
    float itemFov(float original, long now, long generation) {
        if (generation != epoch || (playing != Stage.ATTACK1 && !playing.linked())) return original;
        double frame = (now - started) * 30.0 / 1_000_000_000;
        int i = playing == Stage.ATTACK1 ? 0 : playing.ordinal() - Stage.ATTACK_CHAIN2.ordinal() + 1;
        double exit = playing == Stage.ATTACK_CHAIN5 ? 40 : Rules.INSTANCE.attacks().get(i).chain_at() * 30;
        double enter = i == 0 ? smooth(frame / 3) : 1;
        double weight = enter * (1 - smooth((frame - exit) / 7));
        return (float) (original + (60 - original) * weight);
    }

    private static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    private Start play(Stage next, long now, long generation, long offset, boolean seamless) {
        pending = null;
        playing = next;
        started = now - offset;
        epoch = generation;
        return new Start(next, offset, seamless);
    }

    // Only schedule an actual server-confirmed continuation. A standalone
    // attack after a late click has its own wind-up and keeps the normal fade.
    Start receive(Stage next, long now, long generation) {
        if (next.linked() && generation == epoch) {
            if (next == playing || next == pending) return null;
            int index = next.ordinal() - Stage.ATTACK_CHAIN2.ordinal();
            Stage from = index == 0 ? Stage.ATTACK1 : Stage.values()[next.ordinal() - 1];
            if (playing == from) {
                Double at = Rules.INSTANCE.attacks().get(index).chain_at();
                if (at != null) {
                    gate = started + Math.round(at * 1_000_000_000L);
                    long delta = now - gate;
                    if (delta >= -EARLY_LIMIT && delta <= LATE_LIMIT) {
                        pending = next;
                        return advance(now, generation);
                    }
                }
            }
        }
        return play(next, now, generation, 0, false);
    }

    Start advance(long now, long generation) {
        if (pending == null) return null;
        long delta = now - gate;
        if (generation != epoch || delta > EARLY_LIMIT) {
            // A reset or long frame invalidates the old clock. Start once
            // with a normal blend, so no attack or sound is lost.
            return play(pending, now, generation, 0, false);
        }
        if (delta < 0) return null;
        return play(pending, now, generation, Math.min(delta, MAX_SEEK), true);
    }
}
