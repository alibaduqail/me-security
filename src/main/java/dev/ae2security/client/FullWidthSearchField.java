package dev.ae2security.client;

import appeng.client.gui.style.Blitter;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.AETextField;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** An AE2 text field that fills AE2's 128px texture past its width, so it can span the player list. */
final class FullWidthSearchField extends AETextField {
    private static final int TEXTURE_SIZE = 128;
    private static final Blitter TEXTURE = Blitter.texture("guis/text_field.png", TEXTURE_SIZE, TEXTURE_SIZE);

    FullWidthSearchField(ScreenStyle style, Font font, int x, int y, int width, int height) {
        super(style, font, x, y, width, height);
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (visible) {
            var area = getTooltipArea();
            int extension = area.getWidth() - TEXTURE_SIZE;
            if (extension > 0) TEXTURE.copy().src(1, isFocused() ? 24 : 0, 1, 12)
                    .dest(area.getX() + 127, area.getY(), extension, 12).blit(graphics);
        }
        super.extractWidgetRenderState(graphics, mouseX, mouseY, partialTick);
    }
}
