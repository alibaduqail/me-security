package dev.ae2security.security;

import java.util.function.IntPredicate;

import appeng.blockentity.AEBaseInvBlockEntity;
import appeng.blockentity.qnb.QuantumBridgeBlockEntity;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.blockentity.storage.MEChestBlockEntity;
import appeng.blockentity.storage.IOPortBlockEntity;
import appeng.blockentity.spatial.SpatialIOPortBlockEntity;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/**
 * Guards the original exposed slot mapping, even when another mod caches a public handler. AE2's own handler can
 * also set a slot directly (IndexModifier); this one does not offer that.
 */
public final class ProtectedCellHandler implements ResourceHandler<ItemResource> {
    private final AEBaseInvBlockEntity host;
    private final ResourceHandler<ItemResource> delegate;
    private final IntPredicate cellSlot;
    /** Server tick of the cached answer, or -1 when there is none. */
    private long cachedTick = -1;
    private boolean cachedAllowed;

    public ProtectedCellHandler(AEBaseInvBlockEntity host, ResourceHandler<ItemResource> delegate, IntPredicate cellSlot) {
        this.host = host;
        this.delegate = delegate;
        this.cellSlot = cellSlot;
    }

    public AEBaseInvBlockEntity host() { return host; }
    public ResourceHandler<ItemResource> delegate() { return delegate; }
    public IntPredicate cellSlot() { return cellSlot; }

    public static ResourceHandler<ItemResource> wrap(AEBaseInvBlockEntity host, Direction side,
            ResourceHandler<ItemResource> handler) {
        // Add-on hosts are wrapped only when they extend one of these AE2 classes and inherit its slot layout.
        if (handler == null || !SecurityHardware.gridHost(host)) return handler;
        if (host instanceof MEChestBlockEntity chest) {
            // Unsided access combines input slot 0 and cell slot 1. The front exposes only the cell.
            return new ProtectedCellHandler(host, handler, side == null ? slot -> slot == 1
                    : side == chest.getFront() ? slot -> true : slot -> false);
        }
        // A Quantum Link Chamber's singularity is what holds the two halves of the network together.
        if (host instanceof DriveBlockEntity || host instanceof IOPortBlockEntity || host instanceof SpatialIOPortBlockEntity
                || host instanceof QuantumBridgeBlockEntity) {
            return new ProtectedCellHandler(host, handler, slot -> true);
        }
        return handler;
    }

    private boolean allowed(int slot) {
        if (!cellSlot.test(slot)) return true;
        // Stale references are rejected on every call: a removed or replaced block entity never passes.
        var level = host.getLevel();
        if (level == null || level.isClientSide() || host.isRemoved()
                || level.getBlockEntity(host.getBlockPos()) != host) {
            cachedTick = -1;
            return false;
        }
        // Rebuilding the network membership is costly and hoppers query many slots per transfer, so the
        // answer is computed once per game tick. A security change may therefore take effect one tick late.
        long now = level.getGameTime();
        if (now != cachedTick) {
            cachedAllowed = SecurityHardware.cellAutomationAllowed(host);
            cachedTick = now;
        }
        return cachedAllowed;
    }

    // The inherited insert and extract without a slot go through these one slot at a time, so they are guarded as
    // well. Handing them to the delegate would reach every slot at once.
    @Override public int insert(int slot, ItemResource resource, int amount, TransactionContext transaction) {
        return allowed(slot) ? delegate.insert(slot, resource, amount, transaction) : 0;
    }
    @Override public int extract(int slot, ItemResource resource, int amount, TransactionContext transaction) {
        return allowed(slot) ? delegate.extract(slot, resource, amount, transaction) : 0;
    }
    @Override public int size() { return delegate.size(); }
    @Override public ItemResource getResource(int slot) { return allowed(slot) ? delegate.getResource(slot) : ItemResource.EMPTY; }
    @Override public long getAmountAsLong(int slot) { return allowed(slot) ? delegate.getAmountAsLong(slot) : 0; }
    @Override public long getCapacityAsLong(int slot, ItemResource resource) {
        return allowed(slot) ? delegate.getCapacityAsLong(slot, resource) : 0;
    }
    @Override public boolean isValid(int slot, ItemResource resource) { return allowed(slot) && delegate.isValid(slot, resource); }
}
