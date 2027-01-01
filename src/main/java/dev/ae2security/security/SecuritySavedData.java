package dev.ae2security.security;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import dev.ae2security.MESecurity;
import dev.ae2security.network.PlayerSearchRequest;
import dev.ae2security.network.PlayerSearchResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.neoforged.neoforge.common.IOUtilities;
import org.slf4j.Logger;

/** World-owned records. Tombstones distinguish deliberately removed terminals from missing data. */
public final class SecuritySavedData extends SavedData {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Identifier ID = MESecurity.id("policies");
    /** Inside the world's data folder, where the game keeps saved data that belongs to no single dimension. */
    private static final String FILE = ID.getNamespace() + "/" + ID.getPath() + ".dat";
    /** The same data as Minecraft 1.21.1 stored it. The game's world upgrade leaves this file where it is. */
    private static final String LEGACY_FILE = "ae2security_policies.dat";
    /** What the 1.21.1 file is called once its contents are in {@link #FILE}. */
    private static final String MIGRATED_FILE = LEGACY_FILE + ".migrated";
    /** 4 added the Collect permission; older data grants it to every entry that has Craft. */
    static final int FORMAT = 4;

    /**
     * Minecraft catches every Exception thrown while reading saved data, logs it and carries on with an
     * empty instance that the next autosave writes over the original file. Unreadable policy data is
     * therefore reported as an Error, which stops the server with the file intact.
     */
    public static final class CorruptDataError extends Error {
        private CorruptDataError(String file, String detail, Throwable cause) {
            super("ME Security could not read its saved policies from data/" + file + " in the world folder: " + detail
                    + ". Restore that file from a backup, or delete it to reset every ME Security Terminal to the"
                    + " player who placed it with no trusted players. The server is stopping so that the file is"
                    + " not overwritten with empty data.", cause);
        }

        CorruptDataError(String message, Throwable cause) { super(message, cause); }
    }

    /** Parsed dimension ids, by their saved string. Absent means malformed. Bounded by the ids in the saved data. */
    private static final Map<String, Optional<ResourceKey<Level>>> DIMENSION_KEYS = new ConcurrentHashMap<>();

    public record ChunkKey(String dimension, int x, int z) {
        /** The dimension as a resource key, parsed once per distinct id, or null when the id is malformed. */
        public ResourceKey<Level> dimensionKey() {
            return DIMENSION_KEYS.computeIfAbsent(dimension, id -> {
                var parsed = Identifier.tryParse(id);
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

    static final Codec<SecuritySavedData> CODEC = new Codec<>() {
        @Override
        public <T> DataResult<T> encode(SecuritySavedData data, DynamicOps<T> ops, T prefix) {
            return DataResult.success(NbtOps.INSTANCE.convertTo(ops, data.save(nbt(ops))));
        }

        /** Never returns an error result: the game would log it and carry on without the data. */
        @Override
        public <T> DataResult<Pair<SecuritySavedData, T>> decode(DynamicOps<T> ops, T input) {
            if (input == null || !(ops.convertTo(NbtOps.INSTANCE, input) instanceof CompoundTag tag)) {
                throw new CorruptDataError(FILE, "it holds no policy data", null);
            }
            return DataResult.success(Pair.of(load(tag, nbt(ops), FILE), ops.empty()));
        }

        /** NBT with the caller's registry access, which item and fluid keys need. */
        private DynamicOps<Tag> nbt(DynamicOps<?> ops) {
            return ops instanceof RegistryOps<?> registry ? registry.withParent(NbtOps.INSTANCE) : NbtOps.INSTANCE;
        }
    };
    static final SavedDataType<SecuritySavedData> TYPE = new SavedDataType<>(ID, SecuritySavedData::new, CODEC);

    public static SecuritySavedData get(MinecraftServer server) {
        var loaded = server.getDataStorage().get(TYPE); // asked many times a tick, so look nothing else up
        return loaded != null ? loaded
                : open(server.getDataStorage(), server.getWorldPath(LevelResource.DATA), server.registryAccess());
    }

    /**
     * Only for when the storage returned nothing: the world is new to this mod, was last saved by Minecraft 1.21.1,
     * or its file could not be read. If the current file is on disk, its read failed before it reached
     * {@link #CODEC} (a truncated or non-NBT file) and starting empty would lose it.
     */
    private static SecuritySavedData open(SavedDataStorage storage, Path dataFolder, HolderLookup.Provider registries) {
        var file = dataFolder.resolve(FILE);
        if (Files.exists(file)) throw new CorruptDataError(FILE, "the file exists but is not readable NBT", null);
        var legacy = dataFolder.resolve(LEGACY_FILE);
        var data = Files.exists(legacy) ? migrate(storage, legacy, file, registries) : new SecuritySavedData();
        storage.set(TYPE, data);
        return data;
    }

    /** Before any level loads, so that unreadable policies stop the server instead of failing a chunk. */
    public static void start(MinecraftServer server) {
        start(server.getDataStorage(), server.getWorldPath(LevelResource.DATA), server.registryAccess());
    }

    static SecuritySavedData start(SavedDataStorage storage, Path dataFolder, HolderLookup.Provider registries) {
        var loaded = storage.get(TYPE);
        if (loaded == null) return open(storage, dataFolder, registries);
        // Left behind when the server stopped halfway through the import, or when the file could not be renamed.
        var legacy = dataFolder.resolve(LEGACY_FILE);
        if (Files.exists(legacy)) setAside(legacy);
        return loaded;
    }

    /**
     * Brings a 1.21.1 world's owners, trusted players and permissions along. Newer Minecraft looks for saved data
     * in a folder per mod and does not move a mod's old file there. The new file is written before the old one is
     * renamed, so there is a complete copy on disk at every moment.
     */
    private static SecuritySavedData migrate(SavedDataStorage storage, Path legacy, Path file,
            HolderLookup.Provider registries) {
        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        CompoundTag saved;
        try {
            saved = storage.readTagFromDisk(legacy, null, 0).getCompound("data").orElse(null);
        } catch (Exception e) {
            throw new CorruptDataError(LEGACY_FILE, "the file exists but is not readable NBT", e);
        }
        if (saved == null) throw new CorruptDataError(LEGACY_FILE, "it holds no policy data", null);
        var data = load(saved, ops, LEGACY_FILE);
        try {
            var tag = new CompoundTag();
            tag.put("data", data.save(ops));
            NbtUtils.addCurrentDataVersion(tag);
            Files.createDirectories(file.getParent());
            IOUtilities.writeNbtCompressed(tag, file);
            setAside(legacy);
        } catch (IOException e) {
            // The old file stays the only copy until the data, which is in memory now, is saved with the world.
            LOGGER.warn("Could not write the imported ME Security policies to data/{} yet", FILE, e);
        }
        LOGGER.info("Imported {} ME Security Terminal policies from data/{}, saved by an older Minecraft version. "
                + "They are now kept in data/{}.", data.policies.size(), LEGACY_FILE, FILE);
        return data;
    }

    /**
     * The old file must not keep its name once the new one is in use: if the new one were ever deleted to start
     * over, trust that was revoked since the upgrade would come back. Earlier copies are never overwritten.
     */
    private static void setAside(Path legacy) {
        var kept = legacy.resolveSibling(MIGRATED_FILE);
        for (int i = 2; Files.exists(kept); i++) kept = legacy.resolveSibling(MIGRATED_FILE + "." + i);
        try {
            Files.move(legacy, kept);
            LOGGER.info("Renamed data/{} to {}, because its policies are now kept in data/{}.", LEGACY_FILE,
                    kept.getFileName(), FILE);
        } catch (IOException e) {
            LOGGER.warn("Could not rename data/{}. Move it out of the world folder: if data/{} is ever deleted, the "
                    + "old file would be imported again, with everyone who was trusted back then.", LEGACY_FILE, FILE, e);
        }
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
        entries.addFirst(new Denial(player, name, permission, count, now));
        if (entries.size() > MAX_DENIALS) entries.removeLast();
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
        return server.registryAccess().lookup(Registries.LEVEL_STEM)
                .map(stems -> !stems.containsKey(dimension.identifier())).orElse(true);
    }

    /**
     * @param ops NBT ops with registry access, for the keys of uncollected crafting outputs
     * @param file the file being read, for messages
     */
    static SecuritySavedData load(CompoundTag tag, DynamicOps<Tag> ops, String file) {
        var data = new SecuritySavedData();
        // Malformed policy or tombstone data is a world error, never a reason to make storage public or
        // to start over empty. It must leave as an Error: see CorruptDataError.
        // Craft let players collect finished outputs only in the unreleased development formats 2 and 3.
        // Published 1.0.0 and 1.1.0 wrote format 1 and had no collection, so their Craft grants nothing more.
        int format = tag.getIntOr("format", 1);
        boolean craftImpliesCollect = format == 2 || format == 3;
        try {
            for (var row : strictList(tag, "policies", CompoundTag.class)) {
                var id = uuid(row, "terminal");
                if (id == null) throw new IllegalArgumentException("a policy entry has no terminal id");
                var policy = row.getCompound("policy").orElseThrow(
                        () -> new IllegalArgumentException("terminal " + id + " has no policy"));
                data.policies.put(id, PolicyNbt.read(policy, craftImpliesCollect));
                var chunks = new HashSet<ChunkKey>();
                row.getListOrEmpty("chunks").compoundStream().forEach(chunk -> chunks.add(new ChunkKey(
                        chunk.getStringOr("dimension", ""), chunk.getIntOr("x", 0), chunk.getIntOr("z", 0))));
                data.footprints.put(id, chunks);
                if (row.contains("location")) {
                    var location = row.getCompound("location").map(TerminalLocation::read).orElse(null);
                    // Optional: an unreadable location is treated like one never recorded.
                    if (location == null) LOGGER.warn("Ignoring an unreadable location for terminal {} in data/{}", id, file);
                    else data.locations.put(id, location);
                }
                var log = readDenials(row, file);
                if (!log.isEmpty()) data.denials.put(id, log);
            }
            for (var element : strictList(tag, "retired", IntArrayTag.class)) {
                data.retired.add(UUIDUtil.CODEC.parse(NbtOps.INSTANCE, element).getOrThrow(
                        error -> new IllegalArgumentException("a retired terminal has a malformed id")));
            }
        } catch (RuntimeException e) {
            throw new CorruptDataError(file, e.getMessage() == null ? e.toString() : e.getMessage(), e);
        }
        // The directory and the allowances grant nothing by themselves, so one bad entry is dropped.
        tag.getListOrEmpty("players").compoundStream().forEach(row -> {
            var id = uuid(row, "id");
            var name = row.getStringOr("name", "");
            if (id == null || name.isEmpty()) {
                LOGGER.warn("Skipping an unreadable player directory entry in data/{}: {}", file, row);
            } else {
                data.players.put(id, name);
            }
        });
        // Build once on load, before anyone opens a terminal. Later joins update a single entry.
        data.directory = new PlayerDirectorySearch(data.players);
        tag.getListOrEmpty("craftedOutputs").compoundStream().forEach(row -> {
            var terminal = uuid(row, "terminal");
            var player = uuid(row, "player");
            var output = GenericStack.CODEC.parse(ops, row.getCompoundOrEmpty("output")).result().orElse(null);
            if (terminal == null || player == null || output == null) {
                LOGGER.warn("Skipping an unreadable crafted-output allowance in data/{}: {}", file, row);
            } else {
                data.recordCraftedOutput(terminal, player, output);
            }
        });
        return data;
    }

    /** The log decides nothing, so an entry that cannot be read is dropped. */
    private static List<Denial> readDenials(CompoundTag row, String file) {
        var entries = new ArrayList<Denial>();
        row.getListOrEmpty("denials").compoundStream().forEach(entry -> {
            var player = uuid(entry, "player");
            var permission = Permission.byName(entry.getStringOr("permission", ""));
            int count = entry.getIntOr("count", 0);
            if (entries.size() == MAX_DENIALS || permission == null || player == null || count < 1) {
                LOGGER.warn("Skipping an unreadable denied attempt in data/{}: {}", file, entry);
            } else {
                entries.add(new Denial(player, entry.getStringOr("name", ""), permission, count,
                        entry.getLongOr("last", 0)));
            }
        });
        return List.copyOf(entries);
    }

    /** Null when the key is missing or holds no UUID. */
    private static UUID uuid(CompoundTag tag, String key) {
        return tag.getIntArray(key).filter(ints -> ints.length == 4).map(UUIDUtil::uuidFromIntArray).orElse(null);
    }

    /** Every version has written these lists, even when empty, so a missing one is as wrong as a malformed one. */
    static <T extends Tag> List<T> strictList(CompoundTag tag, String key, Class<T> elementType) {
        if (!(tag.get(key) instanceof ListTag list) || !list.stream().allMatch(elementType::isInstance)) {
            throw new IllegalArgumentException("'" + key + "' is not a list of the expected kind");
        }
        return list.stream().map(elementType::cast).toList();
    }

    /** What is left of some data after the world was saved and loaded. For tests. */
    public static SecuritySavedData copyThroughNbt(SecuritySavedData data, HolderLookup.Provider registries) {
        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        return CODEC.parse(ops, CODEC.encodeStart(ops, data).getOrThrow()).getOrThrow();
    }

    /** Written exactly as on Minecraft 1.21.1, so that its files and these are read by the same code. */
    CompoundTag save(DynamicOps<Tag> ops) {
        var tag = new CompoundTag();
        tag.putInt("format", FORMAT);
        var entries = new ListTag();
        policies.forEach((id, policy) -> {
            var row = new CompoundTag();
            row.store("terminal", UUIDUtil.CODEC, id);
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
                entry.store("player", UUIDUtil.CODEC, denial.player());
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
        retired.stream().sorted().forEach(id -> tombstones.add(new IntArrayTag(UUIDUtil.uuidToIntArray(id))));
        tag.put("retired", tombstones);
        var known = new ListTag();
        players.forEach((id, name) -> {
            var row = new CompoundTag();
            row.store("id", UUIDUtil.CODEC, id);
            row.putString("name", name);
            known.add(row);
        });
        tag.put("players", known);
        var outputs = new ListTag();
        craftedOutputs.forEach((claim, amount) -> {
            var row = new CompoundTag();
            row.store("terminal", UUIDUtil.CODEC, claim.terminal());
            row.store("player", UUIDUtil.CODEC, claim.player());
            row.store("output", GenericStack.CODEC, ops, new GenericStack(claim.key(), amount));
            outputs.add(row);
        });
        tag.put("craftedOutputs", outputs);
        return tag;
    }
}
