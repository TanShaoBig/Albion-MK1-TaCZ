package cn.tanshao.albionmk1;

import java.util.concurrent.ThreadLocalRandom;

import static java.lang.Math.*;

/** Stateful inputs to the sight, sampled in seconds and blocks per second. */
final class SightSway {
    final float[] pose = new float[6];
    private final Spring pitch = new Spring(3.6f, .86f), yaw = new Spring(3.6f, .86f);
    private final Spring strafe = new Spring(3.1f, .72f), forward = new Spring(2.9f, .78f);
    private float lagPitch, lagYaw, left, ahead;
    private float blocking, still;
    private float twist, origin, impulse, frequency;
    private float falling, lift, impact, liftAge, impactAge, floating;
    private boolean airborne;
    float jump;

    boolean grounded() { return !airborne; }

    void recoil(float dp, float dy) {
        lagPitch = clip(lagPitch + dp, 89.5f);
        lagYaw = wrap(lagYaw + dy);
    }

    // In ADS the lateral and vertical shot sway vanish. The small yaw vibration
    // survives. A new shot adds velocity without snapping to another position.
    float shotTwist(float age, boolean fired, boolean ringing) {
        if (age < 0 || age >= .33f) return twist = 0;
        if (fired) {
            var random = ThreadLocalRandom.current();
            if (ringing) {
                origin = twist;
                impulse = (float)sqrt(max(0, .56f*.56f - twist*twist)) * (random.nextBoolean() ? 1 : -1);
            } else {
                double phase = random.nextDouble(-PI, PI);
                origin = .56f*(float)cos(phase);
                impulse = .56f*(float)sin(phase);
            }
            frequency = (float)random.nextDouble(14,20);
        }
        float t = age/.33f, energy = t*t;
        float gain = (1-energy)*(1-energy)*(1+2*energy);
        return twist = gain * (origin*(float)cos(age*frequency) + impulse*(float)sin(age*frequency));
    }

    static final class Spring {
        private final float k1, k2;
        float value, velocity;

        Spring(float frequency, float damping) {
            float speed = (float) (2 * PI * frequency);
            k1 = 2 * damping / speed;
            k2 = 1 / (speed * speed);
        }

        void reset(float target) {
            value = target;
            velocity = 0;
        }

        float step(float target, float dt) {
            if (dt <= 0) return value;
            dt = min(.1f, dt);
            int n = (int) ceil(dt / .016f);
            float h = dt / n;
            float stable = max(k2, max(.5f * h * (h+k1), 1.1f*h*h));
            for (int i = 0; i < n; i++) {
                value += h * velocity;
                velocity += h * (target - value - k1 * velocity) / stable;
            }
            return value;
        }
    }

    private static float clip(float n, float limit) { return min(limit, max(-limit, n)); }

    static float wrap(float degrees) {
        return degrees - 360 * (float) floor((degrees+180)/360);
    }

    private static float pulse(float age, float peak) {
        float t = age / peak;
        if (t >= 4) return 0;
        float tail = (4 - t) / 3;
        float v = t * tail * tail * tail;
        return v * v;
    }

    private void vertical(float dt, float vy, boolean grounded, float ads) {
        float speed = max(0, -vy);
        if (grounded == airborne) {
            airborne = !grounded;
            if (grounded) {
                impactAge = 0;
                impact = min(.76f, .19f + .31f * (float) sqrt(max(speed, falling)));
            } else {
                liftAge = falling = 0;
                lift = vy >= 0 ? .94f : .42f;
            }
        }
        if (airborne) {
            if (liftAge < .075f && vy > 0) lift = max(lift, min(1.12f, .25f + vy*.108f));
            falling = max(falling, speed);
        }
        liftAge += dt;
        impactAge += dt;
        float target = airborne ? min(.44f, max(0, speed-2.65f) * .031f) : 0;
        floating += (target - floating) * (1 - (float) exp(-10*dt));
        jump = (floating - lift * pulse(liftAge,.19f) - impact * pulse(impactAge,.144f)) * (1 - .70f*ads);
    }

    private float input(float speed, float key, float sneak) {
        if (abs(key) <= .05f) return speed * .45f;
        return abs(speed) > .12f ? .65f*speed + .35f*key*sneak : key * (still < .08f ? sneak : .25f);
    }

    void step(float dt, boolean reset, float ads, float xRot, float yRot, float vx, float vy, float vz,
              float keyLeft, float keyUp, boolean grounded, boolean sneaking, float phase, boolean busy) {
        if (reset) {
            lagPitch = xRot;
            lagYaw = yRot;
            pitch.reset(0);
            yaw.reset(0);
            strafe.reset(0);
            forward.reset(0);
            airborne = !grounded;
            blocking = still = 0;
            left = ahead = falling = jump = lift = impact = floating = 0;
            liftAge = impactAge = 1;
        }
        float dp = clip(xRot - lagPitch, 75), dy = clip(wrap(yRot - lagYaw), 85);
        float alpha = 1 - (float) exp(-6.5 * dt);
        lagPitch += dp * alpha;
        lagYaw = wrap(lagYaw + dy * alpha);
        blocking = min(1, max(0, blocking + (busy ? dt : -dt)/.18f));
        float scale = 1 - .65f * blocking;
        float p = clip(pitch.step((float) tanh(dp*scale/28), dt), 1);
        float y = clip(yaw.step((float) tanh(dy*scale/28), dt), 1);
        float cy = (float) cos(yRot * SightSolver.RAD), sy = (float) sin(yRot * SightSolver.RAD);
        float vLeft = clip((vx*cy + vz*sy)/4.15f, 1.35f);
        float vFwd = clip((-vx*sy + vz*cy)/4.15f, 1.45f);
        still = abs(vx)+abs(vy)+abs(vz) < .002f ? still+dt : 0;
        float sneak = sneaking ? .55f : 1, ground = (grounded ? 1 : .58f) * (1-.58f*blocking);
        float a = 1 - (float) exp(-20 * dt);
        left += (input(vLeft, keyLeft, sneak)*ground - left)*a;
        ahead += (input(vFwd, keyUp, sneak)*ground - ahead)*a;
        float s = strafe.step(left, dt);
        float impulse = .40f * clip(strafe.velocity*.070f, 1.2f);
        float z = forward.step(ahead, dt) + clip(forward.velocity*.035f, .6f);
        float mag = grounded ? min(1, abs(s)) * scale : 0;
        vertical(dt, vy, grounded, ads);
        pose[0] = y*.83f - s*.35f - impulse*.22f;
        pose[1] = p*.83f - abs(s)*.08f - abs(impulse)*.08f;
        pose[2] = z*.22f - abs(p)*.18f;
        pose[3] = p*3.20f - jump*.45f + z*.90f + abs(impulse)*.50f + (float) abs(cos(phase))*.18f*mag;
        pose[4] = y*3.50f - s*1.55f - impulse*.95f;
        pose[5] = -y*.85f + s*3.10f + impulse*1.45f + (float) sin(phase)*.30f*mag;
    }
}
