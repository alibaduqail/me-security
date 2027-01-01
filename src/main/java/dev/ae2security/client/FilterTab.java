package dev.ae2security.client;

import java.util.Locale;

import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import dev.ae2security.network.PlayerFilter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** One of the tabs above the player list that choose who it shows. */
final class FilterTab extends Button {
    private final ScreenStyle style;
    final PlayerFilter filter;
    private boolean selected;

    FilterTab(ScreenStyle style, PlayerFilter filter, int x, int y, int width, int height, OnPress onPress) {
        super(x, y, width, height, Component.translatable("screen.ae2security.filter."
                + filter.name().toLowerCase(Locale.ROOT)), onPress, DEFAULT_NARRATION);
        this.style = style;
        this.filter = filter;
    }

    void show(boolean selected) {
        this.selected = selected;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        SecurityGui.row(graphics, style, this, selected);
        var font = Minecraft.getInstance().font;
        var label = font.plainSubstrByWidth(getMessage().getString(), width - 4);
        SecurityGui.text(graphics, font, label, getX() + (width - font.width(label)) / 2, getY() + 2,
                SecurityGui.color(style, PaletteColor.DEFAULT_TEXT_COLOR));
    }
}
