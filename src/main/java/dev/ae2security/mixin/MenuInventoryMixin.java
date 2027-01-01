package dev.ae2security.mixin;

import appeng.api.storage.ITerminalHost;
import appeng.api.storage.MEStorage;
import appeng.menu.AEBaseMenu;
import appeng.menu.me.common.MEStorageMenu;
import dev.ae2security.security.PlayerMenuStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = MEStorageMenu.class, remap = false)
public abstract class MenuInventoryMixin {
    @Shadow @Final protected MEStorage storage;

    @Redirect(method = "<init>(Lnet/minecraft/world/inventory/MenuType;ILnet/minecraft/world/entity/player/Inventory;Lappeng/api/storage/ITerminalHost;Z)V",
            at = @At(value = "INVOKE",
            target = "Lappeng/api/storage/ITerminalHost;getInventory()Lappeng/api/storage/MEStorage;"))
    private MEStorage ae2security$playerInventory(ITerminalHost host) {
        var inventory = host.getInventory();
        var menu = (AEBaseMenu) (Object) this;
        return inventory == null || menu.isClientSide() ? inventory : new PlayerMenuStorage(inventory, host, menu.getPlayer());
    }

    /**
     * AE2 closes the screen once its host offers another inventory than the one the menu was opened with. Compare
     * the host's with what the player's view wraps, or every screen would close on its first tick.
     */
    @Redirect(method = "broadcastChanges", at = @At(value = "INVOKE",
            target = "Lappeng/api/storage/ITerminalHost;getInventory()Lappeng/api/storage/MEStorage;", remap = false),
            remap = true)
    private MEStorage ae2security$sameInventory(ITerminalHost host) {
        var current = host.getInventory();
        return storage instanceof PlayerMenuStorage view && view.delegate() == current ? view : current;
    }
}
