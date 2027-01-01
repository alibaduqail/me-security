package dev.ae2security.security;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

/** Where a Security Terminal part sits: dimension id, cable-bus position and the side it is attached to. */
public record TerminalLocation(String dimension, BlockPos pos, Direction side) {
    public TerminalLocation {
        Objects.requireNonNull(dimension);
        Objects.requireNonNull(side);
        pos = pos.immutable();
    }

    public CompoundTag write() {
        var tag = new CompoundTag();
        tag.putString("dimension", dimension);
        tag.putInt("x", pos.getX());
        tag.putInt("y", pos.getY());
        tag.putInt("z", pos.getZ());
        tag.putString("side", side.getSerializedName());
        return tag;
    }

    /** Null for an incomplete or unreadable tag: an unknown location, never an error. */
    public static TerminalLocation read(CompoundTag tag) {
        var dimension = tag.getStringOr("dimension", "");
        var side = Direction.byName(tag.getStringOr("side", ""));
        var x = tag.getInt("x");
        var y = tag.getInt("y");
        var z = tag.getInt("z");
        if (dimension.isEmpty() || side == null || x.isEmpty() || y.isEmpty() || z.isEmpty()) return null;
        return new TerminalLocation(dimension, new BlockPos(x.get(), y.get(), z.get()), side);
    }

    @Override
    public String toString() {
        return dimension + " " + pos.toShortString() + " " + side.getSerializedName();
    }
}
