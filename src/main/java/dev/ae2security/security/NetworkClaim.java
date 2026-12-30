package dev.ae2security.security;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import appeng.api.implementations.parts.ICablePart;
import appeng.api.networking.IGrid;
import appeng.parts.misc.ToggleBusPart;
import appeng.parts.networking.QuartzFiberPart;

/**
 * Who may take over an unprotected network, by securing it or by joining it to a protected one. Anyone can add a
 * cable to an unprotected network, so having built some of it proves nothing: a claim needs more of its devices
 * than any other player has. Cables only count when the network has nothing else.
 */
final class NetworkClaim {
    private NetworkClaim() {}

    /**
     * Walks whole grids. That is acceptable because it only runs when a terminal is placed on a network or a
     * protected network is joined to an unprotected one.
     */
    static boolean builtMost(Set<IGrid> grids, Set<UUID> claimants) {
        var devices = new HashMap<UUID, Integer>();
        var wiring = new HashMap<UUID, Integer>();
        for (var grid : grids) {
            for (var node : grid.getNodes()) {
                var builder = node.getOwningPlayerProfileId();
                if (builder != null) (isWiring(node.getOwner()) ? wiring : devices).merge(builder, 1, Integer::sum);
            }
        }
        return leads(devices.isEmpty() ? wiring : devices, claimants);
    }

    /**
     * True if the claimants together built more than any other single player. A network nobody is recorded as
     * having built (machine-placed hardware, very old worlds) is open to everyone.
     */
    static boolean leads(Map<UUID, Integer> built, Set<UUID> claimants) {
        int own = 0;
        int rival = 0;
        for (var entry : built.entrySet()) {
            if (claimants.contains(entry.getKey())) own += entry.getValue();
            else rival = Math.max(rival, entry.getValue());
        }
        return built.isEmpty() || own > rival;
    }

    /** Parts that only connect others. They are cheap enough to outnumber a real base with. */
    private static boolean isWiring(Object part) {
        return part instanceof ICablePart || part instanceof QuartzFiberPart || part instanceof ToggleBusPart;
    }
}
