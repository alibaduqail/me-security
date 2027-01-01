package dev.ae2security.client;

import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import dev.ae2security.network.PolicySnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** One player in the list: face, whether they are online, name, and what they may do. */
final class PlayerRowButton extends Button {
    static final int HEIGHT = 20;
    private static final int TEXT_LEFT = 22;
    private static final int ONLINE = 0xFF5FE08A;

    private final ScreenStyle style;
    private PolicySnapshot.PlayerEntry player;
    private boolean selected;

    PlayerRowButton(ScreenStyle style, int x, int y, int width, OnPress onPress) {
        super(x, y, width, HEIGHT, Component.empty(), onPress, DEFAULT_NARRATION);
        this.style = style;
    }

    void show(PolicySnapshot.PlayerEntry player, boolean selected) {
        this.player = player;
        this.selected = selected;
        setMessage(Component.literal(player.name()));
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (player == null) return;
        int x = getX();
        int y = getY();
        var font = Minecraft.getInstance().font;
        int color = SecurityGui.color(style, PaletteColor.DEFAULT_TEXT_COLOR);
        SecurityGui.row(graphics, style, this, selected);
        PlayerFaces.draw(graphics, player.id(), x + 2, y + 1, 16);
        graphics.fill(x + 14, y + 13, x + 19, y + 18, color);
        graphics.fill(x + 15, y + 14, x + 18, y + 17,
                player.online() ? ONLINE : SecurityGui.color(style, PaletteColor.MUTED_TEXT_COLOR));

        // Names are at most 16 characters, so the widest still fits; clip defensively anyway.
        int space = width - TEXT_LEFT - 2;
        SecurityGui.text(graphics, font, font.plainSubstrByWidth(player.name(), space), x + TEXT_LEFT, y + 1, color);
        var access = SecurityScreenText.accessSummary(player, space, font::width);
        SecurityGui.text(graphics, font, font.plainSubstrByWidth(access.getString(), space), x + TEXT_LEFT, y + 10,
                player.trusted() && !selected ? SecurityGui.color(style, PaletteColor.TEXTFIELD_TEXT)
                        : selected ? SecurityGui.secondaryColor(style)
                        : SecurityGui.color(style, PaletteColor.TEXTFIELD_PLACEHOLDER));
    }
}
