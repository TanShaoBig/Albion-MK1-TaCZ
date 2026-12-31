package cn.tanshao.albionmk1.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import cn.tanshao.albionmk1.Optics;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.model.BedrockAttachmentModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

@Mixin(value = BedrockAttachmentModel.class, remap = false)
abstract class AttachmentMixin {
    private static final String DRAW = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;" +
            "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemDisplayContext;" +
            "Lnet/minecraft/client/renderer/RenderType;IIFLnet/minecraft/client/renderer/MultiBufferSource;)V";

    @Inject(method = DRAW, at = @At("HEAD"))
    private void mk1$apply(ItemStack part, ItemStack gun, PoseStack pose, ItemDisplayContext view,
                           RenderType type, int light, int overlay, float alpha, MultiBufferSource buffers, CallbackInfo ci) {
        Optics.transform((BedrockAttachmentModel) (Object) this, part, gun, view.firstPerson(), false);
    }

    @Inject(method = DRAW, at = @At("RETURN"))
    private void mk1$restore(ItemStack part, ItemStack gun, PoseStack pose, ItemDisplayContext view,
                             RenderType type, int light, int overlay, float alpha, MultiBufferSource buffers, CallbackInfo ci) {
        var model = (BedrockAttachmentModel) (Object) this;
        try {
            Optics.drawReflex(model, part, pose, view, light, overlay, alpha, buffers);
        } finally {
            Optics.transform(model, part, gun, view.firstPerson(), true);
        }
    }
}
