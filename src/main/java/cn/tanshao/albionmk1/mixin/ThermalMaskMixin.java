package cn.tanshao.albionmk1.mixin;

import cn.tanshao.albionmk1.LensEffects;
import com.tacz.guns.client.renderer.scope.ScopeThermalRenderer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ScopeThermalRenderer.class, remap = false)
abstract class ThermalMaskMixin {
    // The original green phosphor model also accounts for near-IR reflectance
    // of actors. Reuse the same depth-tested mask and respect TaCZ's global switch.
    @Inject(method = "hasThermalScope", at = @At("RETURN"), cancellable = true)
    private static void mk1$nearInfrared(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue() && LensEffects.nearInfrared(stack)) cir.setReturnValue(true);
    }
}
