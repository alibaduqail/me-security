package dev.ae2security.client;

import appeng.client.InitScreens;
import dev.ae2security.MESecurity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = MESecurity.ID, value = Dist.CLIENT)
public final class ClientSetup {
    private ClientSetup() {}
    @SubscribeEvent public static void screens(RegisterMenuScreensEvent event) {
        event.register(MESecurity.SECURITY_MENU.get(), SecurityScreen::new);
        InitScreens.register(event, MESecurity.EMITTER_MENU.get(), SecurityEmitterScreen::new,
                "/screens/ae2security/security_emitter.json");
    }
}
