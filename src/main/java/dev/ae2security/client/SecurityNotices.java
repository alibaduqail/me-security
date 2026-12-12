package dev.ae2security.client;

import dev.ae2security.MESecurity;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** Keep the vanilla action bar unless a menu covers it or the notice won't fit. */
@EventBusSubscriber(modid = MESecurity.ID, value = Dist.CLIENT)
public final class SecurityNotices {
    private static Component notice;
    private static long expires;

    private SecurityNotices() {}

    @SubscribeEvent
    public static void receive(ClientChatReceivedEvent.System event) {
        if (!event.isOverlay() || !(event.getMessage().getContents() instanceof TranslatableContents text)
                || !text.getKey().startsWith("message.ae2security.")) return;

        var client = Minecraft.getInstance();
        notice = null;
        if (!(client.screen instanceof AbstractContainerScreen<?>)
                && client.font.width(event.getMessage()) <= client.getWindow().getGuiScaledWidth() - 16) return;
        notice = event.getMessage();
        expires = Util.getMillis() + 3000;
        event.setCanceled(true);
        client.getNarrator().say(notice);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        notice = null;
    }

    @SubscribeEvent
    public static void menu(ScreenEvent.Render.Post event) {
        if (event.getScreen() instanceof AbstractContainerScreen<?>) draw(event.getGuiGraphics(), true);
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post event) {
        if (Minecraft.getInstance().screen == null) draw(event.getGuiGraphics(), false);
    }

    private static void draw(GuiGraphics graphics, boolean menu) {
        if (notice == null) return;
        if (Util.getMillis() >= expires) {
            notice = null;
            return;
        }
        var font = Minecraft.getInstance().font;
        var lines = font.split(notice, graphics.guiWidth() - 16);
        int center = graphics.guiWidth() / 2;
        int halfWidth = lines.stream().mapToInt(font::width).max().orElse(0) / 2 + 5;
        int height = lines.size() * font.lineHeight;
        int y = menu ? 6 : graphics.guiHeight() - 62 - height;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 500);
        graphics.fill(center - halfWidth, y - 3, center + halfWidth, y + height + 2, 0xE0101018);
        for (var line : lines) {
            graphics.drawString(font, line, center - font.width(line) / 2, y, 0xFFFFFFFF);
            y += font.lineHeight;
        }
        graphics.pose().popPose();
    }
}
