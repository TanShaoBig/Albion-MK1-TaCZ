package cn.tanshao.albionmk1;

import com.google.gson.Gson;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Immutable across resource reloads. Indexed by attachment ID and zoom slot, not by power. */
record OpticData(Map<String, Profile> scopes, Profile ironSight, Set<String> lasers,
                 Map<String, float[]> barrels, float[] root, float[] pivot, float[] iron,
                 float movement, float reference, float reloadScale, float modelFov,
                 Map<String, Clip> clips, Map<String, Float> reloadRates) {
    static final OpticData DATA = load();

    record Eye(float x, float y, float z, float radius, float relief, boolean tube, float roll) {}

    record Profile(float[] zoom, int[] views, float[] fov, Eye[] eyes, String[] presets,
                   float reticleStart, float kick, float grain, float scanline, float contrast,
                   float intensity, Float movement, boolean rearWindow, Profile folded,
                   Profile laser, boolean laserAim) {
        int slot(int number) { return Math.floorMod(number, zoom.length); }
        Profile effective(boolean deployed) { return !deployed && folded != null ? folded : this; }
        Profile view(boolean deployed, boolean laserAim) {
            var selected = effective(deployed);
            return laserAim ? selected.laser : selected;
        }
        // An inactive window must never write the optical stencil. In
        // particular, Adder's two apertures overlap in the hip-fire view.
        int activeWindow(float ads, int number, boolean laserView) {
            return !laserView && ads > Math.max(0f, reticleStart) ? views[slot(number)] : 0;
        }
        boolean digital() { return !"normal".equals(presets[0]); }
    }

    /** Keys are [seconds, x, y, z]. Each channel owns its own timestamps. */
    record Clip(float length, float[][] position, float[][] rotation) {
        void sample(float time, float[] out) {
            sample(position, time, out, 0);
            sample(rotation, time, out, 3);
        }

        private static void sample(float[][] keys, float time, float[] out, int offset) {
            int low = 0, high = keys.length - 1;
            while (high - low > 1) {
                int mid = (high + low) >>> 1;
                if (keys[mid][0] > time) high = mid;
                else low = mid;
            }
            float[] a = keys[low], b = keys[high];
            float t = time <= a[0] ? 0 : time >= b[0] ? 1 : (time - a[0]) / (b[0] - a[0]);
            for (int i = 0; i < 3; ++i) out[offset + i] = a[i+1] + t * (b[i+1] - a[i+1]);
        }
    }

    private static OpticData load() {
        try (var reader = new InputStreamReader(Objects.requireNonNull(
                OpticData.class.getResourceAsStream("/mk1_optics.json")), StandardCharsets.UTF_8)) {
            return new Gson().fromJson(reader, OpticData.class);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load MK1 optics", e);
        }
    }
}
