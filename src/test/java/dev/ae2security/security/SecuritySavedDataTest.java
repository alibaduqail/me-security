package dev.ae2security.security;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import appeng.api.stacks.AEItemKey;
import dev.ae2security.support.BootstrapMinecraft;
import appeng.api.stacks.GenericStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Items;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

@BootstrapMinecraft
class SecuritySavedDataTest {
    private static final String NAME = "ae2security_policies";

    @Test void worldDataPreservesPoliciesDirectoryAndRetirements() {
        var data = new SecuritySavedData();
        var terminal = UUID.randomUUID();
        var retired = UUID.randomUUID();
        var owner = UUID.randomUUID();
        var builder = UUID.randomUUID();
        data.create(terminal, owner);
        data.create(retired, owner);
        data.retire(retired);
        data.rememberPlayer(owner, "Owner");
        data.rememberPlayer(builder, "Guest");
        data.update(terminal, data.policy(terminal).trust(owner, builder, Permission.BUILD.bit()));
        data.reconcileChunks(terminal, Set.of(new SecuritySavedData.ChunkKey("minecraft:overworld", 3, -2)), chunk -> false);

        var serialized = data.save(new CompoundTag());
        var restored = SecuritySavedData.load(serialized);
        assertEquals(data.policy(terminal), restored.policy(terminal));
        assertTrue(restored.policy(terminal).allows(builder, Permission.BUILD));
        assertFalse(restored.policy(terminal).allows(builder, Permission.EXTRACT));
        assertEquals(data.players(), restored.players());
        assertEquals(data.footprint(terminal), restored.footprint(terminal));
        assertTrue(restored.retired(retired));
        assertNull(restored.policy(retired));
        assertEquals(serialized, restored.save(new CompoundTag()));
        assertThrows(IllegalStateException.class, () -> restored.create(retired, owner));
    }

    private static final int CRAFT_ONLY = Permission.VIEW.bit() | Permission.CRAFT.bit();

    /** A world with a Craft-only guest, an Extract-only guest and a Collect-only guest on one terminal. */
    private static SecuritySavedData collectWorld(UUID terminal, UUID owner, UUID crafter, UUID extractor, UUID collector) {
        var data = new SecuritySavedData();
        data.create(terminal, owner);
        data.update(terminal, data.policy(terminal).trust(owner, crafter, CRAFT_ONLY)
                .trust(owner, extractor, Permission.EXTRACT.bit())
                .trust(owner, collector, Permission.COLLECT.bit()));
        return data;
    }

    @Test void newDataIsWrittenAsFormatFour() {
        assertEquals(4, new SecuritySavedData().save(new CompoundTag()).getInt("format"));
    }

    @Test void developmentFormatsGrantCollectToEveryEntryWithCraft() {
        var terminal = UUID.randomUUID();
        var owner = UUID.randomUUID();
        var crafter = UUID.randomUUID();
        var extractor = UUID.randomUUID();
        var collector = UUID.randomUUID();
        var saved = collectWorld(terminal, owner, crafter, extractor, collector)
                .save(new CompoundTag());
        // Development formats 2 and 3 let Craft collect, so they take the Craft-implies-Collect migration.
        for (var version : new int[] {3, 2}) {
            var legacy = saved.copy();
            if (version < 0) legacy.remove("format");
            else legacy.putInt("format", version);
            var policy = SecuritySavedData.load(legacy).policy(terminal);
            assertEquals(CRAFT_ONLY | Permission.COLLECT.bit(), policy.permissions(crafter), "format " + version);
            assertTrue(policy.allows(crafter, Permission.COLLECT));
            assertEquals(Permission.VIEW.bit() | Permission.EXTRACT.bit(), policy.permissions(extractor));
            assertFalse(policy.allows(extractor, Permission.COLLECT));
            assertEquals(Permission.VIEW.bit() | Permission.COLLECT.bit(), policy.permissions(collector));
        }
    }

    @Test void publishedFormatOneGrantsNoCollect() {
        var terminal = UUID.randomUUID();
        var owner = UUID.randomUUID();
        var crafter = UUID.randomUUID();
        var extractor = UUID.randomUUID();
        var collector = UUID.randomUUID();
        var saved = collectWorld(terminal, owner, crafter, extractor, collector)
                .save(new CompoundTag());
        // Published 1.0.0 and 1.1.0 wrote format 1 and had no collection; a missing format counts as format 1.
        for (var version : new int[] {1, -1}) {
            var legacy = saved.copy();
            if (version < 0) legacy.remove("format");
            else legacy.putInt("format", version);
            var policy = SecuritySavedData.load(legacy).policy(terminal);
            assertEquals(CRAFT_ONLY, policy.permissions(crafter), "format " + version);
            assertFalse(policy.allows(crafter, Permission.COLLECT), "format " + version);
        }
    }

    @Test void formatFourDataIsNotMigratedAgain() {
        var terminal = UUID.randomUUID();
        var owner = UUID.randomUUID();
        var crafter = UUID.randomUUID();
        var saved = collectWorld(terminal, owner, crafter, UUID.randomUUID(), UUID.randomUUID())
                .save(new CompoundTag());
        assertEquals(4, saved.getInt("format"));
        var policy = SecuritySavedData.load(saved).policy(terminal);
        assertEquals(CRAFT_ONLY, policy.permissions(crafter), "an owner's Craft-without-Collect choice survives");
        assertFalse(policy.allows(crafter, Permission.COLLECT));

        // Migrating once, then the owner removing Collect, must survive further save and load cycles.
        var legacy = saved.copy();
        legacy.putInt("format", 3);
        var migrated = SecuritySavedData.load(legacy);
        migrated.update(terminal, migrated.policy(terminal).trust(owner, crafter, CRAFT_ONLY));
        var resaved = migrated.save(new CompoundTag());
        assertEquals(4, resaved.getInt("format"));
        var reloaded = SecuritySavedData.load(resaved);
        assertFalse(reloaded.policy(terminal).allows(crafter, Permission.COLLECT));
        assertEquals(resaved, reloaded.save(new CompoundTag()));
    }

    /** One live terminal, one tombstone and one directory entry, as written to disk. */
    private static CompoundTag savedWorld() {
        var data = new SecuritySavedData();
        var owner = UUID.randomUUID();
        var removed = UUID.randomUUID();
        data.create(UUID.randomUUID(), owner);
        data.create(removed, owner);
        data.retire(removed);
        data.rememberPlayer(owner, "Owner");
        return data.save(new CompoundTag());
    }

    private static void assertCorrupt(CompoundTag tag) {
        var error = assertThrows(SecuritySavedData.CorruptDataError.class,
                () -> SecuritySavedData.load(tag));
        assertTrue(error.getMessage().contains("data/" + NAME + ".dat"), "the message must name the file");
        assertTrue(error.getMessage().contains("backup"), "the message must say how to recover");
    }

    @Test void malformedPolicyOrTombstoneDataIsAnErrorNotAnEmptyInstance() {
        var noTerminal = savedWorld();
        noTerminal.getList("policies", Tag.TAG_COMPOUND).getCompound(0).remove("terminal");
        assertCorrupt(noTerminal);

        var noOwner = savedWorld();
        noOwner.getList("policies", Tag.TAG_COMPOUND).getCompound(0).getCompound("policy").remove("owner");
        assertCorrupt(noOwner);

        var noPolicy = savedWorld();
        noPolicy.getList("policies", Tag.TAG_COMPOUND).getCompound(0).remove("policy");
        assertCorrupt(noPolicy);

        var shortTombstone = savedWorld();
        shortTombstone.getList("retired", Tag.TAG_INT_ARRAY).set(0, new IntArrayTag(new int[] {1, 2}));
        assertCorrupt(shortTombstone);

        var wrongKind = savedWorld();
        wrongKind.putString("policies", "not a list");
        assertCorrupt(wrongKind);

        for (var list : List.of("policies", "retired")) {
            var missing = savedWorld();
            missing.remove(list);
            assertCorrupt(missing);
        }
        var noTrusted = savedWorld();
        noTrusted.getList("policies", Tag.TAG_COMPOUND).getCompound(0).getCompound("policy").remove("trusted");
        assertCorrupt(noTrusted);
        var empty = new SecuritySavedData().save(new CompoundTag());
        assertTrue(SecuritySavedData.load(empty).players().isEmpty(), "empty lists are fine");

        // Exception is what Minecraft swallows; the failure has to be something else.
        assertFalse(Exception.class.isAssignableFrom(SecuritySavedData.CorruptDataError.class));
    }

    @Test void unreadableFileNeverBecomesAFreshSaveableInstance(@TempDir Path folder) throws Exception {
        var file = folder.resolve(NAME + ".dat");
        var malformed = savedWorld();
        malformed.getList("policies", Tag.TAG_COMPOUND).getCompound(0).remove("terminal");
        var root = new CompoundTag();
        root.put("data", malformed);
        NbtIo.writeCompressed(root, file.toFile());
        byte[] original = Files.readAllBytes(file);
        assertThrows(SecuritySavedData.CorruptDataError.class, () -> storage(folder)
                .computeIfAbsent(SecuritySavedData::load, SecuritySavedData.empty(() -> file), NAME));
        assertArrayEquals(original, Files.readAllBytes(file), "a failed load must leave the file as it was");

        Files.writeString(file, "this is not NBT");
        assertThrows(SecuritySavedData.CorruptDataError.class, () -> storage(folder)
                .computeIfAbsent(SecuritySavedData::load, SecuritySavedData.empty(() -> file), NAME));

        root.put("data", savedWorld());
        NbtIo.writeCompressed(root, file.toFile());
        var loaded = storage(folder).computeIfAbsent(SecuritySavedData::load, SecuritySavedData.empty(() -> file), NAME);
        assertEquals(1, loaded.players().size(), "a readable file still loads through the same path");

        Files.delete(file);
        var fresh = storage(folder).computeIfAbsent(SecuritySavedData::load, SecuritySavedData.empty(() -> file), NAME);
        assertTrue(fresh.players().isEmpty(), "a world without the file starts empty");
    }

    @Test void aSaveThatFailsHalfwayLeavesTheLastGoodFile(@TempDir Path folder) throws Exception {
        var file = folder.resolve(NAME + ".dat");
        var storage = storage(folder);
        var data = storage.computeIfAbsent(SecuritySavedData::load, SecuritySavedData.empty(() -> file), NAME);
        var first = UUID.randomUUID();
        data.create(first, UUID.randomUUID());
        storage.save();
        byte[] good = Files.readAllBytes(file);

        // A folder where the new file has to go makes the write fail, as a full disk would.
        var blocked = Files.createDirectory(folder.resolve(NAME + ".dat.new"));
        var second = UUID.randomUUID();
        data.create(second, UUID.randomUUID());
        storage.save();
        assertArrayEquals(good, Files.readAllBytes(file), "the last good file is untouched");
        assertTrue(data.isDirty(), "the unsaved change is not forgotten");

        Files.delete(blocked);
        storage.save();
        assertFalse(data.isDirty());
        assertFalse(Files.exists(blocked), "no temporary file is left behind");
        var reloaded = storage(folder).computeIfAbsent(SecuritySavedData::load, SecuritySavedData.empty(() -> file), NAME);
        assertEquals(data.policy(first), reloaded.policy(first));
        assertEquals(data.policy(second), reloaded.policy(second), "the next save catches up");
    }

    private static DimensionDataStorage storage(Path folder) {
        // Minecraft runs its data fixer over every saved-data file before handing it over.
        return new DimensionDataStorage(folder.toFile(), DataFixers.getDataFixer());
    }

    @Test void badDirectoryAndAllowanceRowsAreSkipped() {
        var tag = savedWorld();
        var known = tag.getList("players", Tag.TAG_COMPOUND);
        var good = known.getCompound(0).copy();
        var noId = new CompoundTag();
        noId.putString("name", "Nobody");
        known.add(noId);
        var noName = new CompoundTag();
        noName.putUUID("id", UUID.randomUUID());
        known.add(noName);
        var outputs = tag.getList("craftedOutputs", Tag.TAG_COMPOUND);
        outputs.add(new CompoundTag());

        var restored = SecuritySavedData.load(tag);
        assertEquals(1, restored.players().size());
        assertEquals("Owner", restored.name(good.getUUID("id")));
        assertEquals(1, restored.save(new CompoundTag())
                .getList("policies", Tag.TAG_COMPOUND).size(), "policies still load beside a bad directory row");
    }

    @Test void directoryIsAnsweredWithoutCopyingIt() {
        var data = new SecuritySavedData();
        var seen = UUID.randomUUID();
        var later = UUID.randomUUID();
        data.rememberPlayer(seen, "Seen");
        assertTrue(data.knows(seen));
        assertFalse(data.knows(later));

        var view = data.players();
        assertSame(view, data.players(), "players() must not build a new map per call");
        data.rememberPlayer(later, "Later");
        assertEquals("Later", view.get(later), "the view follows the directory");
        assertTrue(data.knows(later));
        assertThrows(UnsupportedOperationException.class, () -> view.put(UUID.randomUUID(), "Intruder"));
    }

    @Test void allowancesEndWithTheAccessThatEarnedThem() {
        var data = new SecuritySavedData();
        var terminal = UUID.randomUUID();
        var elsewhere = UUID.randomUUID();
        var owner = UUID.randomUUID();
        var crafter = UUID.randomUUID();
        var keeper = UUID.randomUUID();
        var diamond = AEItemKey.of(Items.DIAMOND);
        data.create(terminal, owner);
        data.create(elsewhere, owner);
        data.update(terminal, data.policy(terminal).trust(owner, crafter, Permission.CRAFT.bit())
                .trust(owner, keeper, Permission.CRAFT.bit()));
        data.update(elsewhere, data.policy(elsewhere).trust(owner, crafter, Permission.CRAFT.bit()));
        data.recordCraftedOutput(terminal, crafter, new GenericStack(diamond, 5));
        data.recordCraftedOutput(terminal, keeper, new GenericStack(diamond, 2));
        data.recordCraftedOutput(terminal, owner, new GenericStack(diamond, 1));
        data.recordCraftedOutput(elsewhere, crafter, new GenericStack(diamond, 7));

        data.update(terminal, data.policy(terminal).trust(owner, crafter, Permission.VIEW.bit()));
        assertEquals(5, data.craftedAmount(terminal, crafter, diamond), "a permission change keeps the claim");

        data.update(terminal, data.policy(terminal).remove(owner, crafter));
        assertEquals(0, data.craftedAmount(terminal, crafter, diamond), "removing trust drops the claim");
        assertEquals(2, data.craftedAmount(terminal, keeper, diamond), "other players keep theirs");
        assertEquals(7, data.craftedAmount(elsewhere, crafter, diamond), "other terminals are untouched");

        data.recordCraftedOutput(terminal, crafter, new GenericStack(diamond, 3));
        assertEquals(0, data.craftedAmount(terminal, crafter, diamond), "a job finishing after removal banks nothing");
        data.update(terminal, data.policy(terminal).trust(owner, crafter, Permission.CRAFT.bit()));
        assertEquals(0, data.craftedAmount(terminal, crafter, diamond), "trusting again grants nothing back");

        data.update(terminal, data.policy(terminal).transfer(owner, keeper));
        assertEquals(0, data.craftedAmount(terminal, owner, diamond), "a transfer drops the old owner's claim");
        assertEquals(2, data.craftedAmount(terminal, keeper, diamond), "the new owner keeps their own");
    }

    private static SecuritySavedData.ChunkKey chunk(int x, int z) {
        return new SecuritySavedData.ChunkKey("minecraft:overworld", x, z);
    }

    @Test void reconcileRemembersTheFootprintAndForgetsOnlyAcceptedChunksOutsideIt() {
        var data = new SecuritySavedData();
        var terminal = UUID.randomUUID();
        data.create(terminal, UUID.randomUUID());
        assertTrue(data.reconcileChunks(terminal, Set.of(chunk(0, 0), chunk(1, 0), chunk(2, 0)), c -> false));
        assertEquals(Set.of(chunk(0, 0), chunk(1, 0), chunk(2, 0)), data.footprint(terminal));

        var consulted = new java.util.HashSet<SecuritySavedData.ChunkKey>();
        var current = Set.of(chunk(0, 0), chunk(5, 5));
        assertTrue(data.reconcileChunks(terminal, current, c -> consulted.add(c) && c.equals(chunk(1, 0))
                || c.equals(chunk(0, 0))));
        assertEquals(Set.of(chunk(0, 0), chunk(2, 0), chunk(5, 5)), data.footprint(terminal),
                "current chunks are added and kept even when accepted; only accepted chunks outside it go");
        assertEquals(Set.of(chunk(1, 0), chunk(2, 0)), consulted, "only chunks outside the footprint are consulted");

        assertTrue(data.reconcileChunks(terminal, Set.of(chunk(5, 5)), c -> true));
        assertEquals(Set.of(chunk(5, 5)), data.footprint(terminal), "a provable footprint shrinks to the network");
    }

    @Test void reconcileWritesOnlyWhenTheRememberedSetChanges() {
        var data = new SecuritySavedData();
        var terminal = UUID.randomUUID();
        data.create(terminal, UUID.randomUUID());
        data.reconcileChunks(terminal, Set.of(chunk(0, 0), chunk(1, 1)), c -> false);
        data.setDirty(false);
        long revision = data.footprintRevision();

        assertFalse(data.reconcileChunks(terminal, Set.of(chunk(0, 0), chunk(1, 1)), c -> {
            throw new AssertionError("nothing outside the footprint to consult");
        }));
        assertFalse(data.reconcileChunks(terminal, Set.of(chunk(0, 0)), c -> false), "an unprovable chunk stays");
        assertFalse(data.isDirty(), "an unchanged footprint is not written");
        assertEquals(revision, data.footprintRevision());
        assertEquals(Set.of(chunk(0, 0), chunk(1, 1)), data.footprint(terminal));

        assertTrue(data.reconcileChunks(terminal, Set.of(chunk(0, 0)), c -> true));
        assertTrue(data.isDirty());
        assertNotEquals(revision, data.footprintRevision(), "a change is visible through the revision");
        assertThrows(UnsupportedOperationException.class, () -> data.footprint(terminal).add(chunk(9, 9)));
    }

    @Test void retiredTerminalsKeepNoFootprint() {
        var data = new SecuritySavedData();
        var terminal = UUID.randomUUID();
        data.create(terminal, UUID.randomUUID());
        data.reconcileChunks(terminal, Set.of(chunk(0, 0)), c -> false);
        long revision = data.footprintRevision();
        data.retire(terminal);
        assertTrue(data.footprint(terminal).isEmpty());
        assertNotEquals(revision, data.footprintRevision(), "retiring changes what callers last saw");
        assertFalse(data.reconcileChunks(terminal, Set.of(chunk(0, 0)), c -> false));
        assertTrue(data.footprint(terminal).isEmpty(), "a retired terminal does not start remembering again");
    }

    @Test void prunedFootprintSurvivesSaveAndLoadInTheSameFormat() {
        var data = new SecuritySavedData();
        var terminal = UUID.randomUUID();
        data.create(terminal, UUID.randomUUID());
        data.reconcileChunks(terminal, Set.of(chunk(0, 0), chunk(7, -3),
                new SecuritySavedData.ChunkKey("minecraft:the_nether", 1, 2)), c -> false);
        data.reconcileChunks(terminal, Set.of(chunk(0, 0)), c -> c.x() == 7);
        var saved = data.save(new CompoundTag());
        assertEquals(SecuritySavedData.FORMAT, saved.getInt("format"));
        var restored = SecuritySavedData.load(saved);
        assertEquals(Set.of(chunk(0, 0), new SecuritySavedData.ChunkKey("minecraft:the_nether", 1, 2)),
                restored.footprint(terminal));
    }

    @Test void deniedAttemptsOfOneKindAreCountedTogetherNewestFirst() {
        var terminal = UUID.randomUUID();
        var guest = UUID.randomUUID();
        var other = UUID.randomUUID();
        var data = new SecuritySavedData();
        data.recordDenial(terminal, guest, "Guest", Permission.VIEW, 0);
        assertTrue(data.denials(terminal).isEmpty(), "a terminal without a policy keeps no log");
        data.create(terminal, UUID.randomUUID());

        data.recordDenial(terminal, guest, "Guest", Permission.EXTRACT, 100_000);
        var first = data.denials(terminal);
        data.recordDenial(terminal, guest, "Guest", Permission.EXTRACT, 100_999);
        assertSame(first, data.denials(terminal), "checks failed by the same click change nothing");
        data.recordDenial(terminal, other, "Other", Permission.EXTRACT, 101_000);
        data.recordDenial(terminal, guest, "Guest", Permission.EXTRACT, 102_000);
        data.recordDenial(terminal, guest, "Guest", Permission.BUILD, 103_000);
        assertEquals(List.of(
                new SecuritySavedData.Denial(guest, "Guest", Permission.BUILD, 1, 103_000),
                new SecuritySavedData.Denial(guest, "Guest", Permission.EXTRACT, 2, 102_000),
                new SecuritySavedData.Denial(other, "Other", Permission.EXTRACT, 1, 101_000)), data.denials(terminal));

        data.recordDenial(terminal, guest, "Guest", Permission.EXTRACT, 10_000_000);
        assertEquals(4, data.denials(terminal).size(), "a much later attempt is a new entry");
        assertEquals(1, data.denials(terminal).get(0).count());
        data.retire(terminal);
        assertTrue(data.denials(terminal).isEmpty());
    }

    @Test void theDenialLogIsBoundedAndSurvivesSaveAndLoad() {
        var terminal = UUID.randomUUID();
        var data = new SecuritySavedData();
        data.create(terminal, UUID.randomUUID());
        for (int i = 0; i < SecuritySavedData.MAX_DENIALS + 5; i++) {
            data.recordDenial(terminal, new UUID(1, i), "n".repeat(100), Permission.VIEW, i);
        }
        assertEquals(SecuritySavedData.MAX_DENIALS, data.denials(terminal).size());
        assertEquals(new UUID(1, SecuritySavedData.MAX_DENIALS + 4), data.denials(terminal).get(0).player());
        assertEquals(64, data.denials(terminal).get(0).name().length(), "the most the packet can carry");

        var saved = data.save(new CompoundTag());
        assertEquals(data.denials(terminal), SecuritySavedData.load(saved).denials(terminal));

        var rows = saved.getList("policies", Tag.TAG_COMPOUND).getCompound(0).getList("denials", Tag.TAG_COMPOUND);
        rows.getCompound(0).putString("permission", "FROM_A_NEWER_VERSION");
        rows.getCompound(1).remove("player");
        assertEquals(SecuritySavedData.MAX_DENIALS - 2,
                SecuritySavedData.load(saved).denials(terminal).size(), "bad entries are dropped");
    }
}
