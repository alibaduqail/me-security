package dev.ae2security.network;

import java.util.UUID;

/** Carries intent only. The current menu and authenticated server player supply the authority. */
public record EditPolicy(int menuId, int requestId, long revision, UUID target, Action action, int permissions,
        String confirmation) {
    public enum Action { TRUST, PERMISSIONS, REMOVE, TRANSFER, TOGGLE_PERMISSION }
    public EditPolicy(int menuId, long revision, UUID target, Action action, int permissions,
            String confirmation) {
        this(menuId, 0, revision, target, action, permissions, confirmation);
    }
    public static final PacketCodec<EditPolicy> CODEC = PacketCodec.of(
            (buffer, edit) -> {
                buffer.writeVarInt(edit.menuId());
                buffer.writeVarInt(edit.requestId());
                buffer.writeLong(edit.revision());
                buffer.writeUUID(edit.target());
                buffer.writeEnum(edit.action());
                buffer.writeByte(edit.permissions());
                buffer.writeUtf(edit.confirmation(), 64);
            }, buffer -> new EditPolicy(buffer.readVarInt(), buffer.readVarInt(), buffer.readLong(), buffer.readUUID(),
                    buffer.readEnum(Action.class), buffer.readUnsignedByte(), buffer.readUtf(64)));
}
