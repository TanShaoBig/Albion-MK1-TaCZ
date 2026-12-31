package cn.tanshao.albionmk1.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import cn.tanshao.albionmk1.Mk1Client;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.client.gameplay.LocalPlayerShoot;

@Mixin(value = LocalPlayerShoot.class, remap = false)
abstract class ShootMixin {
    @Inject(method = "shoot", at = @At("HEAD"), cancellable = true)
    private void mk1$stopGun(CallbackInfoReturnable<ShootResult> cir) {
        if (Mk1Client.blockShot()) cir.setReturnValue(ShootResult.IS_MELEE);
    }
}
