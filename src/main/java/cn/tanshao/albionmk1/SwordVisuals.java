package cn.tanshao.albionmk1;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.client.animation.third.AnimationRenderContext;
import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

@Mod.EventBusSubscriber(modid = Mk1.ID, value = Dist.CLIENT)
public final class SwordVisuals {
    private static final float RAD = Mth.DEG_TO_RAD;
    private static final Map<String, Clip> CLIPS = new HashMap<>();
    private static final Map<String, Map<String, Bone>> PARTS = new HashMap<>();

    static {
        var json = Optics.VISUALS;
        json.getAsJsonObject("third_person").entrySet().forEach(e ->
                CLIPS.put(e.getKey(), new Clip(e.getValue().getAsJsonObject())));
        CLIPS.put("run", new Clip(json.getAsJsonObject("run")));
        json.getAsJsonObject("mechanism").entrySet().forEach(e -> {
            Map<String, Bone> parts = new HashMap<>();
            e.getValue().getAsJsonObject().entrySet().forEach(p ->
                    parts.put(p.getKey(), new Bone(p.getValue().getAsJsonObject())));
            PARTS.put(e.getKey(), parts);
        });
    }

    private static Vector3f vector(JsonElement src) {
        var v = src.getAsJsonArray();
        return new Vector3f(v.get(0).getAsFloat(), v.get(1).getAsFloat(), v.get(2).getAsFloat());
    }

    /** Source curves are already sampled by the Albion rig. Interpolate in clip time. */
    private static final class Curve {
        final float[] times;
        final Vector3f[] values;

        Curve(JsonElement src, float fallback) {
            var frames = new TreeMap<Float, Vector3f>();
            if (src == null) frames.put(0f, new Vector3f(fallback));
            else if (src.isJsonArray()) frames.put(0f, vector(src));
            else src.getAsJsonObject().entrySet().forEach(k ->
                    frames.put(Float.parseFloat(k.getKey()), vector(k.getValue())));
            times = new float[frames.size()];
            values = frames.values().toArray(Vector3f[]::new);
            int i = 0;
            for (float t : frames.keySet()) times[i++] = t;
        }

        Vector3f at(float t) {
            int i = Arrays.binarySearch(times, t);
            if (i >= 0) return values[i];
            i = -1 - i;
            if (i == 0 || i == times.length) return values[Math.max(i - 1, 0)];
            float weight = (t - times[i - 1]) / (times[i] - times[i - 1]);
            return values[i - 1].lerp(values[i], weight, new Vector3f());
        }
    }

    private record Bone(Curve position, Curve rotation, Curve scale) {
        Bone(JsonObject bone) {
            this(new Curve(bone.get("position"), 0), new Curve(bone.get("rotation"), 0),
                    new Curve(bone.get("scale"), 1));
        }

        void apply(BedrockPart part, float t) {
            Vector3f p = position.at(t), r = rotation.at(t), s = scale.at(t);
            part.offsetX = p.x / 16;
            part.offsetY = -p.y / 16;
            part.offsetZ = p.z / 16;
            // TaCZ clears additionalQuaternion, but leaves the bind angles in
            // place. A shadow pass must not fold the shared hinge a second time
            // when the first-person animation subsequently applies its 77.5°.
            part.additionalQuaternion.rotationZYX(r.z * RAD, r.y * RAD, r.x * RAD);
            part.xScale = s.x;
            part.yScale = s.y;
            part.zScale = s.z;
        }
    }

    private static final class Clip {
        final float duration, swap, mounted, released;
        final Curve right, left, waist;
        final Bone grip;

        Clip(JsonObject src) {
            duration = src.get("animation_length").getAsFloat();
            swap = src.has("gun_switch") ? src.get("gun_switch").getAsFloat() : -1;
            var interval = src.getAsJsonArray("gun_window");
            mounted = interval == null ? -1 : interval.get(0).getAsFloat();
            released = interval == null ? -1 : interval.get(1).getAsFloat();
            var arms = src.getAsJsonObject("player");
            right = new Curve(arms.getAsJsonObject("rightArm").get("rotation"), 0);
            left = new Curve(arms.getAsJsonObject("leftArm").get("rotation"), 0);
            waist = new Curve(arms.has("waist") ? arms.getAsJsonObject("waist").get("rotation") : null, 0);
            grip = new Bone(src.getAsJsonObject("grip"));
        }
    }

    private static String clipName(LivingEntity entity, Mk1Client.Playback state) {
        return state.stage() == BladeState.Stage.IDLE && entity.isSprinting() ? "run" : state.stage().clip();
    }

    private static float sampleTime(Mk1Client.Playback state, Clip clip) {
        float age = state.elapsed();
        return state.stage() == BladeState.Stage.IDLE ? age % clip.duration : Math.min(age, clip.duration);
    }

    public static boolean showSword(LivingEntity player) {
        if (!Mk1Client.active(player)) return false;
        var state = Mk1Client.playback(player);
        Clip clip = CLIPS.get(clipName(player, state));
        if (clip.mounted >= 0) {
            float age = state.elapsed();
            return age < clip.mounted || age >= clip.released;
        }
        if (clip.swap < 0) return true;
        return state.stage().closing() ? state.elapsed() < clip.swap : state.elapsed() >= clip.swap;
    }

    private static Quaternionf rotation(Vector3f angles) {
        return new Quaternionf().rotationZYX(angles.z * RAD, angles.y * RAD, angles.x * RAD);
    }

    private static void arm(ModelPart model, Vector3f angles, Quaternionf waist, float x) {
        Vector3f shoulder = waist.transform(new Vector3f(x, -10, 0));
        model.setPos(shoulder.x, shoulder.y + 12, shoulder.z);
        var r = waist.mul(rotation(angles), new Quaternionf()).getEulerAnglesZYX(new Vector3f());
        model.setRotation(r.x, r.y, r.z);
    }

    public static void arms(LivingEntity entity, ModelPart right, ModelPart left, ModelPart body) {
        if (!Mk1Client.active(entity) || AnimationRenderContext.isFirstPersonHand(entity)) return;
        var state = Mk1Client.playback(entity);
        var clip = CLIPS.get(clipName(entity, state));
        float t = sampleTime(state, clip);
        Vector3f waist = clip.waist.at(t);
        body.setRotation(waist.x * RAD, waist.y * RAD, waist.z * RAD);
        var turn = rotation(waist);
        arm(right, clip.right.at(t), turn, -5);
        arm(left, clip.left.at(t), turn, 5);
    }

    public static void firstPerson(BedrockGunModel model, PoseStack pose, MultiBufferSource buffer) {
        BedrockPart root = model.getNode("lake_sword");
        if (root == null) return;
        pose.pushPose();
        try {
            transformPath(pose, root);
            BladeTrail.first(pose, buffer);
        } finally {
            pose.popPose();
        }
    }

    public static void bloom(BedrockGunModel model, PoseStack pose, MultiBufferSource buffer, ItemDisplayContext view) {
        BedrockPart root = model.getNode("lake_sword");
        if (root == null) return;
        pose.pushPose();
        try {
            transformPath(pose, root);
            BladeBloom.render(model.getNode("lake_blade"), pose, buffer, view);
        } finally {
            pose.popPose();
        }
    }

    private static void transformPath(PoseStack pose, BedrockPart node) {
        if (node.getParent() != null) transformPath(pose, node.getParent());
        node.translateAndRotateAndScale(pose);
    }

    static void applyMechanism(String clip, float t, Function<String, BedrockPart> lookup) {
        var mechanism = PARTS.getOrDefault(clip, PARTS.get("idle"));
        for (var part : mechanism.entrySet()) {
            var node = lookup.apply(part.getKey());
            if (node != null) part.getValue().apply(node, t);
        }
    }

    @SubscribeEvent public static void thirdPerson(RenderPlayerEvent.Post event) {
        var player = event.getEntity();
        if (!showSword(player) || player.isInvisible() || player.isSpectator()) return;
        var state = Mk1Client.playback(player);
        var display = TimelessAPI.getGunDisplay(player.getMainHandItem()).orElse(null);
        if (display == null) return;
        var model = display.getGunModel();
        if (model == null || model.getNode("lake_sword") == null) return;
        var sword = model.getNode("lake_sword");
        String name = clipName(player, state);
        var clip = CLIPS.get(name);
        float t = sampleTime(state, clip);
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            float yaw = Mth.rotLerp(event.getPartialTick(), player.yBodyRotO, player.yBodyRot);
            pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
            pose.scale(-0.9375f, -0.9375f, 0.9375f);
            pose.translate(0, -1.501f, 0);
            pose.translate(0, 0.75, 0);
            pose.mulPose(rotation(clip.waist.at(t)));
            pose.translate(0, -0.75, 0);
            Vector3f pos = clip.grip.position.at(t), scale = clip.grip.scale.at(t);
            pose.translate(pos.x / 16, (24 - pos.y) / 16, pos.z / 16);
            pose.mulPose(rotation(clip.grip.rotation.at(t)));
            pose.scale(scale.x, scale.y, scale.z);
            var buffers = event.getMultiBufferSource();
            BladeTrail.third(player, pose, buffers);
            // The original stock pivot has already been accounted for by the body-space grip.
            pose.translate(-sword.x / 16, -sword.y / 16, -sword.z / 16);
            applyMechanism(name, t, model::getNode);
            var edge = model.getNode("lake_blade");
            if (edge != null) edge.illuminated = true;
            var consumer = buffers.getBuffer(RenderType.entityCutout(display.getModelTexture()));
            sword.render(pose, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                    consumer, event.getPackedLight(), OverlayTexture.NO_OVERLAY, 1, 1, 1, 1, buffers);
            pose.pushPose();
            try {
                sword.translateAndRotateAndScale(pose);
                BladeBloom.render(edge, pose, buffers, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND);
            } finally {
                pose.popPose();
            }
        } finally {
            model.cleanAnimationTransform();
            pose.popPose();
        }
    }
}
