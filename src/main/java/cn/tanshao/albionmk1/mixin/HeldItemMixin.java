package cn.tanshao.albionmk1.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import cn.tanshao.albionmk1.Gear;
import cn.tanshao.albionmk1.Optics;
import cn.tanshao.albionmk1.SwordVisuals;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.particle.ThirdPersonMuzzleParticleManager;
import com.tacz.guns.client.renderer.item.ExternalGunItemVboRenderer;
import com.tacz.guns.client.renderer.item.StaticGunRenderResult;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

@Mixin(value = ExternalGunItemVboRenderer.class, remap = false)
abstract class HeldItemMixin {
    @Inject(method = "tryRender", at = @At("HEAD"), cancellable = true)
    private static void mk1$suppressRifle(ItemStack item, ItemDisplayContext view, boolean lod, PoseStack pose,
                                           MultiBufferSource buffers, int light, int overlay,
                                           CallbackInfoReturnable<StaticGunRenderResult> cir) {
        if (view == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND && Gear.sword(item)
                && SwordVisuals.showSword(ThirdPersonMuzzleParticleManager.currentEntity)) {
            cir.setReturnValue(StaticGunRenderResult.PENDING);
        } else if (Optics.needsPose(item)) {
            // The VBO key covers the attachment ID, not its fold state or the
            // barrel-specific transforms. Route only these through TaCZ's live model.
            cir.setReturnValue(StaticGunRenderResult.UNSUPPORTED);
        }
    }
}
