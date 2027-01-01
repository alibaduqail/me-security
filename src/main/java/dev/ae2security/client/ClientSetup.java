package dev.ae2security.client;

import appeng.api.util.AEColor;
import appeng.init.client.InitScreens;
import dev.ae2security.MESecurity;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = MESecurity.ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientSetup {
    private ClientSetup() {}
    @SubscribeEvent public static void screens(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            MenuScreens.register(MESecurity.SECURITY_MENU.get(), SecurityScreen::new);
            InitScreens.register(MESecurity.EMITTER_MENU.get(), SecurityEmitterScreen::new,
                    "/screens/ae2security/security_emitter.json");
        });
    }
    @SubscribeEvent public static void itemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> AEColor.TRANSPARENT.getVariantByTintIndex(tintIndex),
                MESecurity.TERMINAL_ITEM.get());
    }
}
