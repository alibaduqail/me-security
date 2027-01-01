package dev.ae2security.security;

import java.util.function.Supplier;

import appeng.api.storage.MEStorage;
import appeng.parts.AEBasePart;

/**
 * What a storage bus mounts from network hardware, for as long as it may. AE2 looks at the faced block again only
 * when that block changes, so the answer given at mount time would outlast a revoked permission, and a bus attached
 * before the network had a Security Terminal would never be asked at all.
 */
public final class MountedStorage implements Supplier<MEStorage> {
    private final AEBasePart bus;
    private final MEStorage storage;
    /** Server tick of the cached answer, or -1 when there is none. */
    private int cachedTick = -1;
    private boolean cachedAllowed;

    public MountedStorage(AEBasePart bus, MEStorage storage) {
        this.bus = bus;
        this.storage = storage;
    }

    /** Null, which AE2 reads as empty and read-only, while the bus may not reach in. */
    @Override
    public MEStorage get() {
        var level = bus.getLevel();
        if (level == null || level.getServer() == null) return null;
        // A network asks its mounts many times per tick. A change may therefore take effect one tick late. Game time
        // would not do: networks go on working while an operator has frozen it.
        int now = level.getServer().getTickCount();
        if (now != cachedTick) {
            cachedAllowed = SecurityAccess.adjacentStorage(bus) == AccessDecision.ALLOW;
            cachedTick = now;
        }
        return cachedAllowed ? storage : null;
    }
}
