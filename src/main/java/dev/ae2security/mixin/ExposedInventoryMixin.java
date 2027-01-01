package dev.ae2security.mixin;

import appeng.blockentity.AEBaseInvBlockEntity;
import dev.ae2security.security.ProtectedCellHandler;
import net.minecraft.core.Direction;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = AEBaseInvBlockEntity.class, remap = false)
public abstract class ExposedInventoryMixin {
    @Inject(method = "getCapability", at = @At("RETURN"), cancellable = true)
    private <T> void ae2security$cells(Capability<T> capability, Direction side,
            CallbackInfoReturnable<LazyOptional<T>> callback) {
        if (capability != ForgeCapabilities.ITEM_HANDLER) return;
        LazyOptional<T> exposed = callback.getReturnValue();
        if (!exposed.isPresent()) return;
        callback.setReturnValue(ProtectedCellHandler.wrap((AEBaseInvBlockEntity) (Object) this, side,
                exposed.cast()).cast());
    }
}
