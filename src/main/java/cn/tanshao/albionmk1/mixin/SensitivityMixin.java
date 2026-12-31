package cn.tanshao.albionmk1.mixin;

import cn.tanshao.albionmk1.ViewDynamics;
import com.tacz.guns.util.math.MathUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MathUtil.class, remap = false)
abstract class SensitivityMixin {
    // TaCZ applies its user multiplier and crawl bounds after this ratio.
    @Inject(method = "zoomSensitivityRatio", at = @At("RETURN"), cancellable = true)
    private static void mk1$input(double fov, double base, double coefficient, CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(ViewDynamics.input(cir.getReturnValue()));
    }
}
