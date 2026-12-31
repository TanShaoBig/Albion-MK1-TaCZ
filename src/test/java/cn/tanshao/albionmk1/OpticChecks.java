package cn.tanshao.albionmk1;

import java.util.Arrays;
import org.joml.Vector3f;

import static cn.tanshao.albionmk1.OpticData.DATA;

/** Exercise production data and the renderer-independent Albion equations without a game window. */
public final class OpticChecks {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void close(double actual, double expected) {
        check(Math.abs(actual - expected) < .00002, actual + " != " + expected);
    }

    private static OpticData.Profile scope(String key) {
        return DATA.scopes().get("falcon_" + key);
    }

    private static void metadata() {
        check(DATA.scopes().size() == 16, "optics");
        check(DATA.reloadRates().size() == 5, "reload speeds");
        check(Arrays.equals(scope("jackdaw").presets(), new String[]{
                "thermal_white_hot", "thermal_white_hot", "thermal_black_hot", "thermal_black_hot"}), "polarity");
        var mag = scope("windeye_magnifier");
        var adder = scope("adder");
        check(adder.activeWindow(0, 0, false) == 0, "hip has no stencil");
        check(adder.activeWindow(.42f, 0, false) == 0, "no early reveal");
        check(adder.activeWindow(1, 0, false) == 1, "6x primary");
        check(adder.activeWindow(1, 1, false) == 2, "1x backup only");
        check(adder.activeWindow(1, 0, true) == 0, "laser bypasses both optics");
        check(mag.effective(false).activeWindow(1, 0, false) == 2, "folded red dot");
        check(mag.effective(true).activeWindow(1, 1, false) == 1, "7x magnifier");
        check(mag.slot(3) == 1 && mag.slot(-1) == 1 && mag.effective(false).slot(1) == 0, "zoom cycle");
        close(mag.effective(false).zoom()[0], 1.33);
        close(mag.effective(false).eyes()[0].relief(), 12.69117);
        close(mag.effective(true).eyes()[1].relief(), 4.7752);
        close(mag.movement(), .4);
        close(mag.kick(), 0);
        check(!mag.folded().digital() && !mag.folded().rearWindow() && mag.folded().movement() == null, "fold");
        check(scope("adder").eyes()[0].tube() && !scope("adder").eyes()[1].tube(), "canted dot");
        check(DATA.scopes().values().stream().filter(s -> s.kick() > 0).count() == 10, "eye-relief limits");
    }

    private static void shot(String name, int slot, int count, double... expected) {
        var solver = new SightSolver();
        var lens = scope(name);
        solver.begin(lens, slot, 1, .016f, true, lens.folded() != null);
        float amplitude = switch (name) {
            case "expedition" -> SightSolver.amplitude("mk1_falcon", 1, .95);
            case "windeye_magnifier" -> SightSolver.amplitude("mk1_falcon", .93, .92);
            case "windeye" -> SightSolver.amplitude("mk1_falcon", .96, .95);
            default -> 1;
        };
        for (int i = 0; i < count; i++) solver.shot(.0333f + i*.075f, amplitude);
        solver.finish(-1, -1, null, 0);
        for (int i = 0; i < expected.length; i++) close(solver.result[i], expected[i]);
    }

    private static void referencePoses() {
        // Values sampled directly from Albion fp_animator._ads_shot_pose at
        // the first peak and six overlapping 800 RPM impulses.
        shot("expedition", 2, 1, -.008142644, .003457988, .346623424, .294392575, 0, .509544308);
        shot("expedition", 2, 6, -.005284358, -.012926832, .375966875, .346908994, .016414600, .297927261);
        shot("sky", 2, 6, -.005224416, -.012779764, .365544369, .342755094, .016226021, .294504521);
        shot("windeye", 0, 1, -.020584717, .008745224, 2.224718504, .6853756, 0, 1.2883);
        // Same captured impulses with the 11% dual-window clearance applied.
        shot("windeye_magnifier", 1, 1, -.008218459, .003493561, .356916606, .273689131, 0, .514453253);
        shot("windeye_magnifier", 1, 6, -.005353163, -.013096043, .389960395, .333346745, .016633220, .301895241);
        shot("bee", 0, 1, -.020777645, .008819506, 2.244950394, .822566989, 0, 1.3);
        shot("adder", 1, 1, -.008245157, .005655845, .367469722, .333151175, 0, .526518244);
        shot("gemini", 1, 1, -.023298016, .007018645, 1.540162369, .670921705, 0, 1.060337004);
        close(SightSolver.motion(.092f,.02f,.1f,.5f,.008f,false,.0414f), .011816398);
        close(SightSolver.motion(-.5f,.7f,.2f,.4f,.1f,true,-.1125f), .163651579);
        close(SightSolver.motion(8,1,0,.5f,.01f,true,1), 0);
        close(SightSolver.motion(8,1,.1f,1,.01f,true,1), 0);
        close(SightSway.wrap(-359), 1);
        close(SightSway.wrap(359), -1);
        close(SightSolver.amplitude("mk1_swift",1,1),1.026);
        close(SightSolver.amplitude("mk1_bastion",1,1),.968);
        close(SightSolver.modelProgress(.2f),0);
        close(SightSolver.modelProgress(.6f),.5);
        close(SightSolver.modelProgress(1),1);
        close(SightSolver.cameraGain(.08f,-.01f,.03f,12,0),1);
        close(SightSolver.cameraGain(0,0,0,7,1),.24/Math.sqrt(7));
        close(ViewDynamics.stop(12),.12);
        close(ViewDynamics.stop(7),.20);
        close(ViewDynamics.stop(1.33f),.82);
        close(ViewDynamics.stop(1.25f),.86);
        // The original animator's _ads_action_pose 65 frames after trigger_reload at 60 Hz.
        reload("windeye_magnifier",1,"reload_tactical",.0120906,.0135173,.0267556,.0561316,.0968427,-.5209007);
        reload("windeye_magnifier",1,"reload_empty",.0252312,.0086302,.0154511,.0975534,.0557691,-.310404);
        reload("expedition",2,"reload_tactical",.0535235,.0138391,.0543953,.0885568,.2844858,-1.1458635);
        reload("expedition",2,"reload_empty",.0723615,-.0130942,.0314128,.1648961,.100243,-.6587622);
    }

    private static void reload(String name, int slot, String clip, double... expected) {
        var solver = new SightSolver();
        var optic = scope(name);
        for (int i = 1; i <= 65; i++) {
            solver.begin(optic, slot, 1, 1f/60, i == 1, optic.folded() != null);
            solver.finish(-1,-1,clip,i/60f);
        }
        for (int i = 0; i < 6; i++) close(solver.result[i], expected[i]);
    }

    private static void transitions() {
        var s = new SightSolver();
        var lens = scope("adder");
        // Project the actual Adder optic centres, not just the serialized
        // roll. A reversed transform still passes all angle-only checks.
        s.begin(lens,1,1,.016f,true,false);
        var main = lens.eyes()[0];
        var dot = lens.eyes()[1];
        var tube = new Vector3f(main.x()-dot.x(), main.y()-dot.y(), main.z()-dot.z());
        var edge = new Vector3f(1,0,0).rotateZ(-30 * SightSolver.RAD);
        close(s.bank(0).transform(new Vector3f(edge)).y, -.5);
        s.bank(1).transform(tube);
        check(tube.x < 0 && tube.y < 0, "primary tube must sit below and left of the dot");
        close(s.bank(1).transform(new Vector3f(edge)).y, 0);
        s.begin(lens,0,1,.016f,true,false);
        close(s.roll(),0);
        for (int i = 0; i < 8; i++) s.begin(lens,1,1,.01f,false,false);
        float halfway = s.roll();
        check(halfway > 0 && halfway < 30, "cant should ease in");
        s.begin(lens,0,1,0,false,false);
        close(s.roll(),halfway);
        for (int i = 0; i < 55; i++) s.begin(lens.laser(),0,1,.016f,false,false);
        close(s.roll(),49.5);
        close(s.bank(1).transform(edge).y, Math.sin(19.5 * SightSolver.RAD));
        close(s.eyeZ(),lens.laser().eyes()[0].z());
        var m = new SightSway();
        m.step(.016f,true,1,0,179,0,0,0,0,0,true,false,0,false);
        m.recoil(2,3);
        m.step(.016f,false,1,2,-178,0,0,0,0,0,true,false,0,false);
        for (float f : m.pose) close(f,0);
        float twist = m.shotTwist(.075f,true,false);
        close(m.shotTwist(0,true,true),twist);
        close(m.shotTwist(.33f,false,false),0);
        var gait = s.gait;
        float[] pose = new float[6];
        gait.reset();
        close(gait.advance(14,18,true),0);
        gait.sample(pose,.016f,-1,1,true);
        close(gait.advance(14,19,true),.28);
        close(gait.advance(14,19.5,false),.28);
        close(gait.advance(14,29.5,true),.28);
        float[] previous = pose.clone();
        gait.sample(pose,0,.28f,-1,true);
        for (int i = 0; i < 6; i++) close(pose[i],previous[i]);
        gait.sample(pose,0,-1,.5f,true);
        for (int i = 0; i < 6; i++) close(pose[i],previous[i]);
    }

    private static void motion() {
        for (var lens : DATA.scopes().values()) {
            for (int slot = 0; slot < lens.zoom().length; slot++) {
                var s = new SightSolver();
                var clean = new SightSolver();
                var onlyKick = new SightSolver();
                for (int i = 0; i < 320; i++) {
                    float dt = 1f / 60;
                    float t = i*dt;
                    float age = t % .075f;
                    String reload = t < 2.84f ? "reload_empty" : null;
                    for (var solver : new SightSolver[]{s, clean, onlyKick}) {
                        solver.begin(lens, slot, 1, dt, i == 0, lens.folded() != null);
                        if (solver != clean) {
                            for (int k = 0; k <= 11; k++) solver.shot(age + k*.075f, 1);
                        }
                        if (solver == onlyKick) solver.finish(-1,-1,null,0);
                        else {
                            solver.sway.step(dt, i == 0, 1, i > 120 ? 80 : 0, i < 120 ? -179 : 179,
                                    1, i < 70 ? 1 : -2, .1f, i%40 < 20 ? 1 : -1, .2f, i < 40 || i > 95,
                                    false, 6*t, reload != null);
                            solver.finish(t%1, -1, reload, t);
                        }
                    }
                    for (int j = 0; j < 6; j++) close(s.result[j] - clean.result[j], onlyKick.result[j]);
                    if (slot == 0 && lens.kick() > 0)
                        check(Math.abs(onlyKick.result[2]) < lens.kick()*lens.eyes()[0].relief(), "stroke limit");
                    if (lens.rearWindow())
                        check(Math.abs(onlyKick.result[2]) < .11f*lens.eyes()[0].relief(), "dual-window stroke");
                }
            }
        }
        var s = new SightSolver();
        float maxY = 0;
        for (int i = 0; i < 140; i++) {
            s.begin(scope("expedition"), 2, 1, .016f, i == 0, false);
            s.finish(-1,-1,i < 38 ? "reload_tactical" : null,i*.016f);
            maxY = Math.max(maxY, Math.abs(s.result[1]));
        }
        check(maxY > .01f, "reload arc must survive");
        for (float f : s.result) close(f, 0);
    }

    private static void readouts() {
        for (int ammo : new int[]{-1, 0, 1, 5, 6, 10, 99, 100, 101}) {
            for (int metres : new int[]{-1, 0, 1, 9, 23, 100, 256}) {
                int count = 0;
                for (int i = 0; i < 57; i++) if (OpticReadout.visible(i, 7, ammo, metres)) count++;
                check(count == 1 + (ammo >= 0 && ammo < 100 ? 3 : 0)
                        + (metres == -1 ? 0 : metres == 0 ? 2 : 4), "glyph count " + ammo + "/" + metres);
            }
        }
        check(OpticReadout.visible(3,3,5,-1) && !OpticReadout.visible(3,3,0,-1), "low ammo");
        check(OpticReadout.visible(4,7,0,-1) && !OpticReadout.visible(2,7,100,-1), "empty and overflow");
    }

    private static void laser() {
        close(LaserSight.unit(-1.5f), .32);
        close(LaserSight.unit(-.1f), .48 * 16 / 3.5);
        var start = new Vector3f(.15f, -.1f, -1.2f);
        for (double range : new double[]{1, 3, 15, 16}) {
            var ray = new Vector3f(0,0,-1);
            LaserSight.zero(start, ray, range);
            double t = (-range / LaserSight.unit(start.z) - start.z) / ray.z;
            close(start.x + t * ray.x, 0);
            close(start.y + t * ray.y, 0);
        }
        var near = new Vector3f(0,0,-1);
        LaserSight.zero(start, near, .35);
        close(near.x,0);
        close(near.z,-1);
        close(LaserSight.reproject(-2.5,-.5,4.8,16),5);
        close(LaserSight.reproject(-2.5,.5,4.8,16),0);
        close(LaserSight.reproject(-2.5,-.5,3,16),0);
        close(LaserSight.reproject(-2.5,-.5,4.8,4),0);
        check(LaserSight.showDot(false,false,0) && LaserSight.showDot(true,true,1), "hip and side dot");
        check(!LaserSight.showDot(false,true,0) && !LaserSight.showDot(false,false,.01f), "ADS hides dot");
        int alpha = LaserSight.tint(0x48ff77,0) >>> 24;
        check(alpha == 153, "laser core");
        for (int i = 1; i <= 8; ++i) {
            int next = LaserSight.tint(0x48ff77,i) >>> 24;
            check(next < alpha, "laser falloff");
            alpha = next;
        }
        check(alpha == 0, "transparent edge");
    }

    public static void main(String[] args) {
        metadata();
        referencePoses();
        transitions();
        motion();
        readouts();
        laser();
        System.out.println("Passed MK1 eye relief, sight poses, magazine, movement, laser and glyph checks");
    }
}
