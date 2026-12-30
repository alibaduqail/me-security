package dev.ae2security.mixin;

import appeng.block.misc.ChargerBlock;
import dev.ae2security.security.Permission;
import dev.ae2security.security.SecurityHardware;
import dev.ae2security.security.SecurityPlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A Charger has no screen, so no menu check ever sees it. Both hooks sit right before the item moves; a denied
 * click is consumed, or the game would go on to use the held item on the block instead.
 */
@Mixin(value = ChargerBlock.class, remap = false)
public abstract class ChargerBlockMixin {
    @Inject(method = "useItemOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;split(I)Lnet/minecraft/world/item/ItemStack;"), cancellable = true)
    private void ae2security$insert(ItemStack held, BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<ItemInteractionResult> callback) {
        if (SecurityHardware.allowItemMove(level.getBlockEntity(pos), player, Permission.INSERT)) return;
        SecurityPlacement.resyncPosition(player, pos);
        SecurityPlacement.resyncHand(player, hand);
        callback.setReturnValue(ItemInteractionResult.CONSUME);
    }

    @Inject(method = "useWithoutItem", at = @At(value = "INVOKE",
            target = "Lappeng/api/inventories/InternalInventory;setItemDirect(ILnet/minecraft/world/item/ItemStack;)V"),
            cancellable = true)
    private void ae2security$take(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit,
            CallbackInfoReturnable<InteractionResult> callback) {
        if (SecurityHardware.allowItemMove(level.getBlockEntity(pos), player, Permission.EXTRACT)) return;
        SecurityPlacement.resyncPosition(player, pos);
        callback.setReturnValue(InteractionResult.CONSUME);
    }
}
