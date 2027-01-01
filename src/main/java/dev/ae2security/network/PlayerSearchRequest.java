package dev.ae2security.network;


public record PlayerSearchRequest(int menuId, int sequence, String query, int page, PlayerFilter filter) {
    public static final PacketCodec<PlayerSearchRequest> CODEC = PacketCodec.of(
            (buffer, request) -> {
                buffer.writeVarInt(request.menuId());
                buffer.writeVarInt(request.sequence());
                buffer.writeUtf(request.query(), 64);
                buffer.writeVarInt(request.page());
                buffer.writeEnum(request.filter());
            }, buffer -> new PlayerSearchRequest(buffer.readVarInt(), buffer.readVarInt(),
                    buffer.readUtf(64), buffer.readVarInt(), buffer.readEnum(PlayerFilter.class)));
}
