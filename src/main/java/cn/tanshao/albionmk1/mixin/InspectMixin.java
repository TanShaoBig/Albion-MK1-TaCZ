package cn.tanshao.albionmk1.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import cn.tanshao.albionmk1.Mk1;
import cn.tanshao.albionmk1.Mk1Client;
import com.tacz.guns.client.gameplay.LocalPlayerInspect;

@Mixin(value = LocalPlayerInspect.class, remap = false)
abstract class InspectMixin {
    @Inject(method = "inspect", at = @At("HEAD"), cancellable = true)
    private void mk1$inspect(CallbackInfo ci) {
        if (Mk1Client.localBlade()) {
            Mk1Client.key(Mk1.Action.INSPECT);
            ci.cancel();
        }
    }
}
