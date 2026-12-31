package cn.tanshao.albionmk1;

import com.google.gson.Gson;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.WeakHashMap;

/** A short ribbon between the moving blade's root and tip, in rendered view space. */
final class BladeTrail {
    private record Config(float[] base, float[] tip, Map<String, float[]> windows) {}
    private static final Config CONFIG = new Gson().fromJson(Optics.VISUALS.get("trail"), Config.class);
    private static final BladeTrail LOCAL = new BladeTrail();
    private static final Map<LivingEntity, BladeTrail> WORLD = new WeakHashMap<>();

    private record Sample(float time, Vector3f base, Vector3f tip) {}
    private final ArrayDeque<Sample> history = new ArrayDeque<>();
    private long attack;

    static void first(PoseStack pose, MultiBufferSource buffers) {
        LOCAL.render(Minecraft.getInstance().player, pose, buffers, 0.67f);
    }

    static void third(LivingEntity player, PoseStack pose, MultiBufferSource buffers) {
        WORLD.computeIfAbsent(player, e -> new BladeTrail()).render(player, pose, buffers, 1);
    }

    private static Vector3f position(PoseStack pose, float[] point) {
        return pose.last().pose().transformPosition(new Vector3f(point).mul(1 / 16f));
    }

    private static void vertex(VertexConsumer v, Vector3f p, float opacity, boolean rim) {
        int alpha = Mth.clamp((int) (opacity * (rim ? 185 : 20)), 0, 255);
        v.vertex(p.x, p.y, p.z).color(35, rim ? 201 : 116, 255, alpha).endVertex();
    }

    private void render(LivingEntity player, PoseStack pose, MultiBufferSource buffers, float strength) {
        var clip = Mk1Client.playback(player);
        if (clip == null || !clip.stage().attacking()) {
            history.clear();
            return;
        }
        if (attack != clip.started()) {
            history.clear();
            attack = clip.started();
        }
        float t = clip.elapsed();
        float[] window = CONFIG.windows.get(clip.stage().clip());
        if (window == null || t < window[0]) return;
        while (!history.isEmpty() && t - history.peek().time > window[2]) history.remove();
        if (t <= window[1] && (history.isEmpty() || t - history.getLast().time > 0.003f)) {
            history.add(new Sample(t, position(pose, CONFIG.base), position(pose, CONFIG.tip)));
        }
        if (history.size() < 2) return;
        var buffer = buffers.getBuffer(RenderType.lightning());
        Sample previous = null;
        float alpha = 0;
        for (var s : history) {
            float next = strength * window[3] * (1 - (t - s.time) / window[2]);
            if (previous != null) {
                vertex(buffer, previous.base, alpha, false);
                vertex(buffer, previous.tip, alpha, true);
                vertex(buffer, s.tip, next, true);
                vertex(buffer, s.base, next, false);
            }
            previous = s;
            alpha = next;
        }
    }
}
