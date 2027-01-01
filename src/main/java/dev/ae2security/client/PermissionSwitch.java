package dev.ae2security.client;

import java.util.Locale;

import appeng.client.gui.Icon;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.AECheckbox;
import dev.ae2security.security.Permission;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * A permission row: the permission's AE2 icon in a slot, its name, and AE2's check box.
 * The box only shows what the server holds; a click asks for a change instead of flipping
 * locally, so a slow round trip never shows a state the server has not confirmed.
 */
final class PermissionSwitch extends AECheckbox {
    static final int HEIGHT = 18;
    private static final int SWITCH_WIDTH = 14;

    private final ScreenStyle style;
    private final Icon icon;
    private final Runnable onToggle;
    private boolean trusted;

    PermissionSwitch(ScreenStyle style, Icon icon, Component name, int x, int y, int width, Runnable onToggle) {
        super(x, y, width, HEIGHT, style, name);
        this.style = style;
        this.icon = icon;
        this.onToggle = onToggle;
    }

    static String key(Permission permission) {
        return "permission.ae2security." + permission.name().toLowerCase(Locale.ROOT);
    }

    static Icon icon(Permission permission) {
        return switch (permission) {
            case VIEW -> Icon.VIEW_MODE_STORED;
            case INSERT -> Icon.ACCESS_WRITE;
            case EXTRACT -> Icon.ACCESS_READ;
            case CRAFT -> Icon.CRAFT_HAMMER;
            // AE2 15's auto-export icon carries a check mark, which would read as the box being ticked.
            case COLLECT -> Icon.VIEW_MODE_ALL;
            case BUILD -> Icon.PLACEMENT_ITEM;
        };
    }

    /** @param trusted false for a player who holds nothing yet, whose switches are faded but still work */
    void show(boolean on, boolean trusted) {
        setSelected(on);
        this.trusted = trusted;
    }

    @Override
    public void onPress() {
        onToggle.run();
    }

    @Override
    public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int x = getX();
        int y = getY();
        boolean on = isSelected();
        boolean hovered = active && isHoveredOrFocused();

        SecurityGui.iconSlot(graphics, icon, x, y, on ? 1f : 0.4f);

        var font = Minecraft.getInstance().font;
        int textColor = active && trusted ? SecurityGui.color(style, PaletteColor.DEFAULT_TEXT_COLOR)
                : SecurityGui.secondaryColor(style);
        int labelWidth = width - 22 - SWITCH_WIDTH - 4;
        SecurityGui.text(graphics, font, font.plainSubstrByWidth(getMessage().getString(), labelWidth),
                x + 22, y + 5, textColor);

        String image = on ? (hovered ? "switchOnHover" : "switchOn") : (hovered ? "switchOffHover" : "switchOff");
        style.getImage(image).copy().opacity(active && (trusted || hovered) ? 1f : 0.5f)
                .dest(x + width - SWITCH_WIDTH, y + 2).blit(graphics);
    }
}
