package cn.tanshao.albionmk1.mixin;

import cn.tanshao.albionmk1.ActionCamera;
import com.tacz.guns.api.client.animation.AnimationListenerSupplier;
import com.tacz.guns.api.client.animation.ObjectAnimation;
import com.tacz.guns.client.model.BedrockGunModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ObjectAnimation.class, remap = false)
abstract class ActionCameraMixin {
    @Inject(method = "applyAnimationListeners", at = @At("RETURN"))
    private void mk1$camera(AnimationListenerSupplier supplier, CallbackInfo ci) {
        if (supplier instanceof BedrockGunModel model) ActionCamera.install((ObjectAnimation)(Object)this, model);
    }
}
