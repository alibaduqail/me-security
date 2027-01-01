package dev.ae2security.mixin;

import appeng.blockentity.misc.ChargerBlockEntity;
import dev.ae2security.security.Permission;
import dev.ae2security.security.SecurityHardware;
import dev.ae2security.security.SecurityPlacement;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A Charger has no screen, so no menu check ever sees it. Both hooks sit right before the item moves. AE2 reports
 * the click as handled either way, so the game does not go on to use the held item on the block.
 */
@Mixin(value = ChargerBlockEntity.class, remap = false)
public abstract class ChargerBlockEntityMixin {
    @Inject(method = "activate", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Inventory;removeItem(II)Lnet/minecraft/world/item/ItemStack;",
            remap = true), cancellable = true)
    private void ae2security$insert(Player player, CallbackInfo callback) {
        ae2security$authorize(player, Permission.INSERT, callback);
    }

    /** The first of the two calls puts the held item in, the second empties the Charger. */
    @Inject(method = "activate", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lappeng/util/inv/AppEngInternalInventory;setItemDirect(ILnet/minecraft/world/item/ItemStack;)V"),
            cancellable = true)
    private void ae2security$take(Player player, CallbackInfo callback) {
        ae2security$authorize(player, Permission.EXTRACT, callback);
    }

    private void ae2security$authorize(Player player, Permission permission, CallbackInfo callback) {
        var charger = (ChargerBlockEntity) (Object) this;
        if (SecurityHardware.allowItemMove(charger, player, permission)) return;
        SecurityPlacement.resyncPosition(player, charger.getBlockPos());
        SecurityPlacement.resyncHand(player, InteractionHand.MAIN_HAND);
        callback.cancel();
    }
}
