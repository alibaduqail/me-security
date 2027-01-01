package dev.ae2security.mixin;

import appeng.menu.AEBaseMenu;
import appeng.menu.slot.RestrictedInputSlot;
import dev.ae2security.security.SecurityAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value = AEBaseMenu.class, remap = false)
public abstract class AEBaseMenuMixin {
    /** Overrides of Minecraft's own menu methods, which have other names outside a development environment. */
    @Inject(method = {"broadcastChanges", "sendAllDataToRemote", "clicked"}, at = @At("HEAD"), cancellable = true,
            remap = true, require = 3)
    private void ae2security$guard(CallbackInfo ci) {
        if (!SecurityAccess.menu((AEBaseMenu) (Object) this)) ci.cancel();
    }

    @Inject(method = {"receiveClientAction", "doAction", "swapSlotContents", "setFilter"}, at = @At("HEAD"),
            cancellable = true, require = 4)
    private void ae2security$guardActions(CallbackInfo ci) {
        if (!SecurityAccess.menu((AEBaseMenu) (Object) this)) ci.cancel();
    }
    /**
     * AE2 15 also calls this for its "move region" action, without Minecraft's own check that the player may take the
     * item. Without it, that action would empty slots a player may only look at, such as a terminal's view cells.
     */
    @Inject(method = "quickMoveStack", at = @At("HEAD"), cancellable = true, remap = true)
    private void ae2security$quickMove(Player player, int index, CallbackInfoReturnable<ItemStack> cir) {
        var menu = (AEBaseMenu) (Object) this;
        if (!SecurityAccess.menu(menu)
                || menu.getSlot(index) instanceof RestrictedInputSlot slot && !slot.mayPickup(player)) {
            cir.setReturnValue(ItemStack.EMPTY);
        }
    }

    @Inject(method = "stillValid", at = @At("HEAD"), cancellable = true, remap = true)
    private void ae2security$valid(CallbackInfoReturnable<Boolean> cir) {
        if (!SecurityAccess.menu((AEBaseMenu) (Object) this)) cir.setReturnValue(false);
    }
}
