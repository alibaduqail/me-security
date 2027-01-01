package dev.ae2security.gametest;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.locks.LockSupport;

import com.google.gson.JsonParser;
import dev.ae2security.MESecurity;
import dev.ae2security.security.AE2wtlibSecurityPatched;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;

/** A hook is only applied, or refused for not matching, once its target class loads. */
@GameTestHolder(MESecurity.ID)
@PrefixGameTestTemplate(false)
public final class HookGameTests {
    private HookGameTests() {}

    /**
     * Runs once every test's structure is placed. The test server ticks as fast as it can, so on a busy machine a
     * fixture's chunks could still be loading when its test expects AE2 to have built the network.
     */
    @BeforeBatch(batch = "defaultBatch")
    public static void loadTestArea(ServerLevel level) {
        var chunks = level.getForcedChunks().toLongArray();
        for (long packed : chunks) {
            var chunk = new ChunkPos(packed);
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) level.getChunk(chunk.x + x, chunk.z + z);
            }
        }
        long deadline = System.nanoTime() + 60_000_000_000L;
        while (!Arrays.stream(chunks).allMatch(packed -> level.isPositionEntityTicking(
                new ChunkPos(packed).getWorldPosition()))) {
            if (System.nanoTime() > deadline) throw new IllegalStateException("The test area's chunks did not load");
            if (!level.getChunkSource().pollTask()) LockSupport.parkNanos(100_000);
        }
    }

    @GameTest(templateNamespace = MESecurity.ID, template = "gametest_empty", timeoutTicks = 20)
    public static void everyHookedClassLoads(GameTestHelper helper) {
        int hooks = 0;
        try (var stream = MESecurity.class.getResourceAsStream("/ae2security.mixins.json")) {
            var config = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            for (var name : config.getAsJsonArray("mixins")) {
                for (var target : targets("/dev/ae2security/mixin/" + name.getAsString() + ".class")) {
                    Class.forName(target, true, MESecurity.class.getClassLoader());
                    hooks++;
                }
            }
        } catch (IOException | ReflectiveOperationException | LinkageError e) {
            throw new AssertionError("A hooked class did not load: " + e, e);
        }
        helper.assertTrue(hooks >= 30, "only " + hooks + " hooked classes were found");
        helper.succeed();
    }

    /** Run with -PwithWireless=true; without AE2 Wireless Terminals there is nothing to patch. */
    @GameTest(templateNamespace = MESecurity.ID, template = "gametest_empty", timeoutTicks = 20)
    public static void wirelessTerminalsArePatchedWhenInstalled(GameTestHelper helper) throws ClassNotFoundException {
        if (ModList.get().isLoaded("ae2wtlib")) {
            for (var target : List.of("magnet_card.MagnetHandler", "CraftingTerminalHandler")) {
                helper.assertTrue(AE2wtlibSecurityPatched.class.isAssignableFrom(
                        Class.forName("de.mari_023.ae2wtlib.wct." + target)), target + " loaded without its patch");
            }
        }
        helper.succeed();
    }

    /** The classes named in a mixin's own annotation. */
    @SuppressWarnings("unchecked")
    private static List<String> targets(String mixin) throws IOException {
        var node = new ClassNode();
        try (var stream = MESecurity.class.getResourceAsStream(mixin)) {
            if (stream == null) throw new IOException("Missing " + mixin);
            new ClassReader(stream).accept(node, ClassReader.SKIP_CODE);
        }
        var targets = new ArrayList<String>();
        for (AnnotationNode annotation : node.invisibleAnnotations) {
            if (!annotation.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;")) continue;
            var values = annotation.values;
            for (int i = 0; i < values.size(); i += 2) {
                if (values.get(i).equals("value")) {
                    for (var type : (List<Type>) values.get(i + 1)) targets.add(type.getClassName());
                }
            }
        }
        return targets;
    }
}
