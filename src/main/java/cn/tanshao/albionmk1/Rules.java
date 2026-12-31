package cn.tanshao.albionmk1;

import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Read the server copy of the original MK1 timings, never the client's display data. */
record Rules(Map<String, Double> durations, double combo_grace, List<Attack> attacks, List<String> guns) {
    static final Rules INSTANCE = load();

    record Attack(double hit, double buffer, float damage, double reach, double range_angle,
                  double knockback, Double chain_at, Double chain_hit) {}

    static int ticks(double seconds) {
        return (int) Math.ceil(seconds * 20 - 1e-7);
    }

    private static Rules load() {
        try (var in = new InputStreamReader(Objects.requireNonNull(
                Rules.class.getResourceAsStream("/mk1_rules.json")), StandardCharsets.UTF_8)) {
            return new Gson().fromJson(in, Rules.class);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read MK1 rules", e);
        }
    }
}
