package dev.ae2security.gametest;

import java.util.function.Consumer;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Saves things to a tag and loads them from one, as the world does. */
final class TestNbt {
    private TestNbt() {}

    static CompoundTag save(ServerLevel level, Consumer<ValueOutput> saver) {
        var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        saver.accept(output);
        return output.buildResult();
    }

    static ValueInput input(ServerLevel level, CompoundTag tag) {
        return TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag);
    }
}
