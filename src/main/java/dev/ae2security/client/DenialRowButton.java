package dev.ae2security.client;

import java.util.function.Consumer;

import appeng.client.gui.style.Blitter;
import appeng.util.Icon;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import dev.ae2security.network.DenialLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/** One denied attempt: who tried what, how often and how long ago. */
final class DenialRowButton extends Button {
    private static final int GAP = 6;
    private final ScreenStyle style;
    /** The line under the player list, which opens the log and so wears its sign instead of a face. */
    private final boolean summary;
    private DenialLog.Entry entry;
    private long age;

    DenialRowButton(ScreenStyle style, int x, int y, int width, int height, boolean summary,
            Consumer<DenialLog.Entry> onPress) {
        super(x, y, width, height, Component.empty(), button -> onPress.accept(((DenialRowButton) button).entry),
                DEFAULT_NARRATION);
        this.style = style;
        this.summary = summary;
    }

    /** @param entry null in the summary line when nobody has been denied */
    void show(DenialLog.Entry entry) {
        if (entry == this.entry && !getMessage().getString().isEmpty()) return;
        this.entry = entry;
        setMessage(entry == null ? Component.translatable("screen.ae2security.denials.empty")
                : SecurityScreenText.denial(entry));
        setTooltip(Tooltip.create(entry == null ? getMessage() : Component.empty().append(getMessage()).append("\n")
                .append(Component.translatable(summary ? "screen.ae2security.denials.open"
                        : "screen.ae2security.denials.select"))));
    }

    void setAge(long age) {
        this.age = age;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        SecurityGui.row(graphics, style, this, false);
        int x = getX();
        int y = getY();
        int textY = y + (height - 9) / 2;
        var font = Minecraft.getInstance().font;
        int color = SecurityGui.color(style, PaletteColor.DEFAULT_TEXT_COLOR);
        if (summary) Blitter.icon(Icon.INVALID).dest(x + 2, y + (height - 17) / 2).blit(graphics);
        else PlayerFaces.draw(graphics, entry.player(), x + 2, y + 1, 16);
        int right = x + width - 5;
        if (entry != null) {
            var when = SecurityScreenText.age(age).copy().append(summary ? "  >" : "");
            right -= font.width(when);
            SecurityGui.text(graphics, font, when, right, textY, color);
        }
        SecurityGui.text(graphics, font, font.plainSubstrByWidth(getMessage().getString(), right - GAP - x - 22),
                x + 22, textY, color);
    }
}
