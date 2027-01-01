package dev.ae2security;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;

/** One match is enough for Mixin unless told otherwise, so a hook naming several methods could lose one unnoticed. */
class MixinRequireTest {
    @Test
    void hooksInSeveralMethodsRequireEveryOne() throws Exception {
        int checked = 0;
        try (var config = new InputStreamReader(getClass().getResourceAsStream("/ae2security.mixins.json"), StandardCharsets.UTF_8)) {
            for (var mixin : JsonParser.parseReader(config).getAsJsonObject().getAsJsonArray("mixins")) {
                var node = new ClassNode();
                try (var stream = getClass().getResourceAsStream("/dev/ae2security/mixin/" + mixin.getAsString() + ".class")) {
                    new ClassReader(stream).accept(node, ClassReader.SKIP_CODE);
                }
                for (var method : node.methods) {
                    if (method.visibleAnnotations == null) continue;
                    for (var annotation : method.visibleAnnotations) {
                        var values = values(annotation);
                        if (!(values.get("method") instanceof List<?> names) || names.size() < 2) continue;
                        assertTrue((int) values.getOrDefault("require", 0) >= names.size(),
                                mixin + " " + method.name + " has to require all of " + names);
                        checked++;
                    }
                }
            }
        }
        assertEquals(4, checked, "hooks that name several methods");
    }

    private static Map<String, Object> values(AnnotationNode annotation) {
        var values = new HashMap<String, Object>();
        for (int i = 0; annotation.values != null && i < annotation.values.size(); i += 2) {
            values.put((String) annotation.values.get(i), annotation.values.get(i + 1));
        }
        return values;
    }
}
