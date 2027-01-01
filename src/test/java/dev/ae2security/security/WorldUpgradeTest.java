package dev.ae2security.security;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

import appeng.api.features.IPlayerRegistry;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Opening a Minecraft 1.21.1 world. The file these tests start from was written by ME Security 1.4.0 itself on
 * Minecraft 1.21.1, with made-up players.
 */
@ExtendWith(EphemeralTestServerProvider.class)
class WorldUpgradeTest {
    /** Items have no components, and so no usable keys, until a server has loaded its data. */
    @BeforeAll static void loadItemComponents() { EphemeralTestServerProvider.grabServer(); }

    private static final String OLD = "ae2security_policies.dat";
    private static final String NEW = "ae2security/policies.dat";
    private static final UUID OWNER = new UUID(0xA11CE, 1);
    private static final UUID BUILDER = new UUID(0xB0B, 2);
    private static final UUID VIEWER = new UUID(0xCAFE, 3);
    private static final UUID STRANGER = new UUID(0xBAD, 4);
    private static final UUID TERMINAL = new UUID(0x7E12, 10);
    private static final UUID SECOND = new UUID(0x7E12, 11);
    private static final UUID RETIRED = new UUID(0x7E12, 12);

    private static void oldWorld(Path folder) throws IOException {
        try (var fixture = WorldUpgradeTest.class.getResourceAsStream("/" + OLD)) {
            Files.write(folder.resolve(OLD), fixture.readAllBytes());
        }
    }

    private static SecuritySavedData open(Path folder) {
        return SecuritySavedData.start(SecuritySavedDataTest.storage(folder), folder, RegistryAccess.EMPTY);
    }

    private static void assertEverythingIsThere(SecuritySavedData data) {
        var policy = data.policy(TERMINAL);
        assertEquals(OWNER, policy.owner());
        assertEquals(Map.of(BUILDER, Permission.VIEW.bit() | Permission.INSERT.bit() | Permission.BUILD.bit()
                        | Permission.CRAFT.bit() | Permission.COLLECT.bit(), VIEWER, Permission.VIEW.bit()), policy.trusted());
        assertEquals(2, policy.revision());
        assertFalse(policy.allows(BUILDER, Permission.EXTRACT));
        assertFalse(policy.allows(STRANGER, Permission.VIEW));
        assertEquals(SecurityPolicy.create(BUILDER), data.policy(SECOND));
        assertTrue(data.retired(RETIRED));
        assertNull(data.policy(RETIRED));
        assertEquals(Map.of(OWNER, "Alice", BUILDER, "Bob", VIEWER, "Carol"), data.players());
        assertEquals(new TerminalLocation("minecraft:overworld", new BlockPos(-12, 64, 300), Direction.NORTH),
                data.location(TERMINAL));
        assertEquals(Set.of(new SecuritySavedData.ChunkKey("minecraft:overworld", -1, 18),
                new SecuritySavedData.ChunkKey("minecraft:the_nether", 2, -3)), data.footprint(TERMINAL));
        assertEquals(List.of(new SecuritySavedData.Denial(STRANGER, "Mallory", Permission.EXTRACT, 1,
                1_700_000_000_000L)), data.denials(TERMINAL));
        assertEquals(5, data.craftedAmount(TERMINAL, BUILDER, AEItemKey.of(Items.DIAMOND)));
    }

    /**
     * Minecraft changed how some item data is written, such as custom names, and AE2 does not convert what is inside
     * a network. An allowance only helps if it still names the item the way AE2 reads it from the same old world.
     */
    @Test void allowancesMatchTheItemsAE2FindsInAnUpgradedNetwork(@TempDir Path folder) throws Exception {
        oldWorld(folder);
        var rows = NbtIo.readCompressed(folder.resolve(OLD), NbtAccounter.unlimitedHeap()).getCompoundOrEmpty("data")
                .getListOrEmpty("craftedOutputs");
        assertEquals(2, rows.size());
        var data = open(folder);
        rows.compoundStream().forEach(row -> {
            var stored = GenericStack.CODEC.parse(NbtOps.INSTANCE, row.getCompoundOrEmpty("output")).getOrThrow();
            assertEquals(stored.amount(), data.craftedAmount(TERMINAL, BUILDER, stored.what()), stored.toString());
        });
    }

    @Test void everythingSavedOn1211IsKept(@TempDir Path folder) throws Exception {
        oldWorld(folder);
        assertEverythingIsThere(open(folder));
    }

    @Test void theImportIsOnDiskAtOnceAndOnlyHappensOnce(@TempDir Path folder) throws Exception {
        oldWorld(folder);
        byte[] original = Files.readAllBytes(folder.resolve(OLD));
        // Never saved by the game: the server could crash right after the import.
        open(folder);
        assertTrue(Files.exists(folder.resolve(NEW)));
        assertFalse(Files.exists(folder.resolve(OLD)), "the old file must not be imported again");
        assertArrayEquals(original, Files.readAllBytes(folder.resolve(OLD + ".migrated")), "but it is kept");

        try (var storage = SecuritySavedDataTest.storage(folder)) {
            var data = SecuritySavedData.start(storage, folder, RegistryAccess.EMPTY);
            assertEverythingIsThere(data);
            data.update(TERMINAL, data.policy(TERMINAL).remove(OWNER, BUILDER));
        }
        assertFalse(open(folder).policy(TERMINAL).allows(BUILDER, Permission.VIEW));
        Files.delete(folder.resolve(NEW));
        assertNull(open(folder).policy(TERMINAL), "deleting the file starts over; revoked trust does not come back");
    }

    @Test void newerDataWinsOverAnOldFileLeftBehind(@TempDir Path folder) throws Exception {
        try (var storage = SecuritySavedDataTest.storage(folder)) {
            SecuritySavedData.start(storage, folder, RegistryAccess.EMPTY).create(TERMINAL, STRANGER);
        }
        oldWorld(folder);
        assertEquals(STRANGER, open(folder).policy(TERMINAL).owner());
    }

    /** The server stopped between writing the new file and renaming the old one, or the rename failed. */
    @Test void anImportThatWasCutShortIsFinishedOnTheNextStart(@TempDir Path folder) throws Exception {
        oldWorld(folder);
        open(folder);
        Files.move(folder.resolve(OLD + ".migrated"), folder.resolve(OLD));
        assertTrustStaysRevoked(folder);
    }

    @Test void anEarlierCopyNeitherBlocksTheRenameNorIsLost(@TempDir Path folder) throws Exception {
        Files.writeString(folder.resolve(OLD + ".migrated"), "an earlier copy");
        oldWorld(folder);
        byte[] original = Files.readAllBytes(folder.resolve(OLD));
        assertEverythingIsThere(open(folder));
        assertEquals("an earlier copy", Files.readString(folder.resolve(OLD + ".migrated")));
        assertArrayEquals(original, Files.readAllBytes(folder.resolve(OLD + ".migrated.2")));
        assertTrustStaysRevoked(folder);
    }

    /** Revokes trust, then starts over the way the error message suggests. */
    private static void assertTrustStaysRevoked(Path folder) throws IOException {
        try (var storage = SecuritySavedDataTest.storage(folder)) {
            var data = SecuritySavedData.start(storage, folder, RegistryAccess.EMPTY);
            assertEverythingIsThere(data);
            data.update(TERMINAL, data.policy(TERMINAL).remove(OWNER, BUILDER));
        }
        assertFalse(Files.exists(folder.resolve(OLD)), "the old file must not wait to be imported again");
        Files.delete(folder.resolve(NEW));
        assertNull(open(folder).policy(TERMINAL), "deleting the file starts over; revoked trust does not come back");
    }

    @Test void anOldFileWithoutItsListsIsRefused(@TempDir Path folder) throws Exception {
        for (var list : List.of("policies", "retired")) {
            oldWorld(folder);
            var root = NbtIo.readCompressed(folder.resolve(OLD), NbtAccounter.unlimitedHeap());
            root.getCompoundOrEmpty("data").remove(list);
            NbtIo.writeCompressed(root, folder.resolve(OLD));
            assertRefused(folder);
        }
    }

    @Test void anOldFileThatCannotBeReadStopsTheServerAndStaysAsItWas(@TempDir Path folder) throws Exception {
        var file = folder.resolve(OLD);
        Files.writeString(file, "this is not NBT");
        assertRefused(folder);
        NbtIo.writeCompressed(new CompoundTag(), file);
        assertRefused(folder);

        oldWorld(folder);
        var root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
        root.getCompoundOrEmpty("data").getListOrEmpty("policies").getCompoundOrEmpty(0).remove("policy");
        NbtIo.writeCompressed(root, file);
        assertRefused(folder);
    }

    private static void assertRefused(Path folder) throws IOException {
        byte[] before = Files.readAllBytes(folder.resolve(OLD));
        var error = assertThrows(SecuritySavedData.CorruptDataError.class, () -> open(folder));
        assertTrue(error.getMessage().contains("data/" + OLD), "the message names the file that has to be restored");
        assertArrayEquals(before, Files.readAllBytes(folder.resolve(OLD)));
        assertFalse(Files.exists(folder.resolve(NEW)), "nothing may take the unreadable file's place");
    }

    @Test void buildersKeepTheirNumbers() {
        var builders = BuilderIds.read(new int[] {1, 0}, new long[] {0xB0B, 2, 0xA11CE, 1});
        assertEquals(List.of(OWNER, BUILDER), List.copyOf(builders.values()));
        assertTrue(BuilderIds.read(new int[0], new long[0]).isEmpty());
        // Restoring these would shift numbers onto other players.
        assertThrows(IllegalArgumentException.class, () -> BuilderIds.read(new int[] {0, 2}, new long[4]));
        assertThrows(IllegalArgumentException.class, () -> BuilderIds.read(new int[] {1}, new long[2]));
        assertThrows(IllegalArgumentException.class, () -> BuilderIds.read(new int[] {0, 0}, new long[4]));
        assertThrows(IllegalArgumentException.class, () -> BuilderIds.read(new int[] {0}, new long[1]));
        assertThrows(IllegalArgumentException.class, () -> BuilderIds.read(new int[] {0, 1}, new long[4]),
                "one player with two numbers");
    }

    @Test void buildersThatCannotBeReadStopTheServer(@TempDir Path folder) throws Exception {
        var file = folder.resolve("ae2_players.dat");
        try (var storage = SecuritySavedDataTest.storage(folder)) {
            var data = new CompoundTag();
            data.putIntArray("playerIds", new int[] {1, 0});
            data.putLongArray("profileIds", new long[] {0xB0B, 2, 0xA11CE, 1});
            var root = new CompoundTag();
            root.put("data", data);
            NbtIo.writeCompressed(root, file);
            assertEquals(Map.of(0, OWNER, 1, BUILDER), BuilderIds.load(storage, file));

            byte[] whole = Files.readAllBytes(file);
            Files.write(file, java.util.Arrays.copyOf(whole, whole.length / 2));
            assertBuildersRefused(storage, file);
            Files.writeString(file, "this is not NBT");
            assertBuildersRefused(storage, file);
            NbtIo.writeCompressed(new CompoundTag(), file);
            assertBuildersRefused(storage, file);
            data.remove("profileIds");
            NbtIo.writeCompressed(root, file);
            assertBuildersRefused(storage, file);
        }
    }

    private static void assertBuildersRefused(SavedDataStorage storage, Path file) {
        var error = assertThrows(SecuritySavedData.CorruptDataError.class, () -> BuilderIds.load(storage, file));
        assertTrue(error.getMessage().contains("data/ae2_players.dat"), "the message names the file that has to be restored");
    }

    @Test void buildersGetTheirOldNumbersFromAE2OrNothingChanges() {
        var saved = new TreeMap<>(Map.of(0, OWNER, 1, BUILDER, 2, VIEWER));
        var registry = new Registry();
        BuilderIds.assign(registry, saved);
        assertEquals(List.of(OWNER, BUILDER, VIEWER), registry.players);

        var used = new Registry();
        used.getPlayerId(OWNER);
        used.getPlayerId(STRANGER);
        assertThrows(SecuritySavedData.CorruptDataError.class, () -> BuilderIds.assign(used, saved));
        assertEquals(List.of(OWNER, STRANGER), used.players, "no number is given out when they cannot all be right");
    }

    /** Gives out numbers the way AE2 does. */
    private static final class Registry implements IPlayerRegistry {
        private final List<UUID> players = new ArrayList<>();

        @Override public int getPlayerId(UUID player) {
            if (!players.contains(player)) players.add(player);
            return players.indexOf(player);
        }

        @Override public UUID getProfileId(int number) { return number < players.size() ? players.get(number) : null; }
    }
}
