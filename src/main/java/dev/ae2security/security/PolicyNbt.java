package dev.ae2security.security;

import java.util.HashMap;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

public final class PolicyNbt {
    private PolicyNbt() {}

    public static CompoundTag write(SecurityPolicy policy) {
        var tag = new CompoundTag();
        tag.store("owner", UUIDUtil.CODEC, policy.owner());
        tag.putLong("revision", policy.revision());
        var entries = new ListTag();
        policy.trusted().entrySet().stream().sorted(java.util.Map.Entry.comparingByKey()).forEach(entry -> {
            var row = new CompoundTag();
            row.store("player", UUIDUtil.CODEC, entry.getKey());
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
        var owner = tag.read("owner", UUIDUtil.CODEC)
                .orElseThrow(() -> new IllegalArgumentException("Security policy has no owner"));
        var entries = new HashMap<UUID, Integer>();
        SecuritySavedData.strictList(tag, "trusted", CompoundTag.class).forEach(row -> {
            var player = row.read("player", UUIDUtil.CODEC)
                    .orElseThrow(() -> new IllegalArgumentException("Trusted entry has no UUID"));
            int permissions = row.getIntOr("permissions", 0);
            if (craftImpliesCollect && Permission.CRAFT.in(permissions)) permissions |= Permission.COLLECT.bit();
            entries.put(player, permissions);
        });
        return new SecurityPolicy(owner, entries, tag.getLongOr("revision", 0));
    }
}
