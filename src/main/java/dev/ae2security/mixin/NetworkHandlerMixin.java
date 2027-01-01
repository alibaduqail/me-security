package dev.ae2security.mixin;

import appeng.core.sync.BasePacket;
import appeng.core.sync.network.NetworkHandler;
import appeng.menu.AEBaseMenu;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ae2security.security.SecurityAccess;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Runs inside AE2's enqueued server-thread callback, before any packet handler sees a stale menu. */
@Mixin(value = NetworkHandler.class, remap = false)
public abstract class NetworkHandlerMixin {
    @WrapOperation(method = "lambda$serverPacket$8", at = @At(value = "INVOKE",
            target = "Lappeng/core/sync/BasePacket;serverPacketData(Lnet/minecraft/server/level/ServerPlayer;)V"))
    private static void ae2security$dispatch(BasePacket packet, ServerPlayer player, Operation<Void> original) {
        if (!(player.containerMenu instanceof AEBaseMenu menu) || SecurityAccess.menu(menu)) original.call(packet, player);
    }
}
