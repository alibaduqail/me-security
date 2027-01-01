package dev.ae2security.integration;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.google.gson.JsonParser;
import net.neoforged.fml.ModList;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

/**
 * Every hook is a protection, so a hook that is missing is a hole nobody would notice. Mixins only apply when
 * their target is first loaded; this loads every target and checks that each one really carries the hook.
 */
class MixinApplicationTest {
    private static final String PACKAGE = "dev.ae2security.mixin.";
    private static final boolean WIRELESS = ModList.get().isLoaded("ae2wtlib");

    private static List<String> mixins() throws IOException {
        var names = new ArrayList<String>();
        try (var reader = new InputStreamReader(open("ae2security.mixins.json"))) {
            var config = JsonParser.parseReader(reader).getAsJsonObject();
            assertTrue(config.get("required").getAsBoolean());
            assertEquals(1, config.getAsJsonObject("injectors").get("defaultRequire").getAsInt(),
                    "an injection that finds nothing to hook must stop the game");
            config.getAsJsonArray("mixins").forEach(name -> names.add(name.getAsString()));
        }
        if (WIRELESS) names.addAll(List.of("AE2wtlibMagnetHandlerMixin", "AE2wtlibCraftingTerminalHandlerMixin"));
        return names;
    }

    private static java.io.InputStream open(String path) {
        var stream = MixinApplicationTest.class.getClassLoader().getResourceAsStream(path);
        assertNotNull(stream, path);
        return stream;
    }

    @Test void everyMixinIsListed() throws Exception {
        assertEquals(WIRELESS ? 33 : 31, mixins().size());
    }

    @TestFactory List<DynamicTest> everyHookIsInItsTarget() throws Exception {
        var tests = new ArrayList<DynamicTest>();
        for (var name : mixins()) {
            for (var target : targets(name)) {
                tests.add(DynamicTest.dynamicTest(name + " in " + target, () -> assertApplied(PACKAGE + name, target)));
            }
        }
        return tests;
    }

    private static void assertApplied(String mixin, String target) throws Exception {
        // Fails right here when an injection point no longer exists.
        var type = Class.forName(target, false, MixinApplicationTest.class.getClassLoader());
        var merged = Arrays.stream(type.getDeclaredMethods()).anyMatch(method -> {
            var mark = method.getAnnotation(MixinMerged.class);
            return mark != null && mark.mixin().equals(mixin);
        });
        assertTrue(merged, "nothing of " + mixin + " is in " + target);
    }

    private static List<String> targets(String mixin) throws IOException {
        var node = new ClassNode(Opcodes.ASM9);
        try (var stream = open((PACKAGE + mixin).replace('.', '/') + ".class")) {
            new ClassReader(stream).accept(node, ClassReader.SKIP_CODE);
        }
        var targets = new ArrayList<String>();
        for (var annotation : node.invisibleAnnotations) {
            if (!annotation.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;")) continue;
            for (int i = 0; i < annotation.values.size(); i += 2) {
                if (!(annotation.values.get(i + 1) instanceof List<?> values)) continue;
                for (var value : values) {
                    if (value instanceof Type type) targets.add(type.getClassName());
                    else if (annotation.values.get(i).equals("targets")) targets.add((String) value);
                }
            }
        }
        assertFalse(targets.isEmpty(), mixin + " has no target");
        return targets;
    }
}
