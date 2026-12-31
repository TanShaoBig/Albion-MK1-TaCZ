package cn.tanshao.albionmk1;

import com.mojang.blaze3d.platform.InputConstants;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.animation.statemachine.AnimationStateMachine;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.client.input.ShootKey;
import com.tacz.guns.util.time.GunTime;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;

@Mod.EventBusSubscriber(modid = Mk1.ID, value = Dist.CLIENT)
public final class Mk1Client {
    private static final Map<Integer, Playback> SWORDS = new HashMap<>();
    private static final BladeClock BLADE_CLOCK = new BladeClock();
    private static int slot = -1;
    private static AnimationStateMachine<?> bladeMachine;
    private static boolean down;
    private static boolean waitForRelease;
    private static boolean running;

    @Mod.EventBusSubscriber(modid = Mk1.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Keys {
        private static KeyMapping bind(String action, int key) {
            return new KeyMapping("key.albion_mk1." + action, KeyConflictContext.IN_GAME,
                    InputConstants.Type.KEYSYM, key, "key.categories.albion_mk1");
        }
        public static final KeyMapping BLADE = bind("blade", GLFW.GLFW_KEY_K);
        public static final KeyMapping DEPLOY = bind("deploy", GLFW.GLFW_KEY_B);
        public static final KeyMapping THERMAL = bind("thermal", GLFW.GLFW_KEY_N);
        public static final KeyMapping RANGE = bind("range", GLFW.GLFW_KEY_J);

        @SubscribeEvent public static void register(RegisterKeyMappingsEvent event) {
            event.register(BLADE);
            event.register(DEPLOY);
            event.register(THERMAL);
            event.register(RANGE);
        }
    }

    record Playback(BladeState.Stage stage, long started) {
        float elapsed() { return (System.nanoTime() - started) / 1_000_000_000f; }
    }

    static Playback playback(LivingEntity entity) { return SWORDS.get(entity.getId()); }

    public static boolean active(LivingEntity entity) {
        return entity != null && SWORDS.containsKey(entity.getId()) && Gear.sword(entity.getMainHandItem());
    }

    public static boolean localBlade() { return active(Minecraft.getInstance().player); }

    static float bladeFov(float original) {
        return BLADE_CLOCK.itemFov(original, GunTime.nowNanos(), GunTime.epoch());
    }

    public static boolean blockShot() {
        if (localBlade()) return true;
        LocalPlayer p = Minecraft.getInstance().player;
        return waitForRelease && p != null && ShootKey.SHOOT_KEY.isDown() && Gear.matches(p.getMainHandItem());
    }

    public static void key(Mk1.Action action) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) Mk1.send(action, p.getInventory().selected);
    }

    private static AnimationStateMachine<?> machine(ItemStack stack) {
        var display = TimelessAPI.getGunDisplay(stack).orElse(null);
        return display == null ? null : display.getAnimationStateMachine();
    }

    private static void play(int entity, BladeClock.Start start, int age) {
        if (start == null) return;
        long started = System.nanoTime() - start.offsetNs() - 50_000_000L * age;
        SWORDS.put(entity, new Playback(start.stage(), started));
        if (bladeMachine != null) bladeMachine.trigger(start.input());
    }

    static void receive(Mk1.Pose msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (msg.entity() != mc.player.getId()) {
            if (msg.stage() == BladeState.Stage.OFF) SWORDS.remove(msg.entity());
            else SWORDS.put(msg.entity(), new Playback(msg.stage(), System.nanoTime() - 50_000_000L * msg.age()));
            return;
        }
        ItemStack stack = mc.player.getMainHandItem();
        if (msg.stage() == BladeState.Stage.OFF || !mc.player.isAlive() || !Gear.sword(stack)
                || (slot >= 0 && slot != mc.player.getInventory().selected && msg.stage() != BladeState.Stage.DRAW)) {
            SWORDS.remove(msg.entity());
            clearInput();
            return;
        }
        var machine = machine(stack);
        if (machine != bladeMachine) {
            releaseBlade();
            bladeMachine = machine;
        }
        slot = mc.player.getInventory().selected;
        running = false;
        if (msg.stage() == BladeState.Stage.DRAW) {
            IClientPlayerGunOperator.fromLocalPlayer(mc.player).aim(false);
        }
        play(msg.entity(), BLADE_CLOCK.receive(msg.stage(), GunTime.nowNanos(), GunTime.epoch()), msg.age());
    }

    // One dispatch per rendered frame, before shadow and first-person passes.
    // Until the gate, keep the outgoing action, its trail and its sounds alive.
    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e) {
        if (e.phase != TickEvent.Phase.START || !BLADE_CLOCK.waiting()) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (mc.level == null || p == null || !p.isAlive() || slot != p.getInventory().selected
                || !active(p) || machine(p.getMainHandItem()) != bladeMachine) {
            if (p != null) SWORDS.remove(p.getId());
            clearInput();
            return;
        }
        play(p.getId(), BLADE_CLOCK.advance(GunTime.nowNanos(), GunTime.epoch()), 0);
    }

    // OFF may arrive after the player has already switched items. Release
    // the display which owns the blade, never the newly selected rifle.
    private static void releaseBlade() {
        BLADE_CLOCK.clear();
        if (bladeMachine == null) return;
        bladeMachine.trigger("lake_end");
        bladeMachine = null;
    }

    private static void clearInput() {
        releaseBlade();
        if (slot >= 0 && ShootKey.SHOOT_KEY.isDown()) waitForRelease = true;
        slot = -1;
        down = running = false;
    }

    // A quick click can start and finish between two 50 ms ticks.
    @SubscribeEvent public static void mouse(InputEvent.MouseButton.Post e) {
        if (!ShootKey.SHOOT_KEY.matchesMouse(e.getButton())) return;
        boolean pressed = e.getAction() == GLFW.GLFW_PRESS;
        if (!pressed) waitForRelease = false;
        if (pressed == down || Minecraft.getInstance().screen != null || !localBlade()) return;
        key(pressed ? Mk1.Action.PRESS : Mk1.Action.RELEASE);
        down = pressed;
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        if (!ShootKey.SHOOT_KEY.isDown()) waitForRelease = false;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        boolean inGame = mc.screen == null && !p.isSpectator() && p.isAlive();
        ItemStack stack = p.getMainHandItem();
        if (slot >= 0 && (slot != p.getInventory().selected || !Gear.sword(stack) || !p.isAlive())) {
            SWORDS.remove(p.getId());
            clearInput();
        }
        while (Keys.BLADE.consumeClick()) {
            if (inGame && Gear.sword(stack)) key(Mk1.Action.TOGGLE);
        }
        Optics.keys(p, inGame && !localBlade());
        if (!localBlade()) return;
        boolean pressed = inGame && ShootKey.SHOOT_KEY.isDown();
        if (pressed != down) key(pressed ? Mk1.Action.PRESS : Mk1.Action.RELEASE);
        else if (pressed && p.tickCount % 5 == 0) key(Mk1.Action.HOLD);
        down = pressed;
        Playback clip = playback(p);
        if (clip.stage() == BladeState.Stage.IDLE && running != p.isSprinting()) {
            running = p.isSprinting();
            if (bladeMachine != null) bladeMachine.trigger(running ? "lake_run" : "lake_idle");
        }
    }

    @SubscribeEvent public static void hideAmmo(RenderGuiOverlayEvent.Pre event) {
        if (localBlade() && event.getOverlay().id().toString().equals("tacz:tac_gun_hud_overlay")) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.screen != null || !mc.options.getCameraType().isFirstPerson()) return;
        var gui = event.getGuiGraphics();
        if (localBlade()) {
            var label = Component.translatable("hud.albion_mk1.blade");
            int right = gui.guiWidth() - 18;
            int bottom = gui.guiHeight() - 30;
            gui.fill(right - 62, bottom + 12, right, bottom + 13, 0xff77edff);
            gui.drawString(mc.font, label, right - mc.font.width(label), bottom, 0xffccfaff);
        }
    }

    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e) {
        if (!e.getLevel().isClientSide()) return;
        SWORDS.remove(e.getEntity().getId());
        if (e.getEntity() == Minecraft.getInstance().player) clearInput();
    }

    @SubscribeEvent public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        SWORDS.clear();
        Optics.reset();
        clearInput();
        waitForRelease = false;
    }
}
