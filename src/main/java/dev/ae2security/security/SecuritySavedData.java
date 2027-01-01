package dev.ae2security.security;

import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.Supplier;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import com.mojang.logging.LogUtils;
import dev.ae2security.network.PlayerSearchRequest;
import dev.ae2security.network.PlayerSearchResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

/** World-owned records. Tombstones distinguish deliberately removed terminals from missing data. */
public final class SecuritySavedData extends SavedData {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String NAME = "ae2security_policies";
    private static final String FILE = "data/" + NAME + ".dat";
    /** 4 added the Collect permission; older data grants it to every entry that has Craft. */
    static final int FORMAT = 4;

    /**
     * Minecraft catches every Exception thrown while reading saved data, logs it and carries on with an
     * empty instance that the next autosave writes over the original file. Unreadable policy data is
     * therefore reported as an Error, which stops the server with the file intact.
     */
    public static final class CorruptDataError extends Error {
        private CorruptDataError(String detail, Throwable cause) {
            super("ME Security could not read its saved policies from " + FILE + " in the world folder: " + detail
                    + ". Restore that file from a backup, or delete it to reset every ME Security Terminal to the"
                    + " player who placed it with no trusted players. The server is stopping so that the file is"
                    + " not overwritten with empty data.", cause);
        }
    }

    /** Parsed dimension ids, by their saved string. Absent means malformed. Bounded by the ids in the saved data. */
    private static final Map<String, Optional<ResourceKey<Level>>> DIMENSION_KEYS = new ConcurrentHashMap<>();

    public record ChunkKey(String dimension, int x, int z) {
        /** The dimension as a resource key, parsed once per distinct id, or null when the id is malformed. */
        public ResourceKey<Level> dimensionKey() {
            return DIMENSION_KEYS.computeIfAbsent(dimension, id -> {
                var parsed = ResourceLocation.tryParse(id);
                return parsed == null ? Optional.empty() : Optional.of(ResourceKey.create(Registries.DIMENSION, parsed));
            }).orElse(null);
        }
    }
    private final Map<UUID, SecurityPolicy> policies = new HashMap<>();
    private final Map<UUID, Set<ChunkKey>> footprints = new HashMap<>();
    private final Set<UUID> retired = new HashSet<>();
    /** Canonical location of each live policy's terminal; absent means unknown (older data). */
    private final Map<UUID, TerminalLocation> locations = new HashMap<>();
    /** Where each identity's parts are currently in the world. Server lifetime only, never saved. */
    private final Map<UUID, Set<TerminalLocation>> inWorld = new HashMap<>();
    private final Map<UUID, String> players = new HashMap<>();
    private final Map<UUID, String> playersView = Collections.unmodifiableMap(players);
    private record CraftedOutput(UUID terminal, UUID player, AEKey key) {}
    private final Map<CraftedOutput, Long> craftedOutputs = new HashMap<>();
    /**
     * What one stranger was denied on a terminal's network. Attempts of the same kind close together are one entry.
     * The name is kept because a machine's fake player is never in the directory.
     */
    public record Denial(UUID player, String name, Permission permission, int count, long lastMillis) {
        public Denial {
            // The packet to the owner's screen carries at most 64 characters; a fake player may have any name.
            if (name.length() > 64) name = name.substring(0, 64);
        }
    }
    /** Entries kept per terminal; the oldest go first. */
    public static final int MAX_DENIALS = 20;
    /** Attempts this soon after the last are part of the same action: one click can fail several checks. */
    private static final long DENIAL_REPEAT_MILLIS = 1_000;
    /** Attempts within this time of the last are counted in the same entry. */
    private static final long DENIAL_MERGE_MILLIS = 10 * 60_000;
    /** Newest first. The lists are immutable and replaced on every change. */
    private final Map<UUID, List<Denial>> denials = new HashMap<>();
    private PlayerDirectorySearch directory = new PlayerDirectorySearch(players);
    private long directoryRevision;
    private long footprintRevision;

    public static SecuritySavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(SecuritySavedData::load,
                empty(() -> server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(NAME + ".dat")), NAME);
    }

    /**
     * Only runs when nothing was loaded. If the file is nevertheless on disk, the
     * read failed below {@link #load} (a truncated or non-NBT file) and starting empty would lose it.
     */
    static Supplier<SecuritySavedData> empty(Supplier<Path> file) {
        return () -> {
            if (Files.exists(file.get())) throw new CorruptDataError("the file exists but is not readable NBT", null);
            return new SecuritySavedData();
        };
    }

    public SecurityPolicy policy(UUID terminal) { return policies.get(terminal); }
    public boolean retired(UUID terminal) { return retired.contains(terminal); }
    /** A live read-only view, not a copy: do not hold it across a tick. */
    public Map<UUID, String> players() { return playersView; }
    public boolean knows(UUID player) { return players.containsKey(player); }
    public long directoryRevision() { return directoryRevision; }
    public String name(UUID player) { return players.getOrDefault(player, player.toString()); }

    /** Completed final outputs only; authorization is rechecked against the current grid on collection. */
    public long craftedAmount(UUID terminal, UUID player, AEKey key) {
        return craftedOutputs.getOrDefault(new CraftedOutput(terminal, player, key), 0L);
    }

    public void recordCraftedOutput(UUID terminal, UUID player, GenericStack output) {
        var policy = policies.get(terminal);
        if (policy == null || retired.contains(terminal) || output == null || output.amount() <= 0) return;
        // A job that finishes after its requester lost access must not bank an allowance for later.
        if (!hasStanding(policy, player)) return;
        var claim = new CraftedOutput(terminal, player, output.what());
        long previous = craftedOutputs.getOrDefault(claim, 0L);
        craftedOutputs.put(claim, previous + Math.min(output.amount(), Long.MAX_VALUE - previous));
        setDirty();
    }

    public void consumeCraftedOutput(UUID terminal, UUID player, AEKey key, long amount) {
        if (amount <= 0) return;
        var claim = new CraftedOutput(terminal, player, key);
        long previous = craftedOutputs.getOrDefault(claim, 0L);
        if (previous == 0) return;
        if (amount >= previous) craftedOutputs.remove(claim);
        else craftedOutputs.put(claim, previous - amount);
        setDirty();
    }

    public PlayerSearchResult searchPlayers(PlayerSearchRequest request, SecurityPolicy policy, Set<UUID> online) {
        return directory.search(request, policy, online);
    }

    /** Someone joined or left, so open screens have to ask for the list again. Nothing saved has changed. */
    public void presenceChanged() { directoryRevision++; }

    /** The strangers recently denied on a terminal's network, newest first. The same list until something changes. */
    public List<Denial> denials(UUID terminal) { return denials.getOrDefault(terminal, List.of()); }

    public void recordDenial(UUID terminal, UUID player, String name, Permission permission, long now) {
        if (!policies.containsKey(terminal)) return;
        var entries = new ArrayList<>(denials(terminal));
        int count = 1;
        for (var iterator = entries.iterator(); iterator.hasNext();) {
            var entry = iterator.next();
            if (!entry.player().equals(player) || entry.permission() != permission) continue;
            // A negative gap means the system clock was set back; count on from there.
            long gap = now - entry.lastMillis();
            if (gap >= 0 && gap < DENIAL_REPEAT_MILLIS) return;
            if (gap < DENIAL_MERGE_MILLIS) {
                count = entry.count() == Integer.MAX_VALUE ? entry.count() : entry.count() + 1;
                iterator.remove();
            }
            break;
        }
        entries.add(0, new Denial(player, name, permission, count, now));
        if (entries.size() > MAX_DENIALS) entries.remove(entries.size() - 1);
        denials.put(terminal, List.copyOf(entries));
        setDirty();
    }

    public void rememberPlayer(UUID id, String name) {
        var previous = players.put(id, name);
        if (!Objects.equals(previous, name)) {
            directory.update(id, previous, name);
            directoryRevision++;
            setDirty();
        }
    }

    public void create(UUID terminal, UUID owner) {
        create(terminal, SecurityPolicy.create(owner));
    }

    /** Also used to give a copied terminal its own policy with the original's owner and trust. */
    public void create(UUID terminal, SecurityPolicy policy) {
        if (policies.containsKey(terminal) || retired.contains(terminal)) {
            throw new IllegalStateException("Security terminal identity already exists");
        }
        policies.put(terminal, policy);
        setDirty();
    }

    public TerminalLocation location(UUID terminal) { return locations.get(terminal); }

    public void setLocation(UUID terminal, TerminalLocation location) {
        if (!policies.containsKey(terminal)) return;
        if (!location.equals(locations.put(terminal, location))) setDirty();
    }

    public void markInWorld(UUID terminal, TerminalLocation location) {
        inWorld.computeIfAbsent(terminal, key -> new HashSet<>()).add(location);
    }

    public void markOutOfWorld(UUID terminal, TerminalLocation location) {
        var where = inWorld.get(terminal);
        if (where != null && where.remove(location) && where.isEmpty()) inWorld.remove(terminal);
    }

    /** A copy; entries can be stale and must be checked against the world. */
    public List<TerminalLocation> inWorldLocations(UUID terminal) {
        var where = inWorld.get(terminal);
        return where == null ? List.of() : List.copyOf(where);
    }

    public void update(UUID terminal, SecurityPolicy policy) {
        if (!policies.containsKey(terminal) || retired.contains(terminal)) {
            throw new IllegalStateException("Security terminal no longer exists");
        }
        var previous = policies.put(terminal, policy);
        dropLapsedClaims(terminal, previous, policy);
        setDirty();
    }

    /** Uncollected allowances end with the access that earned them; trusting the player again grants none back. */
    private void dropLapsedClaims(UUID terminal, SecurityPolicy previous, SecurityPolicy current) {
        if (craftedOutputs.isEmpty()) return;
        boolean ownerChanged = !previous.owner().equals(current.owner());
        if (!ownerChanged && current.trusted().keySet().containsAll(previous.trusted().keySet())) return;
        craftedOutputs.keySet().removeIf(claim -> claim.terminal().equals(terminal)
                && (ownerChanged && claim.player().equals(previous.owner()) || !hasStanding(current, claim.player())));
    }

    static boolean hasStanding(SecurityPolicy policy, UUID player) {
        return policy.isOwner(player) || policy.trusted().containsKey(player);
    }

    public void retire(UUID terminal) {
        policies.remove(terminal);
        if (footprints.remove(terminal) != null) footprintRevision++;
        locations.remove(terminal);
        denials.remove(terminal);
        retired.add(terminal);
        craftedOutputs.keySet().removeIf(claim -> claim.terminal().equals(terminal));
        setDirty();
    }

    /** A read-only view of the chunks remembered for a terminal, empty when there are none. */
    public Set<ChunkKey> footprint(UUID terminal) {
        var chunks = footprints.get(terminal);
        return chunks == null ? Set.of() : Collections.unmodifiableSet(chunks);
    }

    /** Changes whenever any remembered footprint changes, so a caller can tell that its last view is current. */
    public long footprintRevision() { return footprintRevision; }

    /**
     * Remembers every chunk in current, then forgets each remembered chunk outside current that forgettable
     * accepts. The predicate is consulted only for chunks outside current, and only when there are any.
     * Returns whether the remembered set changed; only then is the data marked dirty.
     */
    public boolean reconcileChunks(UUID terminal, Set<ChunkKey> current, Predicate<ChunkKey> forgettable) {
        if (retired.contains(terminal)) return false;
        var stored = footprints.get(terminal);
        if (stored == null) {
            if (current.isEmpty()) return false;
            stored = new HashSet<>();
            footprints.put(terminal, stored);
        }
        boolean changed = stored.addAll(current);
        // stored now contains current, so it holds other chunks exactly when it is larger.
        if (stored.size() > current.size() && stored.removeIf(chunk -> !current.contains(chunk) && forgettable.test(chunk))) {
            changed = true;
        }
        if (changed) {
            footprintRevision++;
            setDirty();
        }
        return changed;
    }

    /** Only prove a split when all formerly connected chunks are available. Never loads a chunk. */
    public boolean topologyLoaded(UUID terminal, MinecraftServer server) {
        var chunks = footprints.get(terminal);
        if (chunks == null || chunks.isEmpty()) return false;
        for (var chunk : chunks) {
            if (!chunkReady(server, chunk)) return false;
        }
        return true;
    }

    /** The loaded level a remembered chunk belongs to, or null. */
    public static ServerLevel level(MinecraftServer server, ChunkKey chunk) {
        var dimension = chunk.dimensionKey();
        return dimension == null ? null : server.getLevel(dimension);
    }

    /** Whether a chunk is loaded and entity-ticking, so that its grid nodes are live. Never loads a chunk. */
    public static boolean chunkReady(MinecraftServer server, ChunkKey chunk) {
        var level = level(server, chunk);
        return level != null && level.hasChunk(chunk.x(), chunk.z())
                && level.isPositionEntityTicking(new BlockPos(chunk.x() << 4, 0, chunk.z() << 4));
    }

    /**
     * Whether a chunk's dimension no longer exists: its id is malformed, or no level is loaded for it and
     * the world does not list it either. A dimension that is listed but not loaded yet is not gone.
     */
    public static boolean dimensionGone(MinecraftServer server, ChunkKey chunk) {
        var dimension = chunk.dimensionKey();
        if (dimension == null) return true;
        if (server.getLevel(dimension) != null) return false;
        return server.registryAccess().registry(Registries.LEVEL_STEM)
                .map(stems -> !stems.containsKey(dimension.location())).orElse(true);
    }

    public static SecuritySavedData load(CompoundTag tag) {
        var data = new SecuritySavedData();
        // Malformed policy or tombstone data is a world error, never a reason to make storage public or
        // to start over empty. It must leave as an Error: see CorruptDataError.
        // Craft let players collect finished outputs only in the unreleased development formats 2 and 3.
        // Published 1.0.0 and 1.1.0 wrote format 1 and had no collection, so their Craft grants nothing more.
        int format = tag.contains("format", Tag.TAG_ANY_NUMERIC) ? tag.getInt("format") : 1;
        boolean craftImpliesCollect = format == 2 || format == 3;
        try {
            for (var element : strictList(tag, "policies", Tag.TAG_COMPOUND)) {
                var row = (CompoundTag) element;
                if (!row.hasUUID("terminal")) throw new IllegalArgumentException("a policy entry has no terminal id");
                var id = row.getUUID("terminal");
                if (!row.contains("policy", Tag.TAG_COMPOUND)) {
                    throw new IllegalArgumentException("terminal " + id + " has no policy");
                }
                data.policies.put(id, PolicyNbt.read(row.getCompound("policy"), craftImpliesCollect));
                var chunks = new HashSet<ChunkKey>();
                for (var c : row.getList("chunks", Tag.TAG_COMPOUND)) {
                    var chunk = (CompoundTag) c;
                    chunks.add(new ChunkKey(chunk.getString("dimension"), chunk.getInt("x"), chunk.getInt("z")));
                }
                data.footprints.put(id, chunks);
                if (row.contains("location")) {
                    var location = row.get("location") instanceof CompoundTag compound ? TerminalLocation.read(compound) : null;
                    // Optional: an unreadable location is treated like one never recorded.
                    if (location == null) LOGGER.warn("Ignoring an unreadable location for terminal {} in {}", id, FILE);
                    else data.locations.put(id, location);
                }
                var log = readDenials(row);
                if (!log.isEmpty()) data.denials.put(id, log);
            }
            for (var element : strictList(tag, "retired", Tag.TAG_INT_ARRAY)) data.retired.add(NbtUtils.loadUUID(element));
        } catch (RuntimeException e) {
            throw new CorruptDataError(e.getMessage() == null ? e.toString() : e.getMessage(), e);
        }
        // The directory and the allowances grant nothing by themselves, so one bad entry is dropped.
        for (var element : tag.getList("players", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) element;
            var name = row.getString("name");
            if (!row.hasUUID("id") || name.isEmpty()) {
                LOGGER.warn("Skipping an unreadable player directory entry in {}: {}", FILE, row);
                continue;
            }
            data.players.put(row.getUUID("id"), name);
        }
        // Build once on load, before anyone opens a terminal. Later joins update a single entry.
        data.directory = new PlayerDirectorySearch(data.players);
        for (var element : tag.getList("craftedOutputs", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) element;
            try {
                if (!row.hasUUID("terminal") || !row.hasUUID("player")) {
                    throw new IllegalArgumentException("missing terminal or player id");
                }
                data.recordCraftedOutput(row.getUUID("terminal"), row.getUUID("player"),
                        GenericStack.readTag(row.getCompound("output")));
            } catch (RuntimeException e) {
                LOGGER.warn("Skipping an unreadable crafted-output allowance in {}: {}", FILE, e.toString());
            }
        }
        return data;
    }

    /** The log decides nothing, so an entry that cannot be read is dropped. */
    private static List<Denial> readDenials(CompoundTag row) {
        var entries = new ArrayList<Denial>();
        for (var element : row.getList("denials", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) element;
            var permission = Permission.byName(entry.getString("permission"));
            if (entries.size() == MAX_DENIALS || permission == null || !entry.hasUUID("player")
                    || entry.getInt("count") < 1) {
                LOGGER.warn("Skipping an unreadable denied attempt in {}: {}", FILE, entry);
                continue;
            }
            entries.add(new Denial(entry.getUUID("player"), entry.getString("name"), permission, entry.getInt("count"),
                    entry.getLong("last")));
        }
        return List.copyOf(entries);
    }

    /** Unlike getList, a present key of the wrong shape is an error instead of an empty list. */
    private static ListTag strictList(CompoundTag tag, String key, int elementType) {
        if (!tag.contains(key)) return new ListTag();
        if (!(tag.get(key) instanceof ListTag list) || !list.isEmpty() && list.getElementType() != elementType) {
            throw new IllegalArgumentException("'" + key + "' is not a list of the expected kind");
        }
        return list;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("format", FORMAT);
        var entries = new ListTag();
        policies.forEach((id, policy) -> {
            var row = new CompoundTag();
            row.putUUID("terminal", id);
            row.put("policy", PolicyNbt.write(policy));
            var chunks = new ListTag();
            for (var key : footprints.getOrDefault(id, Set.of())) {
                var chunk = new CompoundTag();
                chunk.putString("dimension", key.dimension());
                chunk.putInt("x", key.x());
                chunk.putInt("z", key.z());
                chunks.add(chunk);
            }
            row.put("chunks", chunks);
            var location = locations.get(id);
            if (location != null) row.put("location", location.write());
            var log = new ListTag();
            for (var denial : denials(id)) {
                var entry = new CompoundTag();
                entry.putUUID("player", denial.player());
                entry.putString("name", denial.name());
                entry.putString("permission", denial.permission().name());
                entry.putInt("count", denial.count());
                entry.putLong("last", denial.lastMillis());
                log.add(entry);
            }
            if (!log.isEmpty()) row.put("denials", log);
            entries.add(row);
        });
        tag.put("policies", entries);
        var tombstones = new ListTag();
        retired.stream().sorted().forEach(id -> tombstones.add(NbtUtils.createUUID(id)));
        tag.put("retired", tombstones);
        var known = new ListTag();
        players.forEach((id, name) -> {
            var row = new CompoundTag();
            row.putUUID("id", id);
            row.putString("name", name);
            known.add(row);
        });
        tag.put("players", known);
        var outputs = new ListTag();
        craftedOutputs.forEach((claim, amount) -> {
            var row = new CompoundTag();
            row.putUUID("terminal", claim.terminal());
            row.putUUID("player", claim.player());
            row.put("output", GenericStack.writeTag(new GenericStack(claim.key(), amount)));
            outputs.add(row);
        });
        tag.put("craftedOutputs", outputs);
        return tag;
    }

    /**
     * Minecraft 1.20.1 overwrites the file in place, so a crash or a full disk in the middle of a save leaves it cut
     * short, and a server with an unreadable policy file refuses to start. The new data is therefore completed in a
     * second file, which then replaces the first in one step. After a failure the old file stays and the data stays
     * dirty, so that the next save tries again.
     */
    @Override
    public void save(File file) {
        if (!isDirty()) return;
        var root = new CompoundTag();
        root.put("data", save(new CompoundTag()));
        NbtUtils.addCurrentDataVersion(root);
        var target = file.toPath();
        var complete = target.resolveSibling(target.getFileName() + ".new");
        try {
            NbtIo.writeCompressed(root, complete.toFile());
            // Without this, a power cut could keep the replacement but lose what was written to it.
            try (var channel = FileChannel.open(complete, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            try {
                Files.move(complete, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(complete, target, StandardCopyOption.REPLACE_EXISTING);
            }
            setDirty(false);
        } catch (IOException e) {
            LOGGER.error("Could not save the ME Security policies to {}; the previous file is unchanged", target, e);
        }
    }
}
