package dev.ae2security.gametest;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import dev.ae2security.MESecurity;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.registries.RegisterEvent;

/** Registers every {@link GameTest} method. Nothing is registered outside a development environment. */
public final class GameTests {
    private static final List<Class<?>> HOLDERS = List.of(
            AccessGameTests.class, AddonHardwareGameTests.class, AdminCommandGameTests.class, AlarmGameTests.class,
            ClaimGameTests.class, CloseOnLossGameTests.class, CollectGameTests.class, FakePlayerPlacementGameTests.class,
            FootprintGameTests.class, GridServiceGameTests.class, HardwareGameTests.class, PlacementGameTests.class,
            PolicyGameTests.class, SecurityGameTests.class, TerminalCopyGameTests.class, TooltipGameTests.class);
    /** One empty block. The tests build what they need around it. */
    private static final Identifier STRUCTURE = Identifier.withDefaultNamespace("bastion/mobs/empty");
    /** Room around the structure that belongs to the test, so that no two tests touch. */
    private static final int PADDING = 8;

    private GameTests() {}

    public static void register(IEventBus bus) {
        if (!GameTestHooks.isGametestEnabled()) return;
        var tests = find();
        bus.addListener((RegisterEvent event) -> event.register(Registries.TEST_FUNCTION, registry ->
                tests.forEach((id, method) -> registry.register(id, runner(method)))));
        bus.addListener((RegisterGameTestsEvent event) -> {
            var environment = event.registerEnvironment(MESecurity.id("default"));
            tests.forEach((id, method) -> event.registerTest(id, new FunctionGameTestInstance(
                    ResourceKey.create(Registries.TEST_FUNCTION, id), data(environment, method))));
        });
    }

    private static Map<Identifier, Method> find() {
        var tests = new LinkedHashMap<Identifier, Method>();
        for (var holder : HOLDERS) {
            for (var method : holder.getDeclaredMethods()) {
                if (!method.isAnnotationPresent(GameTest.class)) continue;
                var id = MESecurity.id(snakeCase(holder.getSimpleName().replace("GameTests", "")) + "/"
                        + snakeCase(method.getName()));
                if (tests.put(id, method) != null) throw new IllegalStateException("Duplicate game test " + id);
            }
        }
        return tests;
    }

    private static String snakeCase(String name) {
        return name.replaceAll("(?<=[a-z0-9])(?=[A-Z])", "_").toLowerCase(Locale.ROOT);
    }

    private static TestData<Holder<TestEnvironmentDefinition<?>>> data(Holder<TestEnvironmentDefinition<?>> environment,
            Method method) {
        return new TestData<>(environment, STRUCTURE, method.getAnnotation(GameTest.class).timeoutTicks(), 0, true,
                Rotation.NONE, false, 1, 1, true, PADDING);
    }

    private static Consumer<GameTestHelper> runner(Method method) {
        java.lang.invoke.MethodHandle test;
        try {
            test = MethodHandles.lookup().unreflect(method);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        return helper -> {
            clearSurroundings(helper);
            try {
                test.invokeExact(helper);
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Throwable e) {
                throw new IllegalStateException(e);
            }
        };
    }

    /**
     * The framework walls the one-block structure in with barriers and keeps only its own chunk loaded. The tests
     * build outside of it, so the walls go and every chunk a test can reach stays loaded.
     */
    private static void clearSurroundings(GameTestHelper helper) {
        helper.testInfo.getTestInstanceBlockEntity().removeBarriers();
        var bounds = helper.getBoundsWithPadding();
        for (int x = SectionPos.posToSectionCoord(bounds.minX); x <= SectionPos.posToSectionCoord(bounds.maxX); x++) {
            for (int z = SectionPos.posToSectionCoord(bounds.minZ); z <= SectionPos.posToSectionCoord(bounds.maxZ); z++) {
                helper.getLevel().setChunkForced(x, z, true);
                helper.getLevel().getChunk(x, z);
            }
        }
    }
}
