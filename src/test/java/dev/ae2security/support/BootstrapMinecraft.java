package dev.ae2security.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.AEKeyTypes;
import appeng.api.stacks.AEKeyTypesInternal;
import appeng.core.AppEng;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraftforge.registries.NewRegistryEvent;
import net.minecraftforge.registries.RegistryBuilder;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ExtensionContext;

/** Fills Minecraft's registries and AE2's key types. Forge 1.20.1 has no unit-test launcher that loads the mods. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@ExtendWith(BootstrapMinecraft.Extension.class)
public @interface BootstrapMinecraft {
    final class Extension implements BeforeAllCallback {
        private static boolean done;

        @Override
        public void beforeAll(ExtensionContext context) throws Exception {
            if (done) return;
            done = true;
            SharedConstants.tryDetectVersion();
            try {
                Bootstrap.bootStrap();
            } catch (ExceptionInInitializerError e) {
                // Forge ends by setting up its network events, which need the mod loader. The registries are filled by then.
                if (!BuiltInRegistries.ITEM.containsKey(new ResourceLocation("diamond"))) throw e;
            }
            var event = new NewRegistryEvent();
            var keyTypes = event.create(new RegistryBuilder<AEKeyType>().setMaxID(127).setName(AppEng.makeId("keytypes")));
            var fill = NewRegistryEvent.class.getDeclaredMethod("fill");
            fill.setAccessible(true);
            fill.invoke(event);
            AEKeyTypesInternal.setRegistry(keyTypes);
            AEKeyTypes.register(AEKeyType.items());
        }
    }
}
