package cn.tanshao.albionmk1;

import java.util.Locale;
import java.util.function.Consumer;

/** One strike per stage, with buffered handoffs on the original BB combo clock. */
final class BladeState {
    enum Stage {
        OFF, DRAW, IDLE, INSPECT, SHEATHE0,
        ATTACK1, ATTACK2, ATTACK3, ATTACK4, ATTACK5,
        ATTACK_CHAIN2, ATTACK_CHAIN3, ATTACK_CHAIN4, ATTACK_CHAIN5;

        String clip() { return name().toLowerCase(Locale.ROOT); }
        boolean attacking() { return ordinal() >= ATTACK1.ordinal(); }
        boolean linked() { return ordinal() >= ATTACK_CHAIN2.ordinal(); }
        boolean closing() { return this == SHEATHE0; }
    }

    private final Consumer<Stage> announce;
    private final Consumer<Rules.Attack> strike;
    private final Rules rules;
    private Stage stage = Stage.OFF;
    // A repeated player attack inside vanilla's ten-tick hurt window
    // only contributes the difference from the previous damage. Avoid
    // that overlap locally without touching the target's invulnerability.
    private static final int HIT_INTERVAL = 10;
    private int repeatDelay;
    private int age;
    private int combo;
    private int held;
    private boolean buffered;
    private boolean stowing;
    private boolean hit;

    BladeState(Rules rules, Consumer<Stage> announce, Consumer<Rules.Attack> strike) {
        this.rules = rules;
        this.announce = announce;
        this.strike = strike;
        enter(Stage.DRAW);
    }

    Stage stage() { return stage; }
    int age() { return age; }

    private void enter(Stage next) {
        stage = next;
        age = 0;
        hit = buffered = false;
        announce.accept(stage);
    }

    void input(Mk1.Action action) {
        if (stage == Stage.OFF || stage.closing()) return;
        switch (action) {
            case TOGGLE -> {
                stowing = true;
                held = 0;
                buffered = false;
                if (stage == Stage.IDLE || stage == Stage.INSPECT) enter(Stage.SHEATHE0);
            }
            case INSPECT -> {
                if (stage == Stage.IDLE && !stowing) {
                    combo = held = 0;
                    enter(Stage.INSPECT);
                }
            }
            case PRESS, HOLD -> {
                if (stowing) return;
                // Expire a missing mouse-up packet. Holding renews the lease every five ticks.
                held = 8;
                if (stage == Stage.IDLE || stage == Stage.INSPECT) attack();
                else if (action == Mk1.Action.PRESS && stage.attacking() &&
                        age >= Rules.ticks(current().buffer())) buffered = true;
            }
            case RELEASE -> held = 0;
            default -> {}
        }
    }

    private void attack() {
        combo = combo % rules.attacks().size() + 1;
        enter(Stage.values()[Stage.ATTACK1.ordinal() + combo - 1]);
    }

    private Rules.Attack current() { return rules.attacks().get(combo - 1); }

    void tick() {
        if (stage == Stage.OFF) return;
        age++;
        if (held > 0) held--;
        if (repeatDelay > 0) repeatDelay--;
        if (stage == Stage.IDLE) {
            if (age >= Rules.ticks(rules.combo_grace())) combo = 0;
            return;
        }
        if (stage.attacking()) {
            var spec = current();
            int contact = stage.linked() ? (int) Math.round(spec.chain_hit() * 20) : Rules.ticks(spec.hit());
            if (!hit && repeatDelay == 0 && age >= contact) {
                hit = true;
                repeatDelay = HIT_INTERVAL;
                strike.accept(spec);
            }
            // The short branch exists only at the matching pose. A late click
            // completes this recovery and plays the next full standalone take.
            if (!stowing && hit && (buffered || held > 0) && spec.chain_at() != null &&
                    (stage == Stage.ATTACK1 || stage.linked()) && age == Rules.ticks(spec.chain_at())) {
                combo++;
                enter(Stage.values()[Stage.ATTACK_CHAIN2.ordinal() + combo - 2]);
                return;
            }
        }
        if (age < Rules.ticks(rules.durations().get(stage.clip()))) return;
        if (stage.closing()) enter(Stage.OFF);
        else if (stowing) enter(Stage.SHEATHE0);
        else if (buffered || held > 0) attack();
        else enter(Stage.IDLE);
    }
}
