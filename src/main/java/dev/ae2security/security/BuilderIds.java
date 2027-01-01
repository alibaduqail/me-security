package dev.ae2security.security;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.UUID;

import appeng.api.features.IPlayerRegistry;
import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.slf4j.Logger;

/**
 * Keeps track of who built what when a Minecraft 1.21.1 world is opened for the first time.
 *
 * <p>AE2 saves the builder of a device as a number, and which player each number stands for in one file. Newer
 * Minecraft keeps that file elsewhere, and AE2 does not look at the old one: it would forget every builder and give
 * the numbers out again from zero, so the first player to place something would count as the builder of whatever
 * belonged to number zero. Who may claim a network, what a subnet may do and who owns a terminal whose policy was
 * lost all depend on the builder. Here the same players get the same numbers again, through AE2's own API.
 */
public final class BuilderIds {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final LevelResource LEGACY_FILE = new LevelResource("data/ae2_players.dat");
    private static final LevelResource FILE = new LevelResource("dimensions/minecraft/overworld/data/ae2/players.dat");

    private BuilderIds() {}

    /** The overworld loads before any chunk does, and before anyone can be given a new number. */
    public static void levelLoaded(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) restore(level);
    }

    private static void restore(ServerLevel overworld) {
        var server = overworld.getServer();
        var legacy = server.getWorldPath(LEGACY_FILE);
        // Once AE2 has saved its own file, its numbers are in use and must not change.
        if (!Files.exists(legacy) || Files.exists(server.getWorldPath(FILE))) return;
        var builders = load(server.getDataStorage(), legacy);
        assign(IPlayerRegistry.getMapping(overworld), builders);
        LOGGER.info("Restored the builders of this world's AE2 networks from before the upgrade: {} players.", builders.size());
    }

    /**
     * This is the only chance to read them. Carrying on without would let AE2 give the old numbers to other players
     * and save that, so the server stops here, before AE2 has been asked for anything.
     */
    static SortedMap<Integer, UUID> load(SavedDataStorage storage, Path legacy) {
        try {
            var saved = storage.readTagFromDisk(legacy, null, 0).getCompound("data").orElseThrow();
            return read(saved.getIntArray("playerIds").orElseThrow(), saved.getLongArray("profileIds").orElseThrow());
        } catch (Exception e) {
            throw unusable(e.toString(), e);
        }
    }

    /** Checked as a whole first: AE2 cannot take a number back. */
    static void assign(IPlayerRegistry registry, SortedMap<Integer, UUID> builders) {
        builders.forEach((number, player) -> {
            var taken = registry.getProfileId(number);
            if (taken != null && !taken.equals(player)) throw unusable("AE2 already gave number " + number + " to " + taken, null);
        });
        builders.forEach((number, player) -> {
            int given = registry.getPlayerId(player);
            if (given != number) throw unusable("AE2 gave " + player + " number " + given + " instead of " + number, null);
        });
    }

    private static SecuritySavedData.CorruptDataError unusable(String detail, Exception cause) {
        return new SecuritySavedData.CorruptDataError("ME Security could not restore who built this world's AE2 networks"
                + " from data/ae2_players.dat in the world folder: " + detail + ". Restore that file from a backup, or"
                + " delete it to go on without it. AE2 then counts devices placed before the upgrade as built by whoever"
                + " builds first from now on, and that player could secure a network that has no Security Terminal yet."
                + " The server is stopping because this cannot be undone.", cause);
    }

    /** By number, from zero and without gaps, which is how AE2 gives them out. Anything else is not restored at all. */
    static SortedMap<Integer, UUID> read(int[] numbers, long[] profiles) {
        if (numbers.length * 2 != profiles.length) throw new IllegalArgumentException("the two lists do not match");
        var builders = new TreeMap<Integer, UUID>();
        for (int i = 0; i < numbers.length; i++) builders.put(numbers[i], new UUID(profiles[i * 2], profiles[i * 2 + 1]));
        if (builders.size() != numbers.length || !builders.isEmpty()
                && (builders.firstKey() != 0 || builders.lastKey() != builders.size() - 1)) {
            throw new IllegalArgumentException("the numbers are not consecutive");
        }
        if (Set.copyOf(builders.values()).size() != builders.size()) {
            throw new IllegalArgumentException("a player has two numbers");
        }
        return builders;
    }
}
