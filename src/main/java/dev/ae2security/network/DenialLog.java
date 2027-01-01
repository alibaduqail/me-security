package dev.ae2security.network;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import dev.ae2security.security.Permission;
import dev.ae2security.security.SecuritySavedData;

/** The strangers recently denied on this terminal's network, newest first. Sent to its owner's open screen. */
public record DenialLog(int menuId, List<Entry> entries) {
    /** @param ageMillis how long ago the last attempt was, so the two clocks never have to agree */
    public record Entry(UUID player, String name, Permission permission, int count, long ageMillis) {}

    public static final PacketCodec<DenialLog> CODEC = PacketCodec.of(
            (buffer, log) -> {
                buffer.writeVarInt(log.menuId());
                buffer.writeVarInt(log.entries().size());
                for (var entry : log.entries()) {
                    buffer.writeUUID(entry.player());
                    buffer.writeUtf(entry.name(), 64);
                    buffer.writeEnum(entry.permission());
                    buffer.writeVarInt(entry.count());
                    buffer.writeVarLong(entry.ageMillis());
                }
            }, buffer -> {
                int menuId = buffer.readVarInt();
                int count = buffer.readVarInt();
                if (count < 0 || count > SecuritySavedData.MAX_DENIALS)
                    throw new IllegalArgumentException("Invalid denial log");
                var entries = new ArrayList<Entry>(count);
                for (int i = 0; i < count; i++) entries.add(new Entry(buffer.readUUID(), buffer.readUtf(64),
                        buffer.readEnum(Permission.class), buffer.readVarInt(), buffer.readVarLong()));
                return new DenialLog(menuId, entries);
            });

    public DenialLog { entries = List.copyOf(entries); }
}
