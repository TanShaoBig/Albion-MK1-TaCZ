package cn.tanshao.albionmk1.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import cn.tanshao.albionmk1.Optics;
import com.tacz.guns.client.resource.index.ClientAttachmentIndex;

@Mixin(value = ClientAttachmentIndex.class, remap = false)
abstract class OpticIndexMixin {
    @Inject(method = "getZoom", at = @At("HEAD"), cancellable = true)
    private void mk1$zoom(CallbackInfoReturnable<float[]> cir) {
        float[] zoom = Optics.zoom((ClientAttachmentIndex) (Object) this);
        if (zoom != null) cir.setReturnValue(zoom);
    }

    @Inject(method = "getViews", at = @At("HEAD"), cancellable = true)
    private void mk1$view(CallbackInfoReturnable<int[]> cir) {
        int[] views = Optics.views((ClientAttachmentIndex) (Object) this);
        if (views != null) cir.setReturnValue(views);
    }

    @Inject(method = "getViewsFov", at = @At("HEAD"), cancellable = true)
    private void mk1$fov(CallbackInfoReturnable<float[]> cir) {
        float[] fov = Optics.viewsFov((ClientAttachmentIndex) (Object) this);
        if (fov != null) cir.setReturnValue(fov);
    }
}
