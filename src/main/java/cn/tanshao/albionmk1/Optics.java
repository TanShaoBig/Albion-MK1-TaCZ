package cn.tanshao.albionmk1;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.compat.oculus.OculusCompat;
import com.tacz.guns.util.RenderHelper;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemDisplayContext;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.api.item.nbt.AttachmentItemDataAccessor;
import com.tacz.guns.client.model.BedrockAttachmentModel;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import com.tacz.guns.client.renderer.scope.ScopeVisionMode;
import com.tacz.guns.client.resource.index.ClientAttachmentIndex;
import com.tacz.guns.client.resource.pojo.display.attachment.ScopeLensConfig;
import com.tacz.guns.util.time.GunTime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.io.InputStreamReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class Optics {
    private record Motion(float[][] position, float[][] rotation) {}
    private record Deploy(float duration, int range_limit, Map<String, Motion> bones) {}

    private static final String REFLEX = "mk1_reflex_glass";
    private static final Gson GSON = new Gson();
    static final JsonObject VISUALS = load();
    private static final Deploy WIND = GSON.fromJson(VISUALS.get("falcon_windeye"), Deploy.class);
    private static final Deploy MAG = GSON.fromJson(VISUALS.get("falcon_windeye_magnifier"), Deploy.class);
    private static final ResourceLocation LONG = Gear.id("mk1_long");
    private static final ResourceLocation SWIFT = Gear.id("mk1_swift");
    private static final ResourceLocation DRAGON = Gear.id("falcon_evildragon_suppressor");
    private static final ResourceLocation GRIP = Gear.id("falcon_mag_grip");
    private static final ResourceLocation SICKLE = Gear.id("falcon_sickle");

    private static JsonObject load() {
        try (var reader = new InputStreamReader(Objects.requireNonNull(
                Optics.class.getResourceAsStream("/mk1_visuals.json")), StandardCharsets.UTF_8)) {
            return GSON.fromJson(reader, JsonObject.class);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read MK1 display data", e);
        }
    }

    private static ItemStack held() {
        if (!RenderSystem.isOnRenderThread()) return ItemStack.EMPTY;
        LocalPlayer p = Minecraft.getInstance().player;
        return p == null ? ItemStack.EMPTY : p.getMainHandItem();
    }

    static OpticData.Profile profile(ResourceLocation scope) {
        return Gear.optic(scope);
    }

    static OpticData.Profile view(ItemStack gun) {
        var base = profile(Gear.scope(gun));
        return base == null ? null : base.view(deployed(gun), Gear.laserAim(gun));
    }

    static boolean deployed(ItemStack gun) {
        return Gear.deployed(gun);
    }

    public static boolean needsPose(ItemStack stack) {
        if (!Gear.matches(stack)) return false;
        IGun gun = (IGun) stack.getItem();
        if (Gear.windeye(gun.getAttachmentId(stack, AttachmentType.SCOPE))) return true;
        ResourceLocation rifle = gun.getGunId(stack);
        if (LONG.equals(rifle)) {
            return DRAGON.equals(gun.getAttachmentId(stack, AttachmentType.MUZZLE))
                    || GRIP.equals(gun.getAttachmentId(stack, AttachmentType.GRIP));
        }
        return SWIFT.equals(rifle) && SICKLE.equals(gun.getAttachmentId(stack, AttachmentType.GRIP));
    }

    static int zoomIndex(ItemStack gun, OpticData.Profile profile) {
        var tag = Gear.scopeTag(gun);
        return tag == null ? 0 : profile.slot(AttachmentItemDataAccessor.getZoomNumberFromTag(tag));
    }

    private static OpticData.Profile activeProfile(ClientAttachmentIndex index) {
        ItemStack gun = held();
        ResourceLocation scope = Gear.scope(gun);
        var profile = profile(scope);
        if (profile == null || TimelessAPI.getClientAttachmentIndex(scope).orElse(null) != index) return null;
        return profile.view(deployed(gun), Gear.laserAim(gun));
    }

    public static float[] zoom(ClientAttachmentIndex index) {
        var profile = activeProfile(index);
        return profile == null ? null : profile.zoom();
    }

    public static int[] views(ClientAttachmentIndex index) {
        var profile = activeProfile(index);
        return profile == null ? null : profile.views();
    }

    public static float[] viewsFov(ClientAttachmentIndex index) {
        var profile = activeProfile(index);
        return profile == null ? null : profile.fov();
    }

    // Deployment is part of the item. The sensors belong to this player's viewing session.
    private static ResourceLocation sensorScope, movingScope;
    private static UUID sensorId;
    private static int selected = -1, metres = -1;
    private static long nextMeasurement, lastMove;
    private static boolean thermal, range;
    private static float progress;

    static void reset() {
        sensorScope = movingScope = null;
        sensorId = null;
        selected = metres = -1;
        thermal = range = false;
        nextMeasurement = lastMove = 0;
        AimTransform.reset();
        OpticReadout.clear();
        LaserSight.reset();
    }

    private static boolean canSee(LocalPlayer p) {
        Minecraft mc = Minecraft.getInstance();
        return p != null && p.isAlive() && !p.isSpectator() && mc.getCameraEntity() == p
                && mc.options.getCameraType().isFirstPerson() && mc.screen == null && !Mk1Client.localBlade();
    }

    private static boolean live(LocalPlayer p) {
        if (!canSee(p) || Gear.laserAim(p.getMainHandItem())) return false;
        var op = IClientPlayerGunOperator.fromLocalPlayer(p);
        return op.isAim() || op.getClientAimingProgress(Minecraft.getInstance().getFrameTime()) > .001f;
    }

    private static UUID session(ItemStack gun) {
        var tag = gun.getTag();
        return tag != null && tag.hasUUID(Gear.SESSION) ? tag.getUUID(Gear.SESSION) : null;
    }

    private static boolean same(LocalPlayer p, ResourceLocation scope, ItemStack gun) {
        return p.getInventory().selected == selected && scope.equals(sensorScope)
                && Objects.equals(sensorId, session(gun));
    }

    static void keys(LocalPlayer p, boolean allowed) {
        ItemStack gun = p.getMainHandItem();
        ResourceLocation scope = Gear.scope(gun);
        boolean wind = Gear.windeye(scope), open = wind && deployed(gun);
        int slot = p.getInventory().selected;
        UUID mount = wind ? session(gun) : null;
        if (selected != slot || !Objects.equals(scope, sensorScope)
                || sensorId != null && !sensorId.equals(mount)) {
            movingScope = null;
            AimTransform.reset();
        }
        if (!open || !same(p, scope, gun)) {
            thermal = range = false;
            nextMeasurement = 0;
            metres = -1;
        }
        selected = slot;
        sensorScope = scope;
        sensorId = mount;
        boolean ready = allowed && wind && canSee(p)
                && GunTime.nowMillis() >= IClientPlayerGunOperator.fromLocalPlayer(p).getDataHolder().clientDrawTimestamp;
        while (Mk1Client.Keys.DEPLOY.consumeClick()) if (ready) Mk1Client.key(Mk1.Action.DEPLOY);
        while (Mk1Client.Keys.THERMAL.consumeClick()) if (ready && open) thermal = !thermal;
        while (Mk1Client.Keys.RANGE.consumeClick()) {
            if (ready && open && Gear.MAGNIFIER.equals(scope)) {
                range = !range;
                nextMeasurement = 0;
            }
        }
    }

    static OpticData.Profile digital(ScopeLensConfig lens) {
        ItemStack gun = held();
        ResourceLocation scope = Gear.scope(gun);
        var profile = profile(scope);
        if (profile == null || !profile.digital()) return null;
        var index = TimelessAPI.getClientAttachmentIndex(scope).orElse(null);
        return index != null && index.getScopeLens() == lens ? profile : null;
    }

    public static ScopeVisionMode vision(ScopeLensConfig lens, ScopeVisionMode original) {
        var profile = digital(lens);
        if (profile == null) return original;
        ItemStack gun = held();
        LocalPlayer p = Minecraft.getInstance().player;
        if (!live(p)) return ScopeVisionMode.NORMAL;
        if (profile.folded() != null && (!thermal || !deployed(gun) || !same(p, Gear.scope(gun), gun)))
            return ScopeVisionMode.NORMAL;
        return switch (profile.presets()[zoomIndex(gun, profile)]) {
            case "thermal_white_hot" -> ScopeVisionMode.THERMAL_WHITE_HOT;
            case "thermal_black_hot" -> ScopeVisionMode.THERMAL_BLACK_HOT;
            // This enum requests TaCZ's depth-tested heat mask. The companion
            // supplies Albion's indigo palette in the lens pass.
            case "thermal_indigo" -> ScopeVisionMode.THERMAL_IRONBOW;
            case "nvg_green" -> ScopeVisionMode.NIGHT_VISION_GREEN;
            default -> original;
        };
    }

    private static float progress(ResourceLocation key, boolean open, float duration) {
        long now = GunTime.nowMillis();
        if (!key.equals(movingScope) || now < lastMove) {
            movingScope = key;
            progress = open ? 1 : 0;
        } else {
            float delta = (now - lastMove) / (1000 * duration);
            progress = Mth.clamp(progress + (open ? delta : -delta), 0, 1);
        }
        lastMove = now;
        return progress;
    }

    private static float sample(float[][] values, int axis, float t) {
        return values == null ? 0 : Mth.lerp(t, values[0][axis], values[1][axis]);
    }

    private static void pose(BedrockPart part, Motion motion, float t, boolean reset) {
        if (part == null) return;
        float unit = reset ? 0 : 1/16f;
        part.offsetX = sample(motion.position, 0, t) * unit;
        part.offsetY = -sample(motion.position, 1, t) * unit;
        part.offsetZ = sample(motion.position, 2, t) * unit;
        float rad = reset ? 0 : Mth.DEG_TO_RAD;
        part.xRot = part.getInitRotX() + sample(motion.rotation, 0, t) * rad;
        part.yRot = part.getInitRotY() + sample(motion.rotation, 1, t) * rad;
        part.zRot = part.getInitRotZ() + sample(motion.rotation, 2, t) * rad;
    }

    /** Both the rangefinder and the angled laser must stop at the first
     * visible surface, including an entity closer than the nearest block. */
    static HitResult surface(LocalPlayer p, Vec3 eye, Vec3 end) {
        var block = p.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        Vec3 limit = block.getType() == HitResult.Type.MISS ? end : block.getLocation();
        var entity = ProjectileUtil.getEntityHitResult(p, eye, limit, new AABB(eye, limit).inflate(1),
                e -> e.isPickable() && !e.isSpectator() && !e.isInvisibleTo(p), eye.distanceToSqr(limit));
        return entity != null ? entity : block;
    }

    static double trace(LocalPlayer p, Vec3 eye, Vec3 end) {
        var hit = surface(p, eye, end);
        return hit.getType() == HitResult.Type.MISS ? Double.POSITIVE_INFINITY : eye.distanceTo(hit.getLocation());
    }

    private static int measure(LocalPlayer p) {
        long now = GunTime.nowMillis();
        if (now < nextMeasurement) return metres;
        nextMeasurement = now + 100;
        int limit = MAG.range_limit;
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vec3 eye = camera.getPosition();
        Vec3 end = eye.add(new Vec3(camera.getLookVector()).scale(limit));
        double d = trace(p, eye, end);
        return metres = d > 0 && d <= limit ? Math.max(1, (int)Math.round(d)) : 0;
    }

    private static void readout(BedrockAttachmentModel model, ItemStack gun, boolean show, float ads) {
        LocalPlayer p = Minecraft.getInstance().player;
        int power = -1, ammo = -1, distance = -1;
        if (show && ads >= .98f && live(p)) {
            var profile = profile(Gear.MAGNIFIER);
            power = Math.round(profile.zoom()[zoomIndex(gun, profile)]);
            var item = (IGun) gun.getItem();
            ammo = item.getCurrentAmmoCount(gun) + (item.hasBulletInBarrel(gun) ? 1 : 0);
            if (range && same(p, Gear.MAGNIFIER, gun)) distance = measure(p);
        }
        OpticReadout.display(model, power, ammo, distance);
    }

    /** TaCZ models are shared between stacks. Restore all mechanical changes after capture. */
    public static void transform(BedrockAttachmentModel model, ItemStack part, ItemStack gun,
                                 boolean firstPerson, boolean reset) {
        if (part == null || !(part.getItem() instanceof IAttachment attachment) || !Gear.matches(gun)) return;
        ResourceLocation key = attachment.getAttachmentId(part);
        var profile = profile(key);
        if (profile != null) {
            Minecraft mc = Minecraft.getInstance();
            float ads = firstPerson && !reset && mc.player != null
                    ? IClientPlayerGunOperator.fromLocalPlayer(mc.player).getClientAimingProgress(mc.getFrameTime()) : 0;
            boolean wind = Gear.windeye(key), mag = Gear.MAGNIFIER.equals(key);
            boolean open = wind && deployed(gun);
            var view = profile.effective(open);
            int window = ads > 0 ? view.activeWindow(ads, zoomIndex(gun, view), Gear.laserAim(gun)) : 0;
            if (wind) {
                Deploy spec = mag ? MAG : WIND;
                float t = firstPerson && !reset ? progress(key, open, spec.duration) : open ? 1 : 0;
                for (var entry : spec.bones.entrySet())
                    pose(model.getNode(entry.getKey()), entry.getValue(), t, reset);
                if (mag) {
                    if (open && t < 1) window = 0;
                    readout(model, gun, !reset && window == 1, ads);
                }
            }
            boolean primary = window == 1, secondary = window == 2;
            // The authored 75/255 reflex pane needs blending. A normal cutout
            // would turn it into an opaque blue rectangle. Keep the active
            // window clear, just as in the original first-person renderer.
            if (model.getNode(REFLEX) != null) {
                glass(model, REFLEX, reset);
                boolean inUse = model.getNode("secondary_rear_lens") != null ? secondary : primary;
                aperture(model, REFLEX, reset || !inUse);
            }
            aperture(model, "division", reset || primary);
            aperture(model, "division_2", reset || secondary);
            aperture(model, "ocular_sight_2", reset || secondary);
            aperture(model, "ocular_scope", reset || primary);
            aperture(model, "ocular", reset || primary);
            aperture(model, "ocular_sight", reset || primary);
            if (model.getNode("scope_body") != null) {
                // Keep normal depth testing across the entire tube at rest.
                // TaCZ's scope path would punch out a projected circle even
                // when seen obliquely or through a different sight.
                boolean dual = model.getNode("ocular_sight_2") != null;
                boolean imaging = primary && (!wind || open);
                model.setIsScope(reset || imaging);
                model.setIsSight(dual || !reset && !imaging);
                glass(model, mag ? "magnifier_lens" : "rear_lens", !imaging);
                glass(model, mag ? "magnifier_front_lens" : "front_lens", !imaging);
            }
            return;
        }
        ResourceLocation rifle = ((IGun) gun.getItem()).getGunId(gun);
        if (LONG.equals(rifle)) {
            if (DRAGON.equals(key)) {
                scale(model, "outer_shell", reset ? 1 : 1.1017218f);
                scale(model, "inner_neck", reset ? 1 : 0.7766519f);
            }
            if (GRIP.equals(key)) scale(model, "grip_pad", reset ? 1 : 4.0171413f);
        } else if (SWIFT.equals(rifle) && SICKLE.equals(key)) {
            BedrockPart root = model.getNode("falcon_sickle");
            if (root != null) root.offsetZ = reset ? 0 : 0.78965f/16;
        }
    }

    /** Draw only the outward-facing pane, after the sight housing wrote depth. */
    public static void drawReflex(BedrockAttachmentModel model, ItemStack part, PoseStack pose,
                                   ItemDisplayContext view, int light, int overlay, float alpha,
                                   MultiBufferSource buffers) {
        var pane = model.getNode(REFLEX);
        if (pane == null || pane.visible || pane.xScale == 0 || part == null
                || !(part.getItem() instanceof IAttachment attachment)) return;
        var key = attachment.getAttachmentId(part);
        if (!Mk1.ID.equals(key.getNamespace())) return;
        var index = TimelessAPI.getClientAttachmentIndex(key).orElse(null);
        if (index == null) return;
        var layer = RenderType.entityTranslucentCull(index.getModelTexture());
        pane.visible = true;
        pane.render(pose, view, buffers.getBuffer(layer), light, overlay, 1, 1, 1, alpha, buffers);
        if (!OculusCompat.endBatch(buffers)) RenderHelper.endBatch(buffers, layer);
    }

    private static void glass(BedrockAttachmentModel model, String name, boolean show) {
        var b = model.getNode(name);
        if (b != null) b.visible = show;
    }

    private static void aperture(BedrockAttachmentModel model, String name, boolean show) {
        var b = model.getNode(name);
        if (b != null) b.xScale = b.yScale = show ? 1 : 0;
    }

    private static void scale(BedrockAttachmentModel model, String name, float z) {
        var b = model.getNode(name);
        if (b != null) b.zScale = z;
    }
}
