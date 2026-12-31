package cn.tanshao.albionmk1;

import com.tacz.guns.client.model.bedrock.BedrockPart;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static cn.tanshao.albionmk1.BladeState.Stage.*;
import static cn.tanshao.albionmk1.Mk1.Action.HOLD;
import static cn.tanshao.albionmk1.Mk1.Action.PRESS;
import static cn.tanshao.albionmk1.Mk1.Action.RELEASE;
import static cn.tanshao.albionmk1.Mk1.Action.TOGGLE;

/** Runs without a game or network, against the exact rule file bundled by the exporter. */
public final class BladeStateChecks {
    private final List<BladeState.Stage> stages = new ArrayList<>();
    private final List<Float> hits = new ArrayList<>();
    private final BladeState blade = new BladeState(Rules.INSTANCE, stages::add, cut -> hits.add(cut.damage()));

    private void check(boolean ok) {
        if (!ok) throw new AssertionError(stages + " at " + blade.age() + ", damage " + hits);
    }

    private void ticks(int n) {
        for (int i = 0; i < n; ++i) blade.tick();
    }

    private void tap() {
        blade.input(PRESS);
        blade.input(RELEASE);
    }

    private void draw() {
        ticks(57);
        check(blade.stage() == DRAW);
        ticks(1);
        check(blade.stage() == IDLE);
    }

    private void continuous() {
        draw();
        blade.input(PRESS);
        var expected = List.of(7, 17, 30, 40, 50);
        for (int i = 1; i <= 78; i++) {
            if (i % 5 == 0 && i < 50) blade.input(HOLD);
            if (i == 51) blade.input(RELEASE);
            blade.tick();
            int count = 0;
            for (var at : expected) if (i >= at) count++;
            check(hits.size() == count);
        }
        check(hits.equals(List.of(8f, 9f, 8f, 9f, 12f)));
        check(stages.equals(List.of(DRAW, IDLE, ATTACK1, ATTACK_CHAIN2, ATTACK_CHAIN3,
                                    ATTACK_CHAIN4, ATTACK_CHAIN5, IDLE)));
    }

    private void playbackClock() {
        final long ms = 1_000_000L;
        var clock = new BladeClock();
        var next = List.of(ATTACK_CHAIN2, ATTACK_CHAIN3, ATTACK_CHAIN4, ATTACK_CHAIN5);
        // Observed server messages in a 60p recording. Press arrived part-way
        // through a tick. Gates must stay on the 30 fps author's timeline.
        long[] receive = {4050, 4642, 5136, 5787};
        long[] gate = {4085, 4685, 5185, 5835};
        long[] render = {4088, 4696, 5198, 5846};
        check(clock.receive(ATTACK1, 3535 * ms, 1).input().equals("lake_attack1"));
        for (int i = 0; i < next.size(); ++i) {
            var target = next.get(i);
            check(clock.receive(target, receive[i] * ms, 1) == null);
            check(clock.waiting() && clock.advance(gate[i] * ms - 1, 1) == null);
            var start = clock.advance(render[i] * ms, 1);
            long offset = (render[i] - gate[i]) * ms;
            check(start.stage() == target && start.offsetNs() == offset);
            check(start.input().equals("lake_" + target.clip() + ":" + offset));
            // Rendering the shadow camera or receiving the stage twice
            // cannot restart the same cut or retrigger its sounds.
            check(!clock.waiting() && clock.advance(render[i] * ms, 1) == null);
            check(clock.receive(target, render[i] * ms, 1) == null);
        }
        check(!clock.receive(IDLE, 7500 * ms, 1).seamless());
    }

    private void comboCamera() {
        var clock = new BladeClock();
        long ms = 1_000_000L;
        long start = 1500 * ms;
        clock.receive(ATTACK1, start, 7);
        near(clock.itemFov(70, start, 7), 70, "opening lens");
        near(clock.itemFov(70, start + 25 * ms, 7), 68.4375f, "smooth entry");
        near(clock.itemFov(70, start + 50 * ms, 7), 65, "entry midpoint");
        near(clock.itemFov(70, start + 100 * ms, 7), 60, "full lens");
        near(clock.itemFov(70, start + 100 * ms, 8), 70, "reset");
        long[] gates = {550, 600, 500, 650};
        var next = List.of(ATTACK_CHAIN2, ATTACK_CHAIN3, ATTACK_CHAIN4, ATTACK_CHAIN5);
        for (int i = 0; i <= gates.length; i++) {
            long exit = start + (i == gates.length ? 1_333_333_333L : gates[i] * ms);
            near(clock.itemFov(70, exit, 7), 60, "gate");
            near(clock.itemFov(70, exit + 116_666_667L, 7), 65, "return midpoint");
            near(clock.itemFov(70, exit + 233_333_334L, 7), 70, "recovered");
            if (i == gates.length) break;
            check(clock.receive(next.get(i), exit - 30 * ms, 7) == null);
            near(clock.itemFov(70, exit - ms, 7), 60, "queued");
            check(clock.advance(exit + 12 * ms, 7).offsetNs() == 12 * ms);
            near(clock.itemFov(70, exit + 12 * ms, 7), 60, "no zoom pulse");
            start = exit;
        }
        clock.clear();
        near(clock.itemFov(70, start + ms, 7), 70, "cleared");
        for (var stage : List.of(DRAW, IDLE, INSPECT, SHEATHE0, ATTACK2, ATTACK3, ATTACK4, ATTACK5)) {
            clock.receive(stage, start, 7);
            near(clock.itemFov(68, start + 250 * ms, 7), 68, "unrelated " + stage);
        }
    }

    private void playbackInterruptions() {
        final long ms = 1_000_000L;
        var clock = new BladeClock();
        for (var stage : List.of(OFF, SHEATHE0, ATTACK2, IDLE, DRAW)) {
            clock.receive(ATTACK1, 0, 1);
            check(clock.receive(ATTACK_CHAIN2, 510 * ms, 1) == null);
            check(!clock.receive(stage, 530 * ms, 1).seamless());
            check(!clock.waiting() && clock.advance(550 * ms, 1) == null);
        }
        clock.receive(ATTACK1, 0, 1);
        clock.receive(ATTACK_CHAIN2, 510 * ms, 1);
        clock.clear();
        check(!clock.waiting() && clock.advance(580 * ms, 1) == null);
        clock.receive(ATTACK1, 0, 1);
        check(clock.receive(ATTACK_CHAIN2, 550 * ms, 1).input().equals("lake_attack_chain2:0"));
        check(!clock.receive(ATTACK_CHAIN3, 1190 * ms, 1).seamless());
        check(!clock.receive(ATTACK_CHAIN4, 1500 * ms, 1).seamless());
        check(clock.receive(ATTACK_CHAIN5, 2120 * ms, 1) == null);
        var slowFrame = clock.advance(2200 * ms, 1);
        check(slowFrame.seamless() && slowFrame.offsetNs() < 42 * ms);
        clock.receive(ATTACK1, 0, 2);
        clock.receive(ATTACK_CHAIN2, 510 * ms, 2);
        check(!clock.advance(710 * ms, 2).seamless());
        clock.receive(ATTACK_CHAIN3, 1300 * ms, 2);
        check(!clock.advance(0, 3).seamless() && !clock.waiting());
    }

    private void buffering() {
        draw();
        tap();
        ticks(6);
        tap(); // Too early.
        ticks(4);
        check(blade.stage() == ATTACK1);
        tap();
        tap();
        ticks(1);
        check(blade.stage() == ATTACK_CHAIN2);
        ticks(34);
        check(blade.stage() == IDLE && hits.size() == 2);
        ticks(14);
        tap();
        check(blade.stage() == ATTACK1);
    }

    private void missingRelease() {
        draw();
        blade.input(PRESS);
        ticks(35);
        check(blade.stage() == IDLE && hits.equals(List.of(8f)));
        ticks(14);
        tap();
        check(blade.stage() == ATTACK1);
    }

    private void cancel(int strike) {
        draw();
        for (int i = 1; i <= strike; i++) {
            tap();
            check(blade.stage().clip().equals("attack" + i));
            if (i == strike) blade.input(TOGGLE);
            ticks(Rules.ticks(Rules.INSTANCE.durations().get("attack" + i)) - 1);
            check(blade.stage().attacking());
            ticks(1);
        }
        check(blade.stage() == SHEATHE0);
        blade.input(PRESS);
        ticks(53);
        check(blade.stage() == OFF && hits.size() == strike);
    }

    private void stowDuringDraw() {
        blade.input(TOGGLE);
        blade.input(PRESS);
        ticks(58);
        check(blade.stage() == SHEATHE0);
        ticks(53);
        check(blade.stage() == OFF && hits.isEmpty());
    }

    private void inspect() {
        draw();
        blade.input(Mk1.Action.INSPECT);
        ticks(244);
        check(blade.stage() == INSPECT);
        ticks(1);
        check(blade.stage() == IDLE && hits.isEmpty());
        blade.input(Mk1.Action.INSPECT);
        ticks(100);
        tap();
        check(blade.stage() == ATTACK1);
        ticks(35);
        blade.input(TOGGLE);
        check(blade.stage() == SHEATHE0);
    }

    private static void near(float value, float target, String message) {
        if (!Float.isFinite(value) || Math.abs(value - target) > .001f) throw new AssertionError(message + ": " + value + " != " + target);
    }

    /** A shadow pass may draw the player's third-person sword immediately before
     * the first-person animation. TaCZ only resets the animation quaternion. */
    private static void folding() {
        var parts = new HashMap<String, BedrockPart>();
        for (String clip : List.of("draw", "sheathe0")) {
            float swap = Optics.VISUALS.getAsJsonObject("third_person").getAsJsonObject(clip)
                    .get("gun_switch").getAsFloat();
            if (swap <= 0 || swap > 2.6f) throw new AssertionError("Invalid transfer time");
            float t = clip.equals("draw") ? 0f : 2.63f;
            for (int pass = 0; pass < 2; pass++) {
                SwordVisuals.applyMechanism(clip, t, n -> parts.computeIfAbsent(n, BedrockPart::new));
                for (String side : List.of("top", "bottom")) {
                    var hinge = parts.get("lake_wing_" + side);
                    near(hinge.xRot, hinge.getInitRotX(), clip + " leaked into " + side + " bind rotation");
                    float angle = 2 * (float) Math.toDegrees(Math.atan2(hinge.additionalQuaternion.x,
                            hinge.additionalQuaternion.w));
                    near(angle, side.equals("top") ? 77.5f : -77.5f, clip + " fold " + side);
                    hinge.additionalQuaternion.identity();
                    near(hinge.xRot, 0f, clip + " residual fold");
                }
                near(parts.get("lake_middle").offsetZ * 16, -7.55f, clip + " middle");
                near(parts.get("lake_tail").offsetZ * 16, -15.49f, clip + " tail");
                near(parts.get("lake_blade").zScale, 0f, clip + " blade");
            }
        }
        for (var key : List.of("draw", "inspect", "sheathe0")) {
            var times = switch (key) {
                case "draw" -> new float[]{1.8f, 2.0f};
                case "inspect" -> new float[]{8.1f, 11.2f};
                default -> new float[]{.6f, .1f};
            };
            SwordVisuals.applyMechanism(key, times[0], parts::get);
            near(parts.get("lake_blade").zScale, 0, key + " dark");
            SwordVisuals.applyMechanism(key, times[1], parts::get);
            near(parts.get("lake_blade").zScale, 1, key + " bright");
        }
        SwordVisuals.applyMechanism("idle", 0, parts::get);
        near(parts.get("lake_middle").offsetZ, 0f, "idle middle");
        near(parts.get("lake_tail").offsetZ, 0f, "idle tail");
        near(parts.get("lake_blade").zScale, 1f, "idle blade");
    }

    public static void main(String[] args) {
        new BladeStateChecks().continuous();
        new BladeStateChecks().playbackClock();
        new BladeStateChecks().comboCamera();
        new BladeStateChecks().playbackInterruptions();
        new BladeStateChecks().buffering();
        new BladeStateChecks().missingRelease();
        for (int i = 1; i <= 5; i++) new BladeStateChecks().cancel(i);
        new BladeStateChecks().stowDuringDraw();
        new BladeStateChecks().inspect();
        folding();
        System.out.println("Passed five solo cuts, linked chain, recovery, inspection and stock handoffs");
    }
}
