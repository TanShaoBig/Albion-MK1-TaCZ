package cn.tanshao.albionmk1.mixin;

import cn.tanshao.albionmk1.ViewDynamics;
import com.tacz.guns.client.resource.GunDisplayInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = GunDisplayInstance.class, remap = false)
abstract class IronViewMixin {
    @Inject(method = "getIronZoom", at = @At("HEAD"), cancellable = true)
    private void mk1$zoom(CallbackInfoReturnable<Float> cir) {
        if (ViewDynamics.ironLaser((GunDisplayInstance)(Object)this)) cir.setReturnValue(1.25f);
    }

    @Inject(method = "getZoomModelFov", at = @At("HEAD"), cancellable = true)
    private void mk1$model(CallbackInfoReturnable<Float> cir) {
        if (ViewDynamics.ironLaser((GunDisplayInstance)(Object)this)) cir.setReturnValue(39f);
    }
}
