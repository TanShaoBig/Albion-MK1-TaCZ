package cn.tanshao.albionmk1.mixin;

import cn.tanshao.albionmk1.LaserSight;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import com.tacz.guns.client.model.functional.BeamRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(value = BeamRenderer.class, remap = false)
abstract class BeamMixin {
    @Inject(method = "renderLaserBeam", at = @At("HEAD"), cancellable = true)
    private static void mk1$focus(ItemStack part, PoseStack pose, ItemDisplayContext view,
                                  List<BedrockPart> path, MultiBufferSource buffers, CallbackInfo ci) {
        if (LaserSight.render(part, pose, view, path, buffers)) ci.cancel();
    }
}
