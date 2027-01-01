package dev.ae2security.network;

import java.util.Optional;
import java.util.function.BiConsumer;

import dev.ae2security.MESecurity;
import dev.ae2security.client.ClientPlayer;
import dev.ae2security.menu.SecurityMenu;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class SecurityPayloads {
    public static final String PROTOCOL_VERSION = "7";
    /** Both sides need the same version: a missing or different one is refused when the client connects. */
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(MESecurity.id("main"),
            () -> PROTOCOL_VERSION, PROTOCOL_VERSION::equals, PROTOCOL_VERSION::equals);

    private SecurityPayloads() {}

    /** Call once during mod construction, on both sides and always in this order: the index is the wire id. */
    public static void register() {
        toServer(0, EditPolicy.class, EditPolicy.CODEC, (edit, player) -> {
            if (player.containerMenu instanceof SecurityMenu menu && menu.containerId == edit.menuId()) {
                menu.edit(player, edit);
            }
        });
        toClient(1, PolicyEditResult.class, PolicyEditResult.CODEC, (result, player) -> {
            if (player.containerMenu instanceof SecurityMenu menu && menu.containerId == result.menuId()) {
                menu.acceptEditResult(result);
            }
        });
        toServer(2, PlayerSearchRequest.class, PlayerSearchRequest.CODEC, (request, player) -> {
            if (player.containerMenu instanceof SecurityMenu menu && menu.containerId == request.menuId()) {
                menu.search(player, request);
            }
        });
        toClient(3, PlayerSearchResult.class, PlayerSearchResult.CODEC, (result, player) -> {
            if (player.containerMenu instanceof SecurityMenu menu && menu.containerId == result.menuId()) {
                menu.acceptSearchResult(result);
            }
        });
        toClient(4, DenialLog.class, DenialLog.CODEC, (log, player) -> {
            if (player.containerMenu instanceof SecurityMenu menu && menu.containerId == log.menuId()) {
                menu.acceptDenials(log);
            }
        });
        toClient(5, PolicySnapshot.class, PolicySnapshot.CODEC, (snapshot, player) -> {
            if (player.containerMenu instanceof SecurityMenu menu && menu.containerId == snapshot.menuId()) {
                menu.acceptSnapshot(snapshot);
            }
        });
    }

    public static void sendToPlayer(ServerPlayer player, Object message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    public static void sendToServer(Object message) { CHANNEL.sendToServer(message); }

    /** Registering the direction makes Forge drop the connection when a message arrives from the wrong side. */
    private static <T> void toServer(int id, Class<T> type, PacketCodec<T> codec, BiConsumer<T, ServerPlayer> handler) {
        CHANNEL.registerMessage(id, type, (message, buffer) -> codec.encode(buffer, message), codec::decode,
                (message, context) -> {
                    context.get().enqueueWork(() -> {
                        var player = context.get().getSender();
                        if (player != null) handler.accept(message, player);
                    });
                    context.get().setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    private static <T> void toClient(int id, Class<T> type, PacketCodec<T> codec, BiConsumer<T, Player> handler) {
        CHANNEL.registerMessage(id, type, (message, buffer) -> codec.encode(buffer, message), codec::decode,
                (message, context) -> {
                    context.get().enqueueWork(() -> {
                        // Only ever runs on a client, so a dedicated server never loads the class.
                        var player = ClientPlayer.get();
                        if (player != null) handler.accept(message, player);
                    });
                    context.get().setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
}
