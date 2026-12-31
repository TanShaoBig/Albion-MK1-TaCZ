package cn.tanshao.albionmk1;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.api.event.common.GunMeleeEvent;
import com.tacz.guns.api.event.common.GunReloadEvent;
import com.tacz.guns.api.event.common.GunShootEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

@Mod.EventBusSubscriber(modid = Mk1.ID)
public final class Combat {
    private record Session(ItemStack stack, int slot, BladeState state) {
        boolean valid(ServerPlayer p) {
            return !p.isSpectator() && p.isAlive() && p.getInventory().selected == slot
                    && p.getMainHandItem() == stack && Gear.sword(stack);
        }
    }

    private static final Map<ServerPlayer, Session> ACTIVE = new HashMap<>();

    private static boolean busy(ServerPlayer player) {
        var op = IGunOperator.fromLivingEntity(player);
        return op.getSynReloadState().getStateType().isReloading() || op.getSynIsBolting()
                || op.getSynDrawCoolDown() > 0 || op.getSynShootCoolDown() > 0
                || op.getSynMeleeCoolDown() > 0 || op.getSynIsAiming() || op.getSynAimingProgress() > 0;
    }

    static void key(ServerPlayer player, Mk1.Action action) {
        Session current = ACTIVE.get(player);
        if (current != null) {
            if (current.valid(player)) current.state.input(action);
            else cancel(player);
            return;
        }
        if (!player.isAlive() || player.isSpectator()) return;
        ItemStack stack = player.getMainHandItem();
        if (action == Mk1.Action.TOGGLE) {
            if (!Gear.sword(stack) || busy(player)) return;
            BladeState state = new BladeState(Rules.INSTANCE, stage -> Mk1.broadcast(player, stage),
                    attack -> strike(player, attack));
            ACTIVE.put(player, new Session(stack, player.getInventory().selected, state));
        } else if (action == Mk1.Action.DEPLOY) {
            Gear.deploy(stack);
        }
    }

    private static void strike(ServerPlayer p, Rules.Attack cut) {
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        double limit = Math.cos(Math.toRadians(cut.range_angle() / 2));
        var level = p.serverLevel();
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
                p.getBoundingBox().inflate(cut.reach()))) {
            if (target == p || !target.isAlive() || target.isSpectator() || !target.isAttackable()
                    || p.isAlliedTo(target) || p.isPassengerOfSameVehicle(target)) continue;
            if (target instanceof Player other && (other.isCreative() || !p.canHarmPlayer(other))) continue;
            if (target instanceof TamableAnimal pet && pet.isOwnedBy(p)) continue;
            var box = target.getBoundingBox();
            Vec3 nearest = new Vec3(Mth.clamp(eye.x, box.minX, box.maxX),
                    Mth.clamp(eye.y, box.minY, box.maxY), Mth.clamp(eye.z, box.minZ, box.maxZ));
            if (nearest.distanceToSqr(eye) > cut.reach() * cut.reach()) continue;
            Vec3 center = box.getCenter();
            Vec3 direction = center.subtract(eye);
            if (!box.contains(eye) && direction.normalize().dot(look) < limit
                    && box.clip(eye, eye.add(look.scale(cut.reach()))).isEmpty()) continue;
            if (level.clip(new ClipContext(eye, center, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) continue;
            if (target.hurt(p.damageSources().playerAttack(p), cut.damage())) {
                target.knockback(cut.knockback(), p.getX() - target.getX(), p.getZ() - target.getZ());
            }
        }
    }

    private static void cancel(ServerPlayer p) {
        if (ACTIVE.remove(p) != null) Mk1.broadcast(p, BladeState.Stage.OFF);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Gear.checkView(p.getMainHandItem());
        Session session = ACTIVE.get(p);
        if (session == null) return;
        if (!session.valid(p)) {
            cancel(p);
            return;
        }
        session.state.tick();
        if (session.state.stage() == BladeState.Stage.OFF) ACTIVE.remove(p);
    }

    @SubscribeEvent
    public static void track(PlayerEvent.StartTracking e) {
        if (e.getEntity() instanceof ServerPlayer observer && e.getTarget() instanceof ServerPlayer wielder) {
            Session session = ACTIVE.get(wielder);
            if (session != null) Mk1.track(observer, wielder, session.state);
        }
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) { ACTIVE.remove(e.getEntity()); }
    @SubscribeEvent public static void stop(ServerStoppedEvent e) { ACTIVE.clear(); }
    @SubscribeEvent public static void death(LivingDeathEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) cancel(p);
    }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) cancel(p);
    }

    private static boolean locked(LivingEntity entity) {
        if (entity instanceof ServerPlayer p) {
            Session session = ACTIVE.get(p);
            return session != null && session.valid(p);
        }
        return entity.level().isClientSide && Mk1Client.active(entity);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void shoot(GunShootEvent e) { if (locked(e.getShooter())) e.setCanceled(true); }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void fire(GunFireEvent e) { if (locked(e.getShooter())) e.setCanceled(true); }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void reload(GunReloadEvent e) { if (locked(e.getEntity())) e.setCanceled(true); }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void melee(GunMeleeEvent e) { if (locked(e.getShooter())) e.setCanceled(true); }
}
