package cn.tanshao.albionmk1.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import cn.tanshao.albionmk1.Optics;
import com.tacz.guns.client.renderer.scope.ScopeVisionMode;
import com.tacz.guns.client.resource.pojo.display.attachment.ScopeLensConfig;

@Mixin(value = ScopeLensConfig.class, remap = false)
abstract class VisionMixin {
    @Inject(method = "getVisionMode", at = @At("RETURN"), cancellable = true)
    private void mk1$vision(CallbackInfoReturnable<ScopeVisionMode> cir) {
        cir.setReturnValue(Optics.vision((ScopeLensConfig) (Object) this, cir.getReturnValue()));
    }
}
