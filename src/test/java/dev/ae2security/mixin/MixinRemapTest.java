package dev.ae2security.mixin;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;

/**
 * Players run Forge 1.20.1 with obfuscated names for Minecraft's own methods, a development environment does not. A
 * hook on an AE2 method that overrides one of those works in every game test and then fails for players, unless it
 * is marked to be remapped.
 */
class MixinRemapTest {
    private static final Set<String> INJECTORS = Set.of("Inject", "Redirect", "WrapOperation", "WrapMethod");
    /** An injection point's target: owner, name and descriptor. */
    private static final Pattern CALL = Pattern.compile("L([^;]+);([^(]+)(\\(.*)");

    @Test
    void hooksOnOverriddenMinecraftMethodsAreRemapped() throws Exception {
        int checked = 0;
        for (var mixin : mixins()) {
            var node = read(mixin);
            var declaration = node.invisibleAnnotations.stream().filter(a -> a.desc.endsWith("/Mixin;")).findFirst().orElseThrow();
            boolean classRemap = (boolean) values(declaration).getOrDefault("remap", true);
            for (var method : node.methods) {
                if (method.visibleAnnotations == null) continue;
                for (var annotation : method.visibleAnnotations) {
                    var name = annotation.desc.substring(annotation.desc.lastIndexOf('/') + 1, annotation.desc.length() - 1);
                    if (!INJECTORS.contains(name)) continue;
                    var values = values(annotation);
                    boolean remap = (boolean) values.getOrDefault("remap", classRemap);
                    for (var target : targets(declaration)) {
                        for (var hooked : strings(values.get("method"))) {
                            if (hooked.startsWith("<init>") || hooked.startsWith("lambda$")) continue;
                            assertEquals(minecraftDeclares(target, hooked), remap, mixin + " hooks " + hooked + " in " + target);
                            checked++;
                        }
                    }
                }
            }
        }
        assertTrue(checked > 40, "only " + checked + " hooks were found");
    }

    /** The same mistake one level down: a hook placed at a call to one of Minecraft's own methods. */
    @Test
    void hooksAtCallsToMinecraftMethodsAreRemapped() throws Exception {
        int checked = 0;
        for (var mixin : mixins()) {
            var node = read(mixin);
            var declaration = node.invisibleAnnotations.stream().filter(a -> a.desc.endsWith("/Mixin;")).findFirst().orElseThrow();
            boolean classRemap = (boolean) values(declaration).getOrDefault("remap", true);
            for (var method : node.methods) {
                if (method.visibleAnnotations == null) continue;
                for (var annotation : method.visibleAnnotations) {
                    var values = values(annotation);
                    var at = values.get("at");
                    if (at == null) continue;
                    boolean hookRemap = (boolean) values.getOrDefault("remap", classRemap);
                    for (var point : at instanceof List<?> points ? points : List.of(at)) {
                        var where = values((AnnotationNode) point);
                        var call = CALL.matcher(String.valueOf(where.get("target")));
                        if (!call.matches() || !call.group(1).startsWith("net/minecraft/")) continue;
                        boolean remap = (boolean) where.getOrDefault("remap", hookRemap);
                        assertEquals(minecraftDeclares(call.group(1).replace('/', '.'), call.group(2), call.group(3)), remap,
                                mixin + " hooks a call to " + where.get("target"));
                        checked++;
                    }
                }
            }
        }
        assertTrue(checked >= 3, "only " + checked + " calls were found");
    }

    /** One match is enough for Mixin unless told otherwise, so a hook naming several methods could lose one unnoticed. */
    @Test
    void hooksInSeveralMethodsRequireEveryOne() throws Exception {
        int checked = 0;
        for (var mixin : mixins()) {
            for (var method : read(mixin).methods) {
                if (method.visibleAnnotations == null) continue;
                for (var annotation : method.visibleAnnotations) {
                    var values = values(annotation);
                    if (!(values.get("method") instanceof List<?> names) || names.size() < 2) continue;
                    assertTrue((int) values.getOrDefault("require", 0) >= names.size(),
                            mixin + "." + method.name + " has to require all of " + names);
                    checked++;
                }
            }
        }
        assertEquals(3, checked, "hooks that name several methods");
    }

    /** Whether Minecraft declares exactly this method. One that Forge added keeps its name everywhere. */
    private static boolean minecraftDeclares(String owner, String name, String descriptor) throws ClassNotFoundException {
        var pending = new ArrayDeque<Class<?>>(List.of(Class.forName(owner, false, MixinRemapTest.class.getClassLoader())));
        while (!pending.isEmpty()) {
            var type = pending.poll();
            for (var declared : type.getDeclaredMethods()) {
                if (declared.getName().equals(name) && Type.getMethodDescriptor(declared).equals(descriptor)) {
                    return type.getName().startsWith("net.minecraft.");
                }
            }
            if (type.getSuperclass() != null) pending.add(type.getSuperclass());
            pending.addAll(List.of(type.getInterfaces()));
        }
        throw new AssertionError(owner + " has no method " + name + descriptor);
    }

    /** Whether Minecraft itself declares a method of this name in the class or anything above it. */
    private static boolean minecraftDeclares(String type, String method) throws ClassNotFoundException {
        for (Class<?> c = Class.forName(type, false, MixinRemapTest.class.getClassLoader()); c != null; c = c.getSuperclass()) {
            var declaring = new ArrayList<Class<?>>(List.of(c.getInterfaces()));
            declaring.add(c);
            for (var candidate : declaring) {
                if (!candidate.getName().startsWith("net.minecraft.")) continue;
                for (var declared : candidate.getDeclaredMethods()) if (declared.getName().equals(method)) return true;
            }
        }
        return false;
    }

    private static List<String> mixins() throws Exception {
        var names = new ArrayList<String>();
        try (var stream = MixinRemapTest.class.getResourceAsStream("/ae2security.mixins.json")) {
            JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject()
                    .getAsJsonArray("mixins").forEach(name -> names.add(name.getAsString()));
        }
        return names;
    }

    private static ClassNode read(String mixin) throws Exception {
        var node = new ClassNode();
        try (var stream = MixinRemapTest.class.getResourceAsStream("/dev/ae2security/mixin/" + mixin + ".class")) {
            new ClassReader(stream).accept(node, ClassReader.SKIP_CODE);
        }
        return node;
    }

    private static Map<String, Object> values(AnnotationNode annotation) {
        var values = new HashMap<String, Object>();
        for (int i = 0; annotation.values != null && i < annotation.values.size(); i += 2) {
            values.put((String) annotation.values.get(i), annotation.values.get(i + 1));
        }
        return values;
    }

    private static List<String> targets(AnnotationNode mixin) {
        return ((List<?>) values(mixin).getOrDefault("value", List.of())).stream().map(type -> ((Type) type).getClassName()).toList();
    }

    private static List<String> strings(Object value) {
        return ((List<?>) value).stream().map(Object::toString).toList();
    }
}
