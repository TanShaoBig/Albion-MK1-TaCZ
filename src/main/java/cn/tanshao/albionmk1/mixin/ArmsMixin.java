package cn.tanshao.albionmk1.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import cn.tanshao.albionmk1.SwordVisuals;
import com.tacz.guns.client.animation.third.InnerThirdPersonManager;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;

@Mixin(value = InnerThirdPersonManager.class, remap = false)
abstract class ArmsMixin {
    @Inject(method = "setRotationAnglesHead", at = @At("RETURN"))
    private static void mk1$arms(LivingEntity player, ModelPart right, ModelPart left, ModelPart body,
                                 ModelPart head, float swing, CallbackInfo ci) {
        SwordVisuals.arms(player, right, left, body);
    }
}
