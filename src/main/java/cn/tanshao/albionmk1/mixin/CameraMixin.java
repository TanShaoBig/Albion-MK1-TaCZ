package cn.tanshao.albionmk1.mixin;

import cn.tanshao.albionmk1.AimTransform;
import cn.tanshao.albionmk1.Gear;
import cn.tanshao.albionmk1.ViewDynamics;
import com.tacz.guns.client.event.CameraSetupEvent;
import com.tacz.guns.util.math.SecondOrderDynamics;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.ViewportEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CameraSetupEvent.class, remap = false)
abstract class CameraMixin {
    @Unique private static float mk1$pitch, mk1$yaw;
    @Unique private static boolean mk1$tracking;

    // Movement should react to the mouse, not feed the real recoil back into the sight.
    @Inject(method = "applyCameraRecoil", at = @At("HEAD"))
    private static void mk1$beforeRecoil(ViewportEvent.ComputeCameraAngles event, CallbackInfo ci) {
        var player = Minecraft.getInstance().player;
        mk1$tracking = player != null && Gear.matches(player.getMainHandItem());
        if (mk1$tracking) {
            mk1$pitch = player.getXRot();
            mk1$yaw = player.getYRot();
        }
    }

    @Inject(method = "applyCameraRecoil", at = @At("RETURN"))
    private static void mk1$afterRecoil(ViewportEvent.ComputeCameraAngles event, CallbackInfo ci) {
        var player = Minecraft.getInstance().player;
        if (mk1$tracking && player != null)
            AimTransform.recoil(player.getXRot() - mk1$pitch, player.getYRot() - mk1$yaw);
    }

    @Redirect(method = "applyScopeMagnification", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lcom/tacz/guns/util/math/SecondOrderDynamics;update(F)F"))
    private static float mk1$world(SecondOrderDynamics spring, float target) {
        return ViewDynamics.fov(true, target, spring.update(target));
    }

    @Redirect(method = "applyGunModelFovModifying", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lcom/tacz/guns/util/math/SecondOrderDynamics;update(F)F"))
    private static float mk1$model(SecondOrderDynamics spring, float target) {
        return ViewDynamics.fov(false, target, spring.update(target));
    }
}
