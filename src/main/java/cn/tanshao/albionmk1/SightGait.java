package cn.tanshao.albionmk1;

import static cn.tanshao.albionmk1.OpticData.DATA;
import static java.lang.Math.*;

/** Distance drives the step phase. A cubic blend keeps position and velocity
 * continuous even if another input reverses the previous transition. */
final class SightGait {
    private final float[] pose = new float[6], speed = new float[6], offset = new float[6];
    private final float[] velocity = new float[6], target = new float[6], next = new float[6];
    private OpticData.Clip current;
    private float duration, elapsed, phase;
    private double lastX, lastZ;

    void reset() {
        current = null;
        phase = 0;
        java.util.Arrays.fill(speed, 0);
    }

    float advance(double x, double z, boolean moving) {
        double distance = hypot(x-lastX, z-lastZ);
        lastX = x;
        lastZ = z;
        if (current != null && moving && distance < 4) phase = (float)((phase + distance * .28) % 1);
        return phase;
    }

    void sample(float[] out, float dt, float walk, float idle, boolean grounded) {
        var clip = walk >= 0 ? DATA.clips().get("walk_aiming") : idle >= 0 ? DATA.clips().get("idle") : null;
        if (clip == null) {
            // No idle track yet, e.g. while inspecting or changing rifles.
            current = null;
            java.util.Arrays.fill(out, 0);
            return;
        }
        float time = walk >= 0 ? walk * clip.length() : idle;
        clip.sample(time, target);
        if (clip != current) {
            elapsed = 0;
            duration = current == null ? 0 : grounded ? .29f : .55f;
            current = clip;
            clip.sample((time + .008f) % clip.length(), next);
            for (int i = 0; i < 6; i++) {
                offset[i] = pose[i] - target[i];
                float difference = speed[i] - (next[i]-target[i])/.008f;
                float limit = i < 3 ? 18 : 140;
                velocity[i] = max(-limit, min(limit, difference));
            }
        }
        elapsed += dt;
        float t = elapsed < duration ? elapsed / duration : 1;
        float pos = (1-t)*(1-t)*(1+2*t), vel = (1-t)*(1-t)*t*duration;
        for (int i = 0; i < 6; i++) {
            out[i] = target[i] + pos*offset[i] + vel*velocity[i];
            if (dt > .00001f) speed[i] = (out[i]-pose[i])/dt;
            pose[i] = out[i];
        }
    }
}
