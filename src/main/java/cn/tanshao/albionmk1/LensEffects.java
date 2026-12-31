package cn.tanshao.albionmk1;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.client.renderer.scope.ScopeThermalRenderer;
import com.tacz.guns.client.renderer.scope.ScopeVisionMode;
import com.tacz.guns.client.resource.pojo.display.attachment.ScopeLensConfig;
import com.tacz.guns.config.client.RenderConfig;
import com.tacz.guns.util.time.GunTime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

/** One additional world-depth texture, allocated only while using a digital lens. */
@Mod.EventBusSubscriber(modid = Mk1.ID, value = Dist.CLIENT)
public final class LensEffects {
    private static ShaderInstance sensor, previous;
    private static int depth, width, height;
    private static boolean validDepth;
    private static final Matrix4f inverseProjection = new Matrix4f();
    private static float pitch;

    public static boolean nearInfrared(ItemStack gun) {
        if (sensor == null || !RenderConfig.SCOPE_THERMAL_ENABLE.get()) return false;
        var key = Gear.scope(gun);
        var profile = Optics.profile(key);
        if (profile == null || !profile.digital()) return false;
        var index = TimelessAPI.getClientAttachmentIndex(key).orElse(null);
        return index != null && index.getScopeLens() != null
                && index.getScopeLens().getVisionMode() == ScopeVisionMode.NIGHT_VISION_GREEN;
    }

    @Mod.EventBusSubscriber(modid = Mk1.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Registration {
        @SubscribeEvent
        public static void register(RegisterShadersEvent event) {
            sensor = null;
            previous = null;
            try {
                event.registerShader(new ShaderInstance(event.getResourceProvider(), Gear.id("sensor"),
                        DefaultVertexFormat.POSITION), instance -> sensor = instance);
            } catch (IOException e) {
                LogUtils.getLogger().warn("Could not load the MK1 sensor, retaining the TaCZ lens", e);
            }
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (depth != 0) GlStateManager._deleteTexture(depth);
        depth = width = height = 0;
        validDepth = false;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void capture(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        validDepth = false;
        Minecraft mc = Minecraft.getInstance();
        if (sensor == null || mc.player == null || !RenderConfig.EXPERIMENTAL_SCOPE_LENS.get()) return;
        var key = Gear.scope(mc.player.getMainHandItem());
        var profile = Optics.profile(key);
        if (profile == null || !profile.digital()) return;
        var index = TimelessAPI.getClientAttachmentIndex(key).orElse(null);
        if (index == null || index.getScopeLens() == null) return;
        var mode = index.getScopeLens().getVisionMode();
        if (mode == ScopeVisionMode.NORMAL || mode.isThermal() && !RenderConfig.SCOPE_THERMAL_ENABLE.get()) return;

        // The hand pass clears the game depth buffer. Snapshot the world before
        // that happens. Never sample a hand, or reuse last frame's depth on resize.
        RenderTarget main = mc.getMainRenderTarget();
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if (draw == 0 || draw != main.frameBufferId || main.width <= 0 || main.height <= 0
                || main.getDepthTextureId() < 0) return;
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, draw);
            if (depth == 0) depth = GlStateManager._genTexture();
            GlStateManager._bindTexture(depth);
            if (width != main.width || height != main.height) {
                width = main.width;
                height = main.height;
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH_COMPONENT24, width, height,
                        0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, (ByteBuffer) null);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL30.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL30.GL_CLAMP_TO_EDGE);
            }
            GlStateManager._glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
            inverseProjection.set(event.getProjectionMatrix()).invert();
            pitch = event.getCamera().getXRot() * SightSolver.RAD;
            validDepth = inverseProjection.isFinite();
        } finally {
            GlStateManager._bindTexture(bound);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        }
    }

    public static void select(ScopeLensConfig config, ScopeVisionMode mode) {
        ShaderInstance original = RenderSystem.getShader();
        if (sensor == null || original == null || mode == ScopeVisionMode.NORMAL
                || mode.isThermal() && !RenderConfig.SCOPE_THERMAL_ENABLE.get()) return;
        var profile = Optics.digital(config);
        if (profile == null) return;
        var center = original.getUniform("LensCenter");
        var radius = original.getUniform("LensRadius");
        if (center == null || radius == null) return;
        FloatBuffer c = center.getFloatBuffer(), r = radius.getFloatBuffer();
        var main = Minecraft.getInstance().getMainRenderTarget();
        boolean scene = validDepth && width == main.width && height == main.height;
        boolean mask = ScopeThermalRenderer.isReady(main.width, main.height);
        sensor.setSampler("SceneDepth", scene ? depth : RenderSystem.getShaderTexture(0));
        sensor.safeGetUniform("WorldInverse").set(inverseProjection);
        sensor.safeGetUniform("Aperture").set(c.get(0), c.get(1), r.get(0), r.get(1));
        sensor.safeGetUniform("Tuning").set(profile.contrast(), profile.grain(), profile.scanline(), profile.intensity());
        sensor.safeGetUniform("Signal").set((GunTime.nowMillis()%60000L) * .001f, pitch, scene ? 1f : 0f, mask ? 1f : 0f);
        sensor.safeGetUniform("Preset").set(switch (mode) {
            case THERMAL_WHITE_HOT -> 2;
            case THERMAL_BLACK_HOT -> 3;
            case NIGHT_VISION_GREEN -> 5;
            default -> 8;
        });
        previous = original;
        RenderSystem.setShader(() -> sensor);
    }

    public static void restore() {
        if (previous == null) return;
        ShaderInstance original = previous;
        previous = null;
        RenderSystem.setShader(() -> original);
    }
}
