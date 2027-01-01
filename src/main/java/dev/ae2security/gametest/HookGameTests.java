package dev.ae2security.gametest;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;

import appeng.api.config.Settings;
import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEParts;
import appeng.core.sync.packets.ConfigButtonPacket;
import appeng.menu.me.common.MEStorageMenu;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import dev.ae2security.MESecurity;
import dev.ae2security.security.AE2wtlibSecurityPatched;
import dev.ae2security.security.Permission;
import dev.ae2security.security.SecuritySavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundCustomPayloadPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkHooks;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;

/** A hook is only applied, or refused for not matching, once its target class loads. */
@GameTestHolder(MESecurity.ID)
@PrefixGameTestTemplate(false)
public final class HookGameTests {
    private HookGameTests() {}

    /**
     * Runs once every test's structure is placed. The test server ticks as fast as it can, so on a busy machine a
     * fixture's chunks could still be loading when its test expects AE2 to have built the network.
     */
    @BeforeBatch(batch = "defaultBatch")
    public static void loadTestArea(ServerLevel level) {
        var chunks = level.getForcedChunks().toLongArray();
        for (long packed : chunks) {
            var chunk = new ChunkPos(packed);
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) level.getChunk(chunk.x + x, chunk.z + z);
            }
        }
        long deadline = System.nanoTime() + 60_000_000_000L;
        while (!Arrays.stream(chunks).allMatch(packed -> level.isPositionEntityTicking(
                new ChunkPos(packed).getWorldPosition()))) {
            if (System.nanoTime() > deadline) throw new IllegalStateException("The test area's chunks did not load");
            if (!level.getChunkSource().pollTask()) LockSupport.parkNanos(100_000);
        }
    }

    @GameTest(templateNamespace = MESecurity.ID, template = "gametest_empty", timeoutTicks = 20)
    public static void everyHookedClassLoads(GameTestHelper helper) {
        int hooks = 0;
        try (var stream = MESecurity.class.getResourceAsStream("/ae2security.mixins.json")) {
            var config = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            for (var name : config.getAsJsonArray("mixins")) {
                for (var target : targets("/dev/ae2security/mixin/" + name.getAsString() + ".class")) {
                    Class.forName(target, true, MESecurity.class.getClassLoader());
                    hooks++;
                }
            }
        } catch (IOException | ReflectiveOperationException | LinkageError e) {
            throw new AssertionError("A hooked class did not load: " + e, e);
        }
        helper.assertTrue(hooks >= 30, "only " + hooks + " hooked classes were found");
        helper.succeed();
    }

    /** Run with -PwithWireless=true; without AE2 Wireless Terminals there is nothing to patch. */
    @GameTest(templateNamespace = MESecurity.ID, template = "gametest_empty", timeoutTicks = 20)
    public static void wirelessTerminalsArePatchedWhenInstalled(GameTestHelper helper) throws ClassNotFoundException {
        if (ModList.get().isLoaded("ae2wtlib")) {
            for (var target : List.of("magnet_card.MagnetHandler", "CraftingTerminalHandler")) {
                helper.assertTrue(AE2wtlibSecurityPatched.class.isAssignableFrom(
                        Class.forName("de.mari_023.ae2wtlib.wct." + target)), target + " loaded without its patch");
            }
        }
        helper.succeed();
    }

    /** A packet that arrives over the network is dropped once the menu it is meant for is no longer allowed. */
    @GameTest(templateNamespace = MESecurity.ID, template = "gametest_empty", timeoutTicks = 100)
    public static void receivedPacketsRecheckTheOpenMenu(GameTestHelper helper) {
        var level = helper.getLevel();
        var position = helper.absolutePos(new BlockPos(2, 2, 2));
        var owner = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PacketOwner"));
        var viewer = Checks.mockServerPlayer(helper);
        PartHelper.setPart(level, position, null, owner, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
        var terminal = PartHelper.setPart(level, position, Direction.NORTH, owner, MESecurity.TERMINAL_ITEM.get());
        var storage = PartHelper.setPart(level, position, Direction.SOUTH, owner, AEParts.TERMINAL.asItem());
        viewer.setPos(Vec3.atCenterOf(position));
        helper.runAfterDelay(20, () -> {
            var data = SecuritySavedData.get(level.getServer());
            var id = terminal.terminalId();
            data.update(id, data.policy(id).trust(owner.getUUID(), viewer.getUUID(), Permission.VIEW.bit()));
            viewer.containerMenu = new MEStorageMenu(MEStorageMenu.TYPE, 31, viewer.getInventory(), storage);
            var before = storage.getConfigManager().getSetting(Settings.SORT_DIRECTION);
            var packet = (ServerboundCustomPayloadPacket) new ConfigButtonPacket(Settings.SORT_DIRECTION, false)
                    .toPacket(NetworkDirection.PLAY_TO_SERVER);
            helper.assertTrue(NetworkHooks.onCustomPayload(packet, viewer.connection.connection), "AE2 handles the packet");
            var changed = storage.getConfigManager().getSetting(Settings.SORT_DIRECTION);
            helper.assertTrue(changed != before, "a viewer's packet takes effect");

            // Changed behind the open menu's back, so only the check on arrival can stop the next packet.
            data.update(id, data.policy(id).remove(owner.getUUID(), viewer.getUUID()));
            packet = (ServerboundCustomPayloadPacket) new ConfigButtonPacket(Settings.SORT_DIRECTION, false)
                    .toPacket(NetworkDirection.PLAY_TO_SERVER);
            NetworkHooks.onCustomPayload(packet, viewer.connection.connection);
            helper.assertTrue(storage.getConfigManager().getSetting(Settings.SORT_DIRECTION) == changed,
                    "a packet for a menu the player lost access to is dropped");
            viewer.containerMenu = viewer.inventoryMenu;
            level.getServer().getPlayerList().remove(viewer);
            helper.succeed();
        });
    }

    /** The classes named in a mixin's own annotation. */
    @SuppressWarnings("unchecked")
    private static List<String> targets(String mixin) throws IOException {
        var node = new ClassNode();
        try (var stream = MESecurity.class.getResourceAsStream(mixin)) {
            if (stream == null) throw new IOException("Missing " + mixin);
            new ClassReader(stream).accept(node, ClassReader.SKIP_CODE);
        }
        var targets = new ArrayList<String>();
        for (AnnotationNode annotation : node.invisibleAnnotations) {
            if (!annotation.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;")) continue;
            var values = annotation.values;
            for (int i = 0; i < values.size(); i += 2) {
                if (values.get(i).equals("value")) {
                    for (var type : (List<Type>) values.get(i + 1)) targets.add(type.getClassName());
                }
            }
        }
        return targets;
    }
}
