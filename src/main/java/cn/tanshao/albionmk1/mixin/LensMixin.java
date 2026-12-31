package cn.tanshao.albionmk1.mixin;

import cn.tanshao.albionmk1.LensEffects;
import com.tacz.guns.client.renderer.scope.ScopeLensRenderer;
import com.tacz.guns.client.renderer.scope.ScopeVisionMode;
import com.tacz.guns.client.resource.pojo.display.attachment.ScopeLensConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** This call site is after TaCZ has copied the scene and selected the aperture stencil. */
@Mixin(value = ScopeLensRenderer.class, remap = false)
abstract class LensMixin {
    @Redirect(method = "drawLens", at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/client/resource/pojo/display/attachment/ScopeLensConfig;" +
                    "getVisionMode()Lcom/tacz/guns/client/renderer/scope/ScopeVisionMode;"))
    private static ScopeVisionMode mk1$sensor(ScopeLensConfig config) {
        ScopeVisionMode mode = config.getVisionMode();
        LensEffects.select(config, mode);
        return mode;
    }

    @Inject(method = "drawLens", at = @At("RETURN"))
    private static void mk1$restore(CallbackInfo ci) {
        LensEffects.restore();
    }
}
