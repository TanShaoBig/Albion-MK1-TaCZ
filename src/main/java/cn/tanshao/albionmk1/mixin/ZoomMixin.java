package cn.tanshao.albionmk1.mixin;

import cn.tanshao.albionmk1.Gear;
import com.tacz.guns.entity.shooter.LivingEntityAim;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LivingEntityAim.class, remap = false)
abstract class ZoomMixin {
    @Shadow @Final private ShooterDataHolder data;

    @Inject(method = "zoom", at = @At("HEAD"), cancellable = true)
    private void mk1$laserView(CallbackInfo ci) {
        if (data.currentGunItem != null && Gear.cycle(data.currentGunItem.get())) ci.cancel();
    }
}
