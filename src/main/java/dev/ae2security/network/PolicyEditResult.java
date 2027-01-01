package dev.ae2security.network;


public record PolicyEditResult(int menuId, int requestId, Result result) {
    public enum Result { APPLIED, REFRESH, DENIED, INVALID }
    public static final PacketCodec<PolicyEditResult> CODEC = PacketCodec.of(
            (buffer, result) -> {
                buffer.writeVarInt(result.menuId());
                buffer.writeVarInt(result.requestId());
                buffer.writeEnum(result.result());
            }, buffer -> new PolicyEditResult(buffer.readVarInt(), buffer.readVarInt(),
                    buffer.readEnum(Result.class)));
}
