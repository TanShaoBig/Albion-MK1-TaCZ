package cn.tanshao.albionmk1;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import com.tacz.guns.compat.oculus.OculusCompat;
import com.tacz.guns.util.RenderHelper;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Vector3f;

/** Screen-facing soft light plus an emissive surface for the live emitter only. */
final class BladeBloom {
    // From the lake_blade pivot to the leading tip, in model pixels.
    private static final float LENGTH = 51.07215f / 16;
    private static final float[] RADIUS = {0, .65f, 1.25f, 1.85f, 2.8f, 4.1f, 5.75f, 7.5f};
    private static final int[] ALPHA = {177, 166, 136, 98, 62, 28, 9, 0};
    private static final float[] ALONG = {0, .055f, .93f, 1, 1.045f};
    private static final float[] STRENGTH = {0, 1, 1, .51f, 0};
    private static final ResourceLocation WHITE = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/misc/white.png");

    // Called immediately after the sword's opaque render, before TaCZ clears the
    // hand animation. Use entity vertex formats for Oculus' two hand passes.
    static void render(BedrockPart edge, PoseStack pose, MultiBufferSource buffers, ItemDisplayContext view) {
        if (edge == null || !edge.visible || edge.zScale <= .0001f || OculusCompat.isRenderShadow()) return;
        Vector3f start = new Vector3f(), tip = new Vector3f(0, 0, -LENGTH);
        float unit;
        pose.pushPose();
        try {
            edge.translateAndRotateAndScale(pose);
            var transform = pose.last().pose();
            transform.getTranslation(start);
            transform.transformPosition(tip);
            unit = transform.transformDirection(new Vector3f(1f / 16, 0, 0)).length();
        } finally {
            pose.popPose();
        }
        // Keep the UV-mapped facets visible under the emissive layer. Use the
        // same mesh and depth test so the guard and hands can occlude the blade.
        var core = RenderType.entityTranslucentEmissive(WHITE);
        edge.render(pose, view, buffers.getBuffer(core), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                .17f, .81f, 1f, .52f, buffers);
        if (view.firstPerson() && !OculusCompat.endBatch(buffers)) RenderHelper.endBatch(buffers, core);

        float dx = start.z * tip.y - start.y * tip.z;
        float dy = start.x * tip.z - start.z * tip.x;
        float norm = (float) Math.sqrt(dx * dx + dy * dy);
        if (!(norm > 1e-7f) || !Float.isFinite(norm) || !(unit > 0)) return;
        float power = Math.min(1, edge.zScale * 3);
        // Vanilla eyes is a depth-tested ONE/ONE emissive material. Put the
        // falloff in RGB, so zero-energy vertices cannot wash out the world.
        var halo = RenderType.eyes(WHITE);
        VertexConsumer v = buffers.getBuffer(halo);
        Vector3f a = new Vector3f(), b = new Vector3f();
        for (int i = 1; i < ALONG.length; i++) {
            start.lerp(tip, ALONG[i - 1], a);
            start.lerp(tip, ALONG[i], b);
            // A spin can put the tip behind the eye. Stop there before
            // sizing the ribbon, so clipping never stretches it over the HUD.
            if (a.z >= 0 && b.z >= 0) continue;
            if (a.z > 0) a.lerp(b, a.z / (a.z - b.z));
            if (b.z > 0) b.lerp(a, b.z / (b.z - a.z));
            float ra = Math.min(unit, Math.abs(a.z) * .037f);
            float rb = Math.min(unit, Math.abs(b.z) * .037f);
            for (int sign = -1; sign <= 1; sign += 2) {
                float x = sign * dx / norm, y = sign * dy / norm;
                for (int j = 1; j < RADIUS.length; j++) {
                    // Eyes culls back faces. Mirror the order as well as the offset.
                    int left = sign > 0 ? j - 1 : j, right = sign > 0 ? j : j - 1;
                    vertex(v, a, x, y, ra, left, power * STRENGTH[i - 1]);
                    vertex(v, b, x, y, rb, left, power * STRENGTH[i]);
                    vertex(v, b, x, y, rb, right, power * STRENGTH[i]);
                    vertex(v, a, x, y, ra, right, power * STRENGTH[i - 1]);
                }
            }
        }
        if (view.firstPerson() && !OculusCompat.endBatch(buffers)) RenderHelper.endBatch(buffers, halo);
    }

    private static void vertex(VertexConsumer v, Vector3f p, float x, float y, float unit, int j, float power) {
        float r = unit * RADIUS[j];
        int a = Math.round(ALPHA[j] * power);
        v.vertex(p.x + x * r, p.y + y * r, p.z)
                .color(a / 10, a * (208 - 10 * j) / 255, a, a)
                .uv(.5f,.5f).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                .normal(0,0,1).endVertex();
    }
}
