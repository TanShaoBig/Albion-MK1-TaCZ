package cn.tanshao.albionmk1;

import com.tacz.guns.api.resource.ResourceManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

@Mod(Mk1.ID)
public final class Mk1 {
    public static final String ID = "albion_mk1";
    private static final String PROTOCOL = "2";
    private static final SimpleChannel NET = NetworkRegistry.newSimpleChannel(
            Gear.id("actions"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    public enum Action { TOGGLE, PRESS, HOLD, RELEASE, INSPECT, DEPLOY }
    record Key(Action action, int slot) {}
    record Pose(int entity, BladeState.Stage stage, int age) {}

    public Mk1() {
        // TaCZ exports registered folders before its first client or server pack scan.
        ResourceManager.registerExportResource(Mk1.class, "/assets/albion_mk1/custom/albion_mk1_builtin");
        NET.messageBuilder(Key.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                    buf.writeEnum(msg.action);
                    buf.writeByte(msg.slot);
                })
                .decoder(buf -> new Key(buf.readEnum(Action.class), buf.readUnsignedByte()))
                .consumerMainThread((msg, ctx) -> {
                    ServerPlayer player = ctx.get().getSender();
                    if (player != null && player.getInventory().selected == msg.slot)
                        Combat.key(player, msg.action);
                }).add();
        NET.messageBuilder(Pose.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg, buf) -> {
                    buf.writeVarInt(msg.entity);
                    buf.writeEnum(msg.stage);
                    buf.writeVarInt(msg.age);
                })
                .decoder(buf -> new Pose(buf.readVarInt(), buf.readEnum(BladeState.Stage.class), buf.readVarInt()))
                .consumerMainThread((msg, ctx) -> Mk1Client.receive(msg)).add();
    }

    public static void send(Action action, int slot) { NET.sendToServer(new Key(action, slot)); }

    static void broadcast(ServerPlayer player, BladeState.Stage stage) {
        NET.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), new Pose(player.getId(), stage, 0));
    }

    static void track(ServerPlayer receiver, ServerPlayer wielder, BladeState state) {
        NET.send(PacketDistributor.PLAYER.with(() -> receiver),
                new Pose(wielder.getId(), state.stage(), state.age()));
    }
}
