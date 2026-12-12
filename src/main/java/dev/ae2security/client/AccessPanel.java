package dev.ae2security.client;

import appeng.client.gui.Icon;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import dev.ae2security.network.PolicyEditResult;
import dev.ae2security.network.PolicySnapshot;
import dev.ae2security.security.Permission;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;

/** Keep the edit target above the controls even when trust reorders the list. */
final class AccessPanel {
    static final int BUTTON_HEIGHT = 18;
    /** An 18px slot row plus a 2px gap. */
    private static final int ROW_PITCH = 20;
    private static final int NAME_HEIGHT = 15;
    private static final int TRUST_GAP = 2;
    private static final int STATUS_GAP = 3;
    private final ScreenStyle style;
    private final Font font;
    private final Rect2i box;

    AccessPanel(ScreenStyle style, Font font, Rect2i box) {
        this.style = style;
        this.font = font;
        this.box = box;
    }

    int left() {
        return box.getX();
    }

    int width() {
        return box.getWidth();
    }

    int permissionY(int row) {
        return box.getY() + NAME_HEIGHT + row * ROW_PITCH;
    }

    int trustY() {
        return permissionY(Permission.editable().size()) + TRUST_GAP;
    }

    private int statusY() {
        return trustY() + BUTTON_HEIGHT + STATUS_GAP;
    }

    /**
     * Draws the column's text, relative to the frame.
     *
     * @param editStatus the last edit result, or null
     * @param statusOwnedByPopup whether the transfer popup is open and shows the status itself
     */
    void draw(GuiGraphics graphics, PolicySnapshot.PlayerEntry selected, boolean hasRows,
            PolicyEditResult.Result editStatus, boolean statusOwnedByPopup) {
        int text = SecurityGui.color(style, PaletteColor.DEFAULT_TEXT_COLOR);
        int muted = SecurityGui.color(style, PaletteColor.MUTED_TEXT_COLOR);
        int x = box.getX();
        int y = box.getY();
        int width = box.getWidth();
        int centerX = x + width / 2;

        if (selected != null) {
            SecurityGui.text(graphics, font, font.plainSubstrByWidth(selected.name(), width), x, y + 2, text);
        }
        if (selected == null) {
            int top = y + box.getHeight() / 2 - (hasRows ? 17 : 9);
            SecurityGui.iconSlot(graphics, Icon.LOCKED, centerX - 9, top, 1f);
            if (hasRows) SecurityGui.centeredText(graphics, font, Component.translatable("screen.ae2security.select"),
                    centerX, top + 24, text);
        } else if (!selected.trusted()) {
            // Centered in the space the permission switches take for a trusted player.
            var hint = Component.translatable("screen.ae2security.untrusted_hint");
            int top = permissionY(0);
            int space = trustY() - top;
            int lines = font.split(hint, width - 4).size();
            SecurityGui.wrappedCentered(graphics, font, hint, centerX,
                    top + (space - lines * font.lineHeight) / 2, width - 4, muted);
        }

        // A saved change shows itself in the switches and the list, so only failures get a line.
        var failure = SecurityScreenText.editFailureKey(editStatus);
        if (!statusOwnedByPopup && failure != null) {
            int error = SecurityGui.color(style, PaletteColor.ERROR);
            var lines = font.split(Component.translatable(failure), width);
            for (int i = 0; i < Math.min(2, lines.size()); i++) {
                graphics.drawString(font, lines.get(i), x, statusY() + i * font.lineHeight, error, false);
            }
        }
    }
}
