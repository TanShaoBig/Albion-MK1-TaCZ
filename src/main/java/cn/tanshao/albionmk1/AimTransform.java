package cn.tanshao.albionmk1;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.animation.ObjectAnimationRunner;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.modifier.ParameterizedCachePair;
import com.tacz.guns.resource.modifier.custom.RecoilModifier;
import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import com.tacz.guns.client.resource.pojo.display.gun.AdsPath;
import com.tacz.guns.util.time.GunTime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

import static cn.tanshao.albionmk1.OpticData.DATA;

public final class AimTransform {
    private static final SightSolver SOLVER = new SightSolver();
    private static final Matrix4f LIVE = new Matrix4f(), REST = new Matrix4f();
    private static final Vector3f CENTER = new Vector3f(), TARGET = new Vector3f();
    private static final Quaternionf INVERSE = new Quaternionf(), DELTA = new Quaternionf();
    private static OpticData.Profile lastScope;
    private static int lastSlot;
    private static boolean prepared, fresh;
    private static float dt;
    private static long lastTime;
    private static String reload;
    private static float reloadTime, walkTime, idleTime, amplitude;
    private static ObjectAnimationRunner previousShot, newestShot;
    private static float shotAge;

    private static void cancelHandRotation(PoseStack pose, LocalPlayer player, float ads) {
        // Vanilla rotates the hand by X then Y. TaCZ subtracts both angles in
        // the same order, leaving a rotation when both axes move. It becomes
        // conspicuous across the yaw seam. Undo just that residual in the
        // 180-degree model basis, preserving the world camera and view bob.
        float partial = Minecraft.getInstance().getFrameTime();
        float x = (player.getViewXRot(partial) - Mth.lerp(partial, player.xBobO, player.xBob))
                * .1f * SightSolver.RAD;
        float y = (player.getViewYRot(partial) - Mth.lerp(partial, player.yBobO, player.yBob))
                * .1f * SightSolver.RAD;
        if (Math.abs(x*y) < 1e-8f) return;
        INVERSE.rotationY(-y).rotateX(-x).rotateY(y).rotateX(x);
        pose.mulPose(DELTA.identity().slerp(INVERSE, ads));
    }

    static void reset() {
        lastScope = null;
        lastTime = 0;
        newestShot = previousShot = null;
        prepared = false;
        ViewDynamics.reset();
    }

    private static float amplitude(LocalPlayer player, ItemStack gun) {
        var cache = IGunOperator.fromLivingEntity(player).getCacheProperty();
        ParameterizedCachePair<?, ?> recoil = cache == null ? null : cache.getCache(RecoilModifier.ID);
        String id = ((IGun)gun.getItem()).getGunId(gun).getPath();
        return SightSolver.amplitude(id, recoil == null ? 1 : recoil.left().eval(1),
                recoil == null ? 1 : recoil.right().eval(1));
    }

    private static void sample(ObjectAnimationRunner runner, LocalPlayer player, ItemStack gun) {
        if (runner == null || runner.isStopped()) return;
        String name = runner.getAnimation().name;
        float time = runner.getProgressNs() * 1e-9f;
        if ("shoot".equals(name)) {
            if (amplitude == 0) amplitude = amplitude(player, gun);
            SOLVER.shot(time, amplitude);
            if (time < shotAge) {
                newestShot = runner;
                shotAge = time;
            }
        }
        else if ("walk_aiming".equals(name)) walkTime = time;
        else if ("idle".equals(name)) idleTime = time % DATA.clips().get("idle").length();
        else if (name.startsWith("reload_tactical") || name.startsWith("reload_empty")) {
            reload = name.startsWith("reload_empty") ? "reload_empty" : "reload_tactical";
            float rate = name.length() > reload.length()
                    ? DATA.reloadRates().getOrDefault(name.substring(reload.length()+1), 1f) : 1;
            reloadTime = time / rate;
        }
    }

    /** Use the same interpolated eye point for the view, the roll axis and
     * the kick limiter, including a reversal halfway through a power switch. */
    public static boolean position(PoseStack pose, BedrockGunModel model, ItemStack gun, float weight,
                                   float refit, AdsPath path) {
        prepared = false;
        var player = Minecraft.getInstance().player;
        if (player == null || !Gear.matches(gun) || Mk1Client.localBlade() || refit > .0001f
                || weight <= .00001f || path == null || model.getIdleSightPath() == null) {
            lastScope = null;
            return false;
        }
        var base = Optics.profile(Gear.scope(gun));
        if (base == null || model.getScopePosPath() == null || model.getScopePosPath().isEmpty()) {
            lastScope = null;
            return false;
        }
        int slot = player.getInventory().selected;
        long now = GunTime.nowMillis();
        fresh = base != lastScope || lastSlot != slot || now < lastTime || now - lastTime > 250;
        dt = fresh ? 1f / 60 : Math.min(.1f, (now - lastTime) * .001f);
        lastScope = base;
        lastSlot = slot;
        lastTime = now;
        var profile = base.view(Optics.deployed(gun), Gear.laserAim(gun));
        int index = Optics.zoomIndex(gun, profile);
        float ads = Mth.clamp(weight, 0, 1);
        SOLVER.begin(profile, index, ads, dt, fresh, base.folded() != null);
        // Blend from the exported NetEase hip camera, including its mirrored X.
        float x = 0, y = 0, z = 0;
        for (BedrockPart part : model.getIdleSightPath()) {
            x -= part.x;
            y -= part.y;
            z -= part.z;
        }
        pose.translate(0, 1.5f, 0);
        cancelHandRotation(pose, player, ads);
        pose.mulPose(SOLVER.bank(path.rotation(ads)));
        pose.translate(Mth.lerp(path.x(ads), x, SOLVER.pivot.x) / 16,
                Mth.lerp(path.y(ads), y, SOLVER.pivot.y - 24) / 16,
                Mth.lerp(path.z(ads), z, -SOLVER.eyeZ()) / 16);
        prepared = true;
        return true;
    }

    public static boolean apply(PoseStack pose, BedrockGunModel model, float weight, LocalPlayer player,
                                ItemStack gun, float partial) {
        if (!prepared) return false;
        prepared = false;
        var display = TimelessAPI.getGunDisplay(gun).orElse(null);
        if (display == null || display.getAnimationStateMachine() == null) return false;
        var controller = display.getAnimationStateMachine().getAnimationController();
        var tracks = controller.getUpdatingTrackArray();
        if (tracks == null) return false;
        float ads = Mth.clamp(weight, 0, 1);

        // Use exactly the tracks contributing to this rendered frame. In particular
        // a fire request rejected by the server never opens an unrelated reload gate.
        reload = null;
        amplitude = 0;
        shotAge = .33f;
        newestShot = null;
        if (fresh) previousShot = null;
        walkTime = idleTime = -1;
        for (int track : tracks) {
            var runner = controller.getAnimation(track);
            if (runner == null) continue;
            sample(runner, player, gun);
            if (runner.isTransitioning()) sample(runner.getTransitionTo(), player, gun);
        }
        SOLVER.vibration(shotAge, newestShot != previousShot, previousShot != null);
        previousShot = newestShot;
        boolean grounded = player.onGround();
        float left = player.input.leftImpulse, up = player.input.forwardImpulse;
        boolean moving = grounded && Math.max(Math.abs(left), Math.abs(up)) > .08f;
        float phase = SOLVER.gait.advance(Mth.lerp(partial, player.xOld, player.getX()),
                Mth.lerp(partial, player.zOld, player.getZ()), moving);
        SOLVER.sway.step(dt, fresh, ads, player.getViewXRot(partial), player.getViewYRot(partial),
                (float)((player.getX()-player.xOld)*20), (float)((player.getY()-player.yOld)*20),
                (float)((player.getZ()-player.zOld)*20), left, up,
                grounded, player.isShiftKeyDown(), phase*Mth.TWO_PI, reload != null);
        SOLVER.finish(walkTime >= 0 && moving ? phase : -1, Math.max(0, idleTime), reload, reloadTime);
        return correct(pose, model.getScopePosPath(), ads);
    }

    public static void recoil(float pitch, float yaw) {
        if (lastScope != null) SOLVER.sway.recoil(pitch, yaw);
    }

    private static boolean correct(PoseStack pose, List<BedrockPart> path, float ads) {
        // Evaluate the exact animated receiver once, in the SAME frame as the hands.
        // Its inverse also covers TaCZ's own jumping and firing noises. Do not
        // interpolate a separate Euler inverse for an 85-degree empty reload.
        LIVE.identity();
        REST.identity();
        for (BedrockPart b : path) {
            LIVE.translate(b.offsetX, b.offsetY, b.offsetZ)
                    .translate(b.x/16, b.y/16, b.z/16).rotateZYX(b.zRot, b.yRot, b.xRot)
                    .rotate(b.additionalQuaternion);
            REST.translate(b.x/16, b.y/16, b.z/16).rotateZYX(b.zRot, b.yRot, b.xRot);
        }
        LIVE.mul(REST.invert());
        if (!LIVE.isFinite()) return false;
        Vector3f p = SOLVER.pivot;
        float[] v = SOLVER.result;
        TARGET.set(-p.x, 24-p.y, p.z).div(16);
        LIVE.transformPosition(CENTER.set(TARGET));
        TARGET.add(-v[0]/16, -v[1]/16, v[2]/16);
        LIVE.getNormalizedRotation(INVERSE).conjugate();
        float rad = SightSolver.RAD;
        INVERSE.premul(DELTA.rotationZYX(v[5]*rad, -v[4]*rad, -v[3]*rad));
        DELTA.identity().slerp(INVERSE, ads);
        TARGET.lerp(CENTER, 1-ads);
        pose.translate(TARGET.x, TARGET.y, TARGET.z);
        pose.mulPose(DELTA);
        pose.translate(-CENTER.x, -CENTER.y, -CENTER.z);
        return true;
    }
}
