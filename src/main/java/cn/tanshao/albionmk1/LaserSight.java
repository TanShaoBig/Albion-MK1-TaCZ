package cn.tanshao.albionmk1;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.IAttachment;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import com.tacz.guns.client.model.functional.BeamRenderer;
import com.tacz.guns.util.LaserColorUtil;
import com.tacz.guns.util.time.GunTime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

/** The animated emitter and the dot share one ray and one render pass.
 * Raycasts here are purely visual. TaCZ still handles the shot and impact. */
public final class LaserSight {
    private static final double EMITTER_DEPTH = .48;
    private static final int RINGS = 8, SEGMENTS = 20;
    private static final float[] X = new float[SEGMENTS + 1], Y = new float[SEGMENTS + 1];
    private static final float[] WHITE = new float[RINGS + 1];
    private static final int[] ALPHA = new int[RINGS + 1];

    static {
        // Sample the original laser LUT and lens-disc shader once. Interpolating
        // adjacent rings avoids stepping and keeps the dot on the beam's tip.
        for (int i = 0; i <= SEGMENTS; i++) {
            X[i] = (float)Math.cos(i * Math.PI * 2 / SEGMENTS);
            Y[i] = (float)Math.sin(i * Math.PI * 2 / SEGMENTS);
        }
        for (int i = 0; i <= RINGS; i++) {
            double t = 1 - (double)i/RINGS;
            double radial = t*t*(3-2*t);
            double core = Math.pow(radial, 2.4), halo = Math.pow(radial, .85);
            WHITE[i] = (float)(core * .58);
            ALPHA[i] = (int)Math.round(255 * Math.min(.60, core*.42 + halo*.2));
        }
    }

    private static Vec3 lastDirection, lastAxis, lastOrigin, hitPoint, normal;
    private static ResourceLocation laser;
    private static long next;
    private static int reach;
    private static double focus, beamLength;
    private static boolean focused;

    static void reset() {
        lastDirection = lastAxis = lastOrigin = hitPoint = normal = null;
        laser = null;
        next = 0;
    }

    // Positions in the hand pass point down -Z. Bring the emitter to arm's
    // length, preserving its screen position through the two FOV projections.
    static double unit(float modelZ) {
        return EMITTER_DEPTH / Math.max(3.5/16, -modelZ);
    }

    static void zero(Vector3f emitter, Vector3f axis, double distance) {
        Vector3f aim = new Vector3f(0, 0, (float)(-distance / unit(emitter.z))).sub(emitter);
        if (aim.lengthSquared() < 1e-8f) return;
        aim.normalize();
        // Never rotate the beam through a nearby obstacle or across the
        // screen during the draw animation.
        if (axis.dot(aim) >= .94f) axis.set(aim);
    }

    static double reproject(double along, double incidence, double previous, double max) {
        if (incidence >= -.001) return 0;
        double distance = along / incidence;
        return distance > 0 && distance <= max && Math.abs(distance-previous) <= 1 ? distance : 0;
    }

    static boolean showDot(boolean canted, boolean aiming, float raised) {
        return canted || !aiming && raised <= 0;
    }

    public static boolean render(ItemStack part, PoseStack pose, ItemDisplayContext context,
                                 List<BedrockPart> path, MultiBufferSource buffers) {
        if (!context.firstPerson() || part == null || !(part.getItem() instanceof IAttachment attachment)) return false;
        var id = attachment.getAttachmentId(part);
        if (!Mk1.ID.equals(id.getNamespace()) || !OpticData.DATA.lasers().contains(id.getPath())) return false;
        var mc = Minecraft.getInstance();
        var p = mc.player;
        if (p == null || mc.getCameraEntity() != p || !Gear.matches(p.getMainHandItem())
                || Mk1Client.localBlade() || mc.screen != null) {
            reset();
            return false;
        }
        var index = TimelessAPI.getClientAttachmentIndex(id).orElse(null);
        if (index == null || index.getLaserConfig() == null) return false;
        var config = index.getLaserConfig();
        if (config.getLength() <= 0) return false;
        var op = IClientPlayerGunOperator.fromLocalPlayer(p);
        float raw = op.getClientAimingProgress(mc.getFrameTime());
        float raised = ViewDynamics.raise(p.getMainHandItem(), raw, raw);
        boolean canted = Gear.laserAim(p.getMainHandItem());
        boolean align = canted && raised >= .90f;
        var camera = mc.gameRenderer.getMainCamera();
        var eye = camera.getPosition();
        var forward = new Vec3(camera.getLookVector());
        var left = new Vec3(camera.getLeftVector());
        var up = new Vec3(camera.getUpVector());
        var emitter = new Vector3f();
        var axis = new Vector3f(0,0,-1);
        pose.pushPose();
        try {
            for (var bone : path) bone.translateAndRotateAndScale(pose);
            var matrix = pose.last().pose();
            matrix.getTranslation(emitter);
            matrix.transformDirection(axis).normalize();
        } finally {
            pose.popPose();
        }
        if (emitter.z >= -.001f || !axis.isFinite() || axis.z >= -.001f) return true;
        float focal = RenderSystem.getProjectionMatrix().m11();
        double ratio = focal * Math.tan(Math.toRadians(ViewDynamics.worldFov() * .5));
        double unit = unit(emitter.z);
        Vec3 origin = eye.add(forward.scale(EMITTER_DEPTH))
                .add(left.scale(-emitter.x * ratio * unit)).add(up.scale(emitter.y * ratio * unit));
        long now = GunTime.nowMillis();
        boolean sample = lastDirection == null || forward.distanceToSqr(lastDirection) > .000037
                || origin.distanceToSqr(lastOrigin) > .0025 || now >= next || now < next-38
                || reach != config.getLength() || focused != align || !id.equals(laser);
        if (align) {
            if (sample) focus = Math.min(config.getLength(),
                    Optics.trace(p, eye, eye.add(forward.scale(config.getLength()))));
            zero(emitter, axis, focus);
        }
        Vec3 vector = forward.scale(-axis.z).add(left.scale(-axis.x * ratio)).add(up.scale(axis.y * ratio));
        double length = vector.length();
        if (length < .00001) return true;
        Vec3 direction = vector.scale(1/length);
        if (sample || direction.distanceToSqr(lastAxis) > .000037) {
            lastDirection = forward;
            lastOrigin = origin;
            lastAxis = direction;
            laser = id;
            next = now + 38;
            reach = config.getLength();
            focused = align;
            normal = hitPoint = null;
            if (Double.isFinite(Optics.trace(p, eye, origin))) beamLength = 0;
            else {
                // A clear camera ray does not guarantee a clear side rail.
                var hit = Optics.surface(p, origin, origin.add(direction.scale(reach)));
                beamLength = hit.getType() == HitResult.Type.MISS ? Double.POSITIVE_INFINITY
                        : origin.distanceTo(hit.getLocation());
                if (beamLength > 0 && beamLength <= reach && hit instanceof BlockHitResult block) {
                    hitPoint = block.getLocation();
                    normal = Vec3.atLowerCornerOf(block.getDirection().getNormal());
                }
            }
        }
        double distance = beamLength;
        if (normal != null) {
            distance = reproject(hitPoint.subtract(origin).dot(normal), direction.dot(normal), beamLength, reach);
            if (distance == 0) reset();
        }
        if (distance <= 0) return true;
        float travel = (float)(Math.min(reach, distance) / (unit * length));
        var beam = new PoseStack();
        beam.translate(emitter.x, emitter.y, emitter.z);
        beam.mulPose(new Quaternionf().rotationTo(new Vector3f(0,0,-1), axis));
        beam.scale(1, 1, travel/reach);
        BeamRenderer.renderLaserBeamUnaccelerated(part, beam, context, buffers);
        if (distance <= reach && showDot(canted, op.isAim(), raised)) {
            Vector3f end = new Vector3f(axis).mul(travel).add(emitter);
            // Albion uses a soft sprite. Keep the same world footprint with
            // a translucent fringe and a smaller bright core in the hand pass.
            float spot = (float)(.085 * Math.min(1.55, .65 + distance*.055) / (unit * length));
            int color = LaserColorUtil.getLaserColor(part, config);
            disc(buffers.getBuffer(RenderType.lightning()), end, spot * .86f, color);
        }
        return true;
    }

    private static void disc(VertexConsumer out, Vector3f center, float size, int color) {
        int previous = tint(color, 0);
        for (int i = 1; i <= RINGS; i++) {
            int ring = tint(color, i);
            float a = size*(i-1)/RINGS, b = size*i/RINGS;
            for (int j = 0; j < SEGMENTS; j++) {
                vertex(out, center, a, j, previous);
                vertex(out, center, b, j, ring);
                vertex(out, center, b, j+1, ring);
                vertex(out, center, a, j+1, previous);
            }
            previous = ring;
        }
    }

    static int tint(int color, int ring) {
        int red = (color >> 16)&255, green = (color >> 8)&255, blue = color&255;
        float white = WHITE[ring];
        return (ALPHA[ring]<<24) | (Math.round(red + white*(255-red))<<16)
                | (Math.round(green + white*(255-green))<<8) | Math.round(blue + white*(255-blue));
    }

    private static void vertex(VertexConsumer out, Vector3f center, float r, int j, int color) {
        out.vertex(center.x+r*X[j], center.y+r*Y[j], center.z)
                .color(color>>16&255, color>>8&255, color&255, color>>>24).endVertex();
    }
}
