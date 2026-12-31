package cn.tanshao.albionmk1.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import cn.tanshao.albionmk1.Mk1Client;
import com.tacz.guns.client.gameplay.LocalPlayerAim;

@Mixin(value = LocalPlayerAim.class, remap = false)
abstract class AimMixin {
    @Inject(method = "aim", at = @At("HEAD"), cancellable = true)
    private void mk1$stopAim(boolean aiming, CallbackInfo ci) {
        if (aiming && Mk1Client.localBlade()) ci.cancel();
    }
}
