package dev.ae2security.security;

import java.nio.file.Files;
import java.util.TreeMap;
import java.util.UUID;

import appeng.api.features.IPlayerRegistry;
import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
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
        TreeMap<Integer, UUID> builders;
        try {
            var saved = server.getDataStorage().readTagFromDisk(legacy, null, 0).getCompoundOrEmpty("data");
            builders = read(saved.getIntArray("playerIds").orElseThrow(), saved.getLongArray("profileIds").orElseThrow());
        } catch (Exception e) {
            LOGGER.error("Could not read who built the AE2 networks of this world from {}. Devices placed before the "
                    + "upgrade no longer have a known builder.", legacy, e);
            return;
        }
        var registry = IPlayerRegistry.getMapping(overworld);
        int restored = 0;
        for (var builder : builders.entrySet()) {
            int id = registry.getPlayerId(builder.getValue());
            if (id != builder.getKey()) {
                LOGGER.error("AE2 gave player {} the number {} instead of {}. Devices placed before the upgrade may "
                        + "count as built by someone else.", builder.getValue(), id, builder.getKey());
                return;
            }
            restored++;
        }
        LOGGER.info("Restored the builders of this world's AE2 networks from before the upgrade: {} players.", restored);
    }

    /** By number, from zero and without gaps, which is how AE2 gives them out. Anything else is not restored at all. */
    static TreeMap<Integer, UUID> read(int[] numbers, long[] profiles) {
        if (numbers.length * 2 != profiles.length) throw new IllegalArgumentException("the two lists do not match");
        var builders = new TreeMap<Integer, UUID>();
        for (int i = 0; i < numbers.length; i++) builders.put(numbers[i], new UUID(profiles[i * 2], profiles[i * 2 + 1]));
        if (builders.size() != numbers.length || !builders.isEmpty()
                && (builders.firstKey() != 0 || builders.lastKey() != builders.size() - 1)) {
            throw new IllegalArgumentException("the numbers are not consecutive");
        }
        return builders;
    }
}
