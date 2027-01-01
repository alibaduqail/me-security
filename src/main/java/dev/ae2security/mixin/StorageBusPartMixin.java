package dev.ae2security.mixin;

import appeng.api.storage.MEStorage;
import appeng.api.storage.SupplierStorage;
import appeng.hooks.ticking.TickHandler;
import appeng.parts.PartAdjacentApi;
import appeng.parts.storagebus.StorageBusPart;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ae2security.security.AccessDecision;
import dev.ae2security.security.MountedStorage;
import dev.ae2security.security.SecurityAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A storage bus mounts whatever ME storage the faced block offers. An Interface offers its whole network
 * and an ME Chest its cell, so a bus from another network must not mount them without Build there.
 * Returning null lets AE2 fall back to the block's ordinary item/fluid handlers.
 * What is mounted keeps being checked, see {@link MountedStorage}.
 */
@Mixin(value = StorageBusPart.class, remap = false)
public abstract class StorageBusPartMixin {
    @Shadow private void scheduleUpdate() {}

    /** The last storage found and what was mounted for it. AE2 compares them to see whether anything changed. */
    @Unique private Object ae2security$found;
    @Unique private SupplierStorage ae2security$mounted;

    @WrapOperation(method = "updateTarget", at = @At(value = "INVOKE",
            target = "Lappeng/parts/PartAdjacentApi;find()Ljava/lang/Object;"))
    private Object ae2security$foreignStorage(PartAdjacentApi<?> accessor, Operation<Object> original) {
        Object storage = original.call(accessor);
        if (storage == null) return null;
        var bus = (StorageBusPart) (Object) this;
        var decision = SecurityAccess.adjacentStorage(bus);
        if (decision == AccessDecision.ALLOW) {
            if (!SecurityAccess.facesGridHost(bus)) return storage;
            if (ae2security$found != storage) {
                ae2security$found = storage;
                ae2security$mounted = new SupplierStorage(new MountedStorage(bus, (MEStorage) storage));
            }
            return ae2security$mounted;
        }
        if (decision == AccessDecision.UNRESOLVED) {
            // The faced hardware has not joined a grid yet. AE2 ignores alerts from inside this node's own
            // tick, so look again from the level queue instead of leaving the bus permanently unmounted.
            TickHandler.instance().addCallable(bus.getLevel(), () -> this.scheduleUpdate());
        }
        return null;
    }
}
