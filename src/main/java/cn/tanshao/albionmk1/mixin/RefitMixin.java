package cn.tanshao.albionmk1.mixin;

import cn.tanshao.albionmk1.Gear;
import com.tacz.guns.advancement.GunRefitTrigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** TaCZ passes both stacks here after a successful install, virtual install
 * or unload. Do not replace the gun item's attachment or validation methods. */
@Mixin(value = GunRefitTrigger.class, remap = false)
abstract class RefitMixin {
    @Inject(method = "trigger(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/item/ItemStack;" +
            "Lnet/minecraft/world/item/ItemStack;)V", at = @At("HEAD"))
    private void mk1$refit(ServerPlayer player, ItemStack before, ItemStack after, CallbackInfo ci) {
        Gear.refit(before, after);
    }
}
