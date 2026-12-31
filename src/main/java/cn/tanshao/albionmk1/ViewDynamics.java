package cn.tanshao.albionmk1;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.client.other.KeepingItemRenderer;
import com.tacz.guns.client.resource.GunDisplayInstance;
import com.tacz.guns.util.time.GunTime;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import static cn.tanshao.albionmk1.OpticData.DATA;

/** Local camera response. All state is discarded when changing player/slot.
 * Never write a sensitivity or FOV value into the player's game options. */
public final class ViewDynamics {
    private static final Channel RAISE = new Channel(8.5f, 1.12f);
    private static final Channel WORLD = new Channel(4.2f, 1.15f);
    private static final Channel MODEL = new Channel(7, 1.1f);
    private static float sensitivity = 1;
    private static long lastInput;

    static float worldFov() {
        return WORLD.last == 0 ? 70 : WORLD.spring.value;
    }

    private static final class Channel {
        final SightSway.Spring spring;
        long last;
        Channel(float frequency, float damping) { spring = new SightSway.Spring(frequency, damping); }

        float step(float target) {
            long now = GunTime.nowMillis();
            if (last == 0 || now < last || now-last > 250) spring.reset(target);
            float value = spring.step(target, (now-last)*.001f);
            last = now;
            return value;
        }
    }

    static void reset() {
        RAISE.last = WORLD.last = MODEL.last = lastInput = 0;
        sensitivity = 1;
    }

    private static boolean localFirstPerson(ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.getCameraEntity() == mc.player && mc.options.getCameraType().isFirstPerson()
                && Gear.matches(stack);
    }

    private static boolean use(ItemStack stack) {
        return localFirstPerson(stack) && !Mk1Client.localBlade();
    }

    public static float raise(ItemStack stack, float raw, float original) {
        if (!use(stack)) return original;
        float result = Mth.clamp(RAISE.step(raw), 0, 1);
        return raw >= 1 && result > .996f ? 1 : raw <= 0 && result < .004f ? 0 : result;
    }

    public static float fov(boolean world, float target, float original) {
        var stack = KeepingItemRenderer.getRenderer().getCurrentItem();
        if (!localFirstPerson(stack)) return original;
        if (Mk1Client.localBlade()) {
            return !world && Gear.sword(stack) ? Mk1Client.bladeFov(original) : original;
        }
        if (world) return WORLD.step(target);
        var profile = Optics.view(stack);
        if (profile == null) return original;
        var mc = Minecraft.getInstance();
        float raw = IClientPlayerGunOperator.fromLocalPlayer(mc.player).getClientAimingProgress(mc.getFrameTime());
        float progress = raise(stack, raw, raw);
        float degrees = MODEL.step(profile.fov()[Optics.zoomIndex(stack, profile)]);
        return Mth.lerp(SightSolver.modelProgress(progress), DATA.modelFov(), degrees);
    }

    static float stop(float zoom) {
        return Math.round(100f / (1 + (zoom-1)*.65f)) * .01f;
    }

    public static double input(double original) {
        if (!com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread()) return original;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) return original;
        var stack = mc.player.getMainHandItem();
        if (!use(stack)) return original;
        var profile = Optics.view(stack);
        if (profile == null) return original;
        float raw = IClientPlayerGunOperator.fromLocalPlayer(mc.player).getClientAimingProgress(mc.getFrameTime());
        float ads = raise(stack, raw, raw);
        if (ads <= .00001f) {
            lastInput = 0;
            return 1;
        }
        long now = GunTime.nowMillis();
        float target = stop(profile.zoom()[Optics.zoomIndex(stack, profile)]);
        if (lastInput == 0 || now < lastInput || now-lastInput > 250 || Math.abs(target - sensitivity) < .001f)
            sensitivity = target;
        else sensitivity += (target - sensitivity) * (1 - (float) Math.exp(-.022*(now-lastInput)));
        lastInput = now;
        return Mth.lerp(ads, 1, sensitivity);
    }

    public static boolean ironLaser(GunDisplayInstance display) {
        if (!com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread()) return false;
        var p = Minecraft.getInstance().player;
        if (p == null) return false;
        var stack = p.getMainHandItem();
        return Gear.laserAim(stack) && TimelessAPI.getGunDisplay(stack).orElse(null) == display;
    }
}
