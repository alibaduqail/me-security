package dev.ae2security.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ae2security.security.SecurityHardware;
import net.minecraft.network.protocol.game.ServerboundPickItemFromBlockPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * In creative mode the server itself copies a block's saved data into the picked item: for a drive, its cells and
 * everything in them. Without Build on protected hardware the player gets the plain block instead.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class PickBlockMixin {
    @Shadow public ServerPlayer player;

    @ModifyExpressionValue(method = "handlePickItemFromBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ServerboundPickItemFromBlockPacket;includeData()Z"))
    private boolean ae2security$copyContents(boolean includeData,
            @Local(argsOnly = true) ServerboundPickItemFromBlockPacket packet) {
        // The game has already checked that the block is loaded and in reach.
        return includeData && SecurityHardware.allowBuild(player.level().getBlockEntity(packet.pos()), player);
    }
}
