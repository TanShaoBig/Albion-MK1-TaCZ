package cn.tanshao.albionmk1.mixin;

import cn.tanshao.albionmk1.AimTransform;
import cn.tanshao.albionmk1.ViewDynamics;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.event.FirstPersonRenderGunEvent;
import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.resource.pojo.display.gun.AdsPath;
import com.tacz.guns.util.math.SecondOrderDynamics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = FirstPersonRenderGunEvent.class, remap = false)
abstract class ConstraintMixin {
    @Redirect(method = "applyFirstPersonGunTransform", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lcom/tacz/guns/util/math/SecondOrderDynamics;update(F)F"))
    private static float mk1$raise(SecondOrderDynamics spring, float raw, LocalPlayer player,
                                    ItemStack stack, PoseStack pose, BedrockGunModel model, float partial) {
        return ViewDynamics.raise(stack, raw, spring.update(raw));
    }

    @Inject(method = "applyFirstPersonPositioningTransform", at = @At("HEAD"), cancellable = true)
    private static void mk1$position(PoseStack pose, BedrockGunModel model, ItemStack gun, float ads,
                                     float refit, AdsPath path, CallbackInfo ci) {
        if (AimTransform.position(pose, model, gun, ads, refit, path)) ci.cancel();
    }

    // The model's cached currentGunItem is assigned later, when the gun is drawn.
    // Use the actual stack from this transform, and leave shared constraints alone.
    @Redirect(method = "applyFirstPersonGunTransform", at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/client/event/FirstPersonRenderGunEvent;applyAnimationConstraintTransform(" +
                    "Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/tacz/guns/client/model/BedrockGunModel;F)V"))
    private static void mk1$constraint(PoseStack pose, BedrockGunModel model, float weight,
                                       LocalPlayer player, ItemStack stack, PoseStack originalPose,
                                       BedrockGunModel originalModel, float partial) {
        if (!AimTransform.apply(pose, model, weight, player, stack, partial)) {
            FirstPersonRenderGunEvent.applyAnimationConstraintTransform(pose, model, weight);
        }
    }
}
