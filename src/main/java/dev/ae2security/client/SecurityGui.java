package dev.ae2security.client;

import appeng.client.gui.Icon;
import appeng.client.gui.style.Blitter;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.style.WidgetStyle;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FastColor;

/** Drawing helpers that build the Security screen from AE2's own textures, icons and palette. */
final class SecurityGui {
    private SecurityGui() {
    }

    static int color(ScreenStyle style, PaletteColor color) {
        return style.getColor(color).toARGB();
    }

    /**
     * For lines that matter less than the ones beside them. AE2's muted color is barely readable on its own frame,
     * so this is halfway between it and the text color, which also suits resource packs that change both.
     */
    static int secondaryColor(ScreenStyle style) {
        return FastColor.ARGB32.lerp(0.5f, color(style, PaletteColor.DEFAULT_TEXT_COLOR),
                color(style, PaletteColor.MUTED_TEXT_COLOR));
    }

    /** A widget box from the style, relative to the top-left corner of a frame of the given size. */
    static Rect2i box(ScreenStyle style, String id, int frameWidth, int frameHeight) {
        WidgetStyle widget = style.getWidget(id);
        var origin = widget.resolve(new Rect2i(0, 0, frameWidth, frameHeight));
        return new Rect2i(origin.getX(), origin.getY(), widget.getWidth(), widget.getHeight());
    }

    /**
     * Stretches an AE2 texture region to any size, keeping its edges: the corners are copied,
     * the edges and center stretched. Edges must be uniform along their length.
     */
    static void nineSlice(GuiGraphics graphics, Blitter source, int left, int top, int right, int bottom,
            int x, int y, int width, int height) {
        int sx = source.getSrcX();
        int sy = source.getSrcY();
        int sw = source.getSrcWidth();
        int sh = source.getSrcHeight();
        int[] srcX = {sx, sx + left, sx + sw - right};
        int[] srcW = {left, sw - left - right, right};
        int[] dstX = {x, x + left, x + width - right};
        int[] dstW = {left, width - left - right, right};
        int[] srcY = {sy, sy + top, sy + sh - bottom};
        int[] srcH = {top, sh - top - bottom, bottom};
        int[] dstY = {y, y + top, y + height - bottom};
        int[] dstH = {top, height - top - bottom, bottom};
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                if (dstW[col] <= 0 || dstH[row] <= 0 || srcW[col] <= 0 || srcH[row] <= 0) continue;
                source.copy()
                        .src(srcX[col], srcY[row], srcW[col], srcH[row])
                        .dest(dstX[col], dstY[row], dstW[col], dstH[row])
                        .blit(graphics);
            }
        }
    }

    /** AE2's inset well (the CPU list track): dark top and left edges, light bottom and right ones. */
    static void well(GuiGraphics graphics, ScreenStyle style, int x, int y, int width, int height) {
        nineSlice(graphics, style.getImage("well"), 1, 1, 1, 1, x, y, width, height);
    }

    /** An 18px AE2 slot with an icon in it, faded when the icon stands for something not granted. */
    static void iconSlot(GuiGraphics graphics, Icon icon, int x, int y, float iconOpacity) {
        Icon.SLOT_BACKGROUND.getBlitter().dest(x, y).blit(graphics);
        icon.getBlitter().opacity(iconOpacity).dest(x + 1, y + 1).blit(graphics);
    }

    /** An AE2 icon recolored to a palette color, so a white toolbar glyph can sit inline with text. */
    static void tintedIcon(GuiGraphics graphics, Icon icon, int x, int y, int argb) {
        icon.getBlitter().colorRgb(argb & 0xFFFFFF).dest(x, y).blit(graphics);
    }

    /** The body of a list row or tab, outlined while hovered so that never reads as a selection. */
    static void row(GuiGraphics graphics, ScreenStyle style, AbstractWidget widget, boolean selected) {
        var body = style.getImage("row").copy();
        // AE2 tints the chosen entry of its CPU list the same way.
        if (selected) body.colorRgb(color(style, PaletteColor.SELECTION_COLOR));
        nineSlice(graphics, body, 1, 1, 1, 1,
                widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight());
        if (!selected && widget.active && widget.isHoveredOrFocused()) {
            graphics.renderOutline(widget.getX() + 1, widget.getY() + 1, widget.getWidth() - 2, widget.getHeight() - 2,
                    color(style, PaletteColor.SELECTION_COLOR));
        }
    }

    /**
     * A warning for a network that is not normally protected, right-aligned to {@code right}:
     * an open lock once disconnected (a verified detached network is public), and AE2's red
     * "invalid" sign for a conflict. A protected network, the normal state, shows nothing.
     */
    static void networkWarning(GuiGraphics graphics, ScreenStyle style, Font font, String status, int right, int y) {
        if (status.equals("protected")) return;
        var label = Component.translatable("screen.ae2security." + status);
        int argb = color(style, PaletteColor.ERROR);
        int textX = right - font.width(label);
        text(graphics, font, label, textX, y, argb);
        if (status.equals("disconnected")) {
            tintedIcon(graphics, Icon.UNLOCKED, textX - 15, y - 4, argb);
        } else {
            Icon.INVALID.getBlitter().dest(textX - 17, y - 4).blit(graphics);
        }
    }

    /** Text without a drop shadow, like every AE2 label. */
    static void text(GuiGraphics graphics, Font font, Component text, int x, int y, int argb) {
        graphics.drawString(font, text, x, y, argb, false);
    }

    static void text(GuiGraphics graphics, Font font, String text, int x, int y, int argb) {
        graphics.drawString(font, text, x, y, argb, false);
    }

    static void centeredText(GuiGraphics graphics, Font font, Component text, int centerX, int y, int argb) {
        graphics.drawString(font, text, centerX - font.width(text) / 2, y, argb, false);
    }

    /** A short message centered in a box, such as the empty player list. */
    static void centeredIn(GuiGraphics graphics, ScreenStyle style, Font font, Rect2i box, Component message) {
        int centerX = box.getX() + box.getWidth() / 2;
        int height = font.split(message, box.getWidth() - 8).size() * font.lineHeight;
        int y = box.getY() + (box.getHeight() - height) / 2;
        wrappedCentered(graphics, font, message, centerX, y, box.getWidth() - 8,
                color(style, PaletteColor.DEFAULT_TEXT_COLOR));
    }

    /** Word-wrapped, centered lines; returns the y below the last line. */
    static int wrappedCentered(GuiGraphics graphics, Font font, Component text, int centerX, int y, int width,
            int argb) {
        for (var line : font.split(text, width)) {
            graphics.drawString(font, line, centerX - font.width(line) / 2, y, argb, false);
            y += font.lineHeight;
        }
        return y;
    }
}
