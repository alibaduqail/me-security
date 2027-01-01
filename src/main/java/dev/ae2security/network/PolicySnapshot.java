package dev.ae2security.network;

import java.util.UUID;

import net.minecraft.network.FriendlyByteBuf;

public record PolicySnapshot(int menuId, UUID owner, String ownerName, long revision, String status,
        long directoryRevision, boolean hasTrusted) {
    public record PlayerEntry(UUID id, String name, boolean trusted, int permissions, boolean online) {}
    public static final PacketCodec<PolicySnapshot> CODEC = PacketCodec.of(
            PolicySnapshot::write, PolicySnapshot::read);

    private static void write(FriendlyByteBuf buffer, PolicySnapshot snapshot) {
        buffer.writeVarInt(snapshot.menuId());
        buffer.writeUUID(snapshot.owner());
        buffer.writeUtf(snapshot.ownerName(), 64);
        buffer.writeLong(snapshot.revision());
        buffer.writeUtf(snapshot.status(), 64);
        buffer.writeLong(snapshot.directoryRevision());
        buffer.writeBoolean(snapshot.hasTrusted());
    }

    private static PolicySnapshot read(FriendlyByteBuf buffer) {
        int menuId = buffer.readVarInt();
        UUID owner = buffer.readUUID();
        String name = buffer.readUtf(64);
        long revision = buffer.readLong();
        String status = buffer.readUtf(64);
        return new PolicySnapshot(menuId, owner, name, revision, status, buffer.readLong(), buffer.readBoolean());
    }
}
