package dev.ae2security.network;

import java.util.function.BiConsumer;
import java.util.function.Function;

import net.minecraft.network.FriendlyByteBuf;

/** How a message is written to and read from the wire. */
public record PacketCodec<T>(BiConsumer<FriendlyByteBuf, T> encoder, Function<FriendlyByteBuf, T> decoder) {
    public static <T> PacketCodec<T> of(BiConsumer<FriendlyByteBuf, T> encoder, Function<FriendlyByteBuf, T> decoder) {
        return new PacketCodec<>(encoder, decoder);
    }

    public void encode(FriendlyByteBuf buffer, T message) { encoder.accept(buffer, message); }

    public T decode(FriendlyByteBuf buffer) { return decoder.apply(buffer); }
}
