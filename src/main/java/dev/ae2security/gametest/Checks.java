package dev.ae2security.gametest;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

import appeng.api.parts.IPart;
import appeng.core.sync.BasePacket;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;

/** Assertions that this Minecraft version's {@code GameTestHelper} does not have yet. */
final class Checks {
    private Checks() {}

    /**
     * Not an anonymous class: GitHub compiles against Mojang's own jar, which names all three constructor
     * parameters "o", and an anonymous class copies those names.
     */
    private static final class MockPlayer extends ServerPlayer {
        MockPlayer(MinecraftServer server, ServerLevel level, GameProfile profile) {
            super(server, level, profile);
        }

        @Override public boolean isSpectator() { return false; }
        @Override public boolean isCreative() { return true; }
    }

    static <T> void assertValueEqual(T expected, T actual, String name) {
        if (!Objects.equals(actual, expected)) {
            throw new GameTestAssertException("Expected " + name + " to be " + expected + ", but was " + actual);
        }
    }

    /** A creative player who is logged in to the server. Forge needs the connection to have a channel. */
    static ServerPlayer mockServerPlayer(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = new MockPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "test-mock-player"));
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player);
        return player;
    }

    /** Reads a packet back from its network form and runs its handler, without the dispatch in between. */
    static void receive(ServerPlayer player, BasePacket packet, Function<FriendlyByteBuf, BasePacket> reader) {
        var sent = (ServerboundCustomPayloadPacket) packet.toPacket(NetworkDirection.PLAY_TO_SERVER);
        var data = sent.getData();
        data.readInt(); // the packet id
        reader.apply(data).serverPacketData(player);
    }

    /** Right-clicks a part with this stack in the main hand, as AE2 dispatches the click. */
    static void use(IPart part, Player player, ItemStack held) {
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        part.onActivate(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
    }

    /** Sneak-right-clicks a part with an empty hand and puts back whatever the player was holding. */
    static void sneakUseEmptyHanded(IPart part, Player player) {
        var held = player.getMainHandItem();
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        part.onShiftActivate(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
    }
}
