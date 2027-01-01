package dev.ae2security.security;

import java.util.HashMap;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

public final class PolicyNbt {
    private PolicyNbt() {}

    public static CompoundTag write(SecurityPolicy policy) {
        var tag = new CompoundTag();
        tag.putUUID("owner", policy.owner());
        tag.putLong("revision", policy.revision());
        var entries = new ListTag();
        policy.trusted().entrySet().stream().sorted(java.util.Map.Entry.comparingByKey()).forEach(entry -> {
            var row = new CompoundTag();
            row.putUUID("player", entry.getKey());
            row.putInt("permissions", entry.getValue());
            entries.add(row);
        });
        tag.put("trusted", entries);
        return tag;
    }

    public static SecurityPolicy read(CompoundTag tag) {
        return read(tag, false);
    }

    /**
     * @param craftImpliesCollect true for development data (saved-data formats 2 and 3) in which collecting
     *        crafted output was part of Craft, so those entries keep that behavior
     */
    public static SecurityPolicy read(CompoundTag tag, boolean craftImpliesCollect) {
        if (!tag.hasUUID("owner")) throw new IllegalArgumentException("Security policy has no owner");
        var entries = new HashMap<UUID, Integer>();
        for (var element : SecuritySavedData.strictList(tag, "trusted", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) element;
            if (!row.hasUUID("player")) throw new IllegalArgumentException("Trusted entry has no UUID");
            int permissions = row.getInt("permissions");
            if (craftImpliesCollect && Permission.CRAFT.in(permissions)) permissions |= Permission.COLLECT.bit();
            entries.put(row.getUUID("player"), permissions);
        }
        return new SecurityPolicy(tag.getUUID("owner"), entries, tag.getLong("revision"));
    }
}
