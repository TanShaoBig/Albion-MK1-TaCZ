package cn.tanshao.albionmk1;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Arrays;

import static cn.tanshao.albionmk1.OpticData.DATA;
import static java.lang.Math.*;

/**
 * Albion sight-space solver. Curves are Bedrock [x,y,z, pitch,yaw,roll] in
 * model pixels and degrees. The result is in Blockbench space, before TaCZ's
 * model basis change. No player angles or ballistic recoil are written here.
 */
final class SightSolver {
    static final float RAD = (float) (PI / 180);
    private static final float[] IDLE = {.10f, .10f, .12f, .20f, .20f, .40f};
    // Fallback AR curve used by gun_anim_bundle for MK1's unkeyed shot constraint.
    private static final OpticData.Clip SHOT_GATE = new OpticData.Clip(.35f,
            new float[][]{{0,.20f,.12f,.90f}, {.0333f,.19f,.10f,.90f}, {.1333f,.15f,.06f,.75f},
                    {.2333f,.10f,0,.12f}, {.3333f,0,0,0}},
            new float[][]{{0,.35f,.45f,.75f}, {.0333f,.28f,.40f,1}, {.1667f,.10f,.20f,.25f},
                    {.2333f,.04f,.10f,.10f}, {.3333f,0,0,0}});

    private final float[] shot = new float[6], shotGate = new float[6], sample = new float[6];
    private final float[] action = new float[6], gates = new float[6], offset = new float[6];
    private final float[] step = new float[6];
    private final Vector3f delta = new Vector3f();
    private final Quaternionf rotation = new Quaternionf();
    final float[] result = new float[6];
    final Vector3f pivot = new Vector3f();
    final SightSway sway = new SightSway();
    final SightGait gait = new SightGait();
    private final SightSway.Spring eyeX = new SightSway.Spring(7,1.1f);
    private final SightSway.Spring eyeY = new SightSway.Spring(7,1.1f);
    private final SightSway.Spring eyeZ = new SightSway.Spring(7,1.1f);
    private final SightSway.Spring roll = new SightSway.Spring(7,1.1f);
    private final SightSway.Spring fov = new SightSway.Spring(7,1.1f);
    private float dt, focal, dynamic;
    private boolean narrow, deployable;
    private OpticData.Profile scope;
    private OpticData.Eye eye;

    void begin(OpticData.Profile scope, int slot, float ads, float dt, boolean reset, boolean deployable) {
        this.dt = dt;
        this.scope = scope;
        this.deployable = deployable;
        eye = scope.eyes()[slot];
        if (reset) {
            eyeX.reset(eye.x());
            eyeY.reset(eye.y());
            eyeZ.reset(eye.z());
            roll.reset(eye.roll());
            fov.reset(scope.fov()[slot]);
            Arrays.fill(action, 0);
            gait.reset();
        }
        pivot.set(eyeX.step(eye.x(), dt), eyeY.step(eye.y(), dt) + DATA.pivot()[1] - DATA.iron()[1],
                DATA.pivot()[2]);
        eyeZ.step(eye.z(), dt);
        roll.step(eye.roll(), dt);
        float degrees = DATA.modelFov() + modelProgress(ads) * (fov.step(scope.fov()[slot], dt) - DATA.modelFov());
        focal = (float) (1 / tan(RAD * degrees * .5));
        narrow = eye.tube() || scope.rearWindow();
        // Albion excludes both deployed and folded Windeye from ADS enhancement.
        dynamic = deployable ? 0 : narrow ? .45f : 1;
        Arrays.fill(shot, 0);
        System.arraycopy(IDLE, 0, shotGate, 0, 6);
        Arrays.fill(result, 0);
        // The renew shoulder lift is reversible and follows actual ADS progress.
        float lift = dynamic * 4 * ads * (1 - ads);
        result[1] = lift * (1.30f * ads - .84f);
        result[2] = -lift * .45f;
        result[5] = lift * (19 - 24 * ads);
    }

    float eyeZ() { return eyeZ.value; }
    float roll() { return roll.value; }

    // Applied after the weapon's 180-degree basis change. Positive Albion roll
    // raises the right rail, putting the primary tube below the backup sight.
    Quaternionf bank(float weight) {
        return rotation.rotationZ(roll.value * weight * RAD);
    }

    // TaCZ supplies the other 1/sqrt(zoom) in both camera passes. Angles here are radians.
    static float cameraGain(float pitch, float yaw, float roll, float zoom, float ads) {
        float xy = 2.8f * RAD, z = 4f * RAD;
        float norm = (pitch*pitch + yaw*yaw) / (xy*xy) + roll*roll / (z*z);
        return 1 - ads + ads * .24f / (float) sqrt(max(1, zoom) * (1 + norm));
    }

    // Model channel of Albion renew. World magnification uses the raw aim curve.
    static float modelProgress(float ads) {
        float v = max(0, min(1, (ads - .20f) / .80f));
        float inv = 1-v;
        return v < .5f ? 4*v*v*v : 1 - 4*inv*inv*inv;
    }

    static float amplitude(String rifle, double pitch, double yaw) {
        float[] barrel = DATA.barrels().get(rifle);
        if (barrel == null) return 1;
        double gain = .8 + .1 * (max(.10, pitch * barrel[0]) + max(.10, yaw * barrel[1]));
        return (float) min(1.75, max(.35, gain));
    }

    void shot(float age, float amplitude) {
        OpticData.Clip kick = DATA.clips().get("shoot");
        if (age < 0 || age >= kick.length()) return;
        kick.sample(age, sample);
        for (int i = 0; i < 6; i++) shot[i] += sample[i] * amplitude;
        SHOT_GATE.sample(age, sample);
        for (int i = 0; i < 6; i++) shotGate[i] = max(shotGate[i], sample[i]);
    }

    void vibration(float age, boolean fired, boolean ringing) {
        shot[4] += sway.shotTwist(age, fired, ringing);
    }

    // (R - I) * (sight - grip), in the same coordinates as the sampled curves.
    private void transfer(float[] pose) {
        float[] root = DATA.root();
        float x = pivot.x + root[0], y = pivot.y - root[1], z = pivot.z - root[2];
        rotation.rotationZYX(pose[5] * RAD, -pose[4] * RAD, -pose[3] * RAD);
        delta.set(x, y, z).rotate(rotation).sub(x, y, z);
    }

    static float kickGain(OpticData.Profile profile, float currentEyeZ, float travel) {
        // TaCZ projects the whole magnifier mesh. Its unbounded Bedrock travel
        // would double the size of the rear window in a burst. Give only that
        // deployed window the same clearance as the ten configured scopes.
        float fraction = profile.rearWindow() && profile.kick() <= 0 ? .11f : profile.kick();
        if (fraction <= 0) return 1;
        OpticData.Eye primary = profile.eyes()[0];
        float clearance = max(0, currentEyeZ - primary.z());
        float limit = primary.relief() * fraction + clearance;
        float span = max(.001f, max(limit, primary.relief() * .5f + clearance));
        return limit / (float) hypot(span, travel);
    }

    private void applyShot() {
        transfer(shot);
        // MK1 has no constraint bone. Albion uses the full fallback AR gate
        // in this case, including when the optional enhancement is disabled.
        float z = (shot[2] + delta.z) * shotGate[2];
        float gain = kickGain(scope, eyeZ.value, z);
        result[2] += z * gain;
        gain = (float) sqrt(gain);
        float pitch = shot[3];
        pitch += dynamic * 2.5f * pitch / (1 + 2 * pitch * pitch);
        result[0] += (delta.x - shot[0]) * shotGate[0] * gain;
        result[1] += (delta.y + shot[1]) * shotGate[1] * gain;
        result[3] -= pitch * shotGate[3] * gain;
        result[4] -= shot[4] * shotGate[4] * gain;
        result[5] += shot[5] * shotGate[5] * gain;
    }

    private float reloadScale() {
        float scale = min(1, 2.2f / focal);
        if (narrow) {
            scale *= (float) sqrt(min(1, max(2, eye.relief()) / DATA.reference()));
            scale = scope.rearWindow() ? scale * .70f : min(.64f, scale);
        } else {
            scale *= 1.20f;
            if (abs(eyeX.value) > .00001f) {
                scale *= eye.relief() / (eye.relief() + max(0, DATA.iron()[2] - eyeZ.value));
            }
        }
        return scale * (scope.rearWindow() ? min(1, DATA.reloadScale()) : DATA.reloadScale());
    }

    private static void limit(float[] a, int i, float xy, float z) {
        float norm = (a[i]*a[i] + a[i+1]*a[i+1]) / (xy*xy) + a[i+2]*a[i+2] / (z*z);
        float g = 1 / (float) sqrt(1 + norm);
        for (int j = i; j < i+3; j++) a[j] *= g;
    }

    private void reload(String name, float elapsed) {
        boolean active = name != null;
        if (active) {
            DATA.clips().get(name).sample(elapsed, sample);
            DATA.clips().get("gate_" + name).sample(elapsed, gates);
            DATA.clips().get("ads_" + name).sample(elapsed, offset);
            transfer(sample);
            sample[0] = delta.x - sample[0];
            sample[1] += delta.y;
            sample[2] += delta.z;
            sample[3] *= -1;
            sample[4] *= -1;
            for (int i = 0; i < 6; i++) sample[i] *= min(1, max(0, gates[i]));
            float bank = sample[5];
            limit(sample, 0, .126f, .27f);
            limit(sample, 3, .81f, 2.7f);
            sample[5] += dynamic * (bank / (float) sqrt(1 + bank * bank / 64) - sample[5]);
            // The paired windows can roll together but cannot travel independently.
            if (scope.rearWindow()) Arrays.fill(offset, 0, 5, 0);
            else if (deployable) {
                offset[0] *= .2f;
                offset[1] *= .2f;
                Arrays.fill(offset, 2, 5, 0);
            }
            float scale = reloadScale();
            for (int i = 0; i < 6; i++)
                sample[i] = (sample[i] + (i == 0 || i == 3 || i == 4 ? -offset[i] : offset[i])) * scale;
        } else Arrays.fill(sample, 0);
        float alpha = 1 - (float) exp(-24 * dt);
        for (int i = 0; i < 6; i++) {
            if (active && gates[i] == 0) action[i] = 0;
            else action[i] += (sample[i] - action[i]) * alpha;
            result[i] += action[i];
        }
    }

    static float motion(float clip, float sway, float allowance, float strength, float limit,
                        boolean rotation, float extra) {
        if (allowance <= 0 || strength >= 1) return 0;
        float g = min(1, allowance);
        float follow = rotation ? min(1, .55f + .9f*g) : .45f + .55f*g;
        float v = clip*g + sway*follow + extra*g*(1-g)/(.14f+g);
        float r = v/limit;
        float gain = (1-strength)*(1 + strength/(1 + 4*r*r));
        return v * gain / (float) hypot(1, r * gain * strength);
    }

    void finish(float walkTime, float restTime, String reload, float reloadTime) {
        applyShot();
        reload(reload, reloadTime);
        float strength = scope.movement() == null ? DATA.movement() : scope.movement();
        float scale = (eye.tube() ? .20f : 1) / max(1, .70f * focal);
        float lateral = .080f * scale, depth = .16f * scale, tilt = .5f * scale, bank = (2 + 2*dynamic)*scale;
        gait.sample(step, dt, walkTime, restTime, sway.grounded());
        transfer(step);
        float xyGate = narrow ? IDLE[0] : .32f, zGate = narrow ? IDLE[2] : .24f;
        float[] s = sway.pose;
        result[0] -= motion(step[0]-delta.x, s[0], xyGate, strength, lateral, false, dynamic*step[0]);
        result[1] += motion(step[1]+delta.y+sway.jump, s[1], xyGate, strength, lateral, false, dynamic*step[1]);
        result[2] += motion(step[2]+delta.z, s[2], zGate, strength, depth, false, dynamic*step[2]);
        result[3] -= motion(step[3], s[3]*(1+.30f*dynamic), IDLE[3], strength, tilt, true, .5f*dynamic*step[3]);
        result[4] -= motion(step[4], s[4]*(1+.30f*dynamic), IDLE[4], strength, tilt, true, .5f*dynamic*step[4]);
        result[5] += motion(step[5], s[5]*(1+.85f*dynamic), IDLE[5], strength, bank, true, dynamic*step[5]);
    }
}
