package cn.tanshao.albionmk1.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import cn.tanshao.albionmk1.Gear;
import cn.tanshao.albionmk1.Mk1Client;
import cn.tanshao.albionmk1.SwordVisuals;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import com.tacz.guns.client.model.IFunctionalRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

@Mixin(value = BedrockGunModel.class, remap = false)
abstract class SwordModelMixin {
    @Unique private boolean mk1$showBlade;

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemStack;" +
            "Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/client/renderer/RenderType;IIFFFF" +
            "Lnet/minecraft/client/renderer/MultiBufferSource;)V", at = @At("HEAD"))
    private void mk1$begin(PoseStack pose, ItemStack item, ItemDisplayContext view, RenderType type,
                           int light, int overlay, float red, float green, float blue, float alpha,
                           MultiBufferSource buffers, CallbackInfo ci) {
        mk1$showBlade = view.firstPerson() && Mk1Client.localBlade() && Gear.sword(item);
        if (mk1$showBlade) {
            var edge = ((BedrockGunModel) (Object) this).getNode("lake_blade");
            if (edge != null) edge.illuminated = true;
            SwordVisuals.firstPerson((BedrockGunModel) (Object) this, pose, buffers);
        }
    }

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemStack;" +
            "Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/client/renderer/RenderType;IIFFFF" +
            "Lnet/minecraft/client/renderer/MultiBufferSource;)V", at = @At("RETURN"))
    private void mk1$glow(PoseStack pose, ItemStack item, ItemDisplayContext view, RenderType type,
                          int light, int overlay, float red, float green, float blue, float alpha,
                          MultiBufferSource buffers, CallbackInfo ci) {
        if (mk1$showBlade) SwordVisuals.bloom((BedrockGunModel) (Object) this, pose, buffers, view);
    }

    @Inject(method = "attachmentAdapterNodeRender", at = @At("RETURN"))
    private void mk1$adapter(BedrockPart node, CallbackInfoReturnable<IFunctionalRenderer> cir) {
        if (mk1$showBlade) {
            for (BedrockPart child : node.children) {
                if ("mk1_blade".equals(child.name)) child.visible = true;
            }
        }
    }
}
