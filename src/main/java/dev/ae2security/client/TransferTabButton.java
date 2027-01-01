package dev.ae2security.client;

import appeng.client.gui.Icon;
import appeng.client.gui.widgets.IconButton;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;

/**
 * The left-toolbar tab that opens the ownership transfer popup. AE2's {@link IconButton} only
 * fades its icon in half-size mode, so this draws the full-size button itself to show the
 * disabled state: without a trusted player selected there is nobody to hand ownership to.
 */
final class TransferTabButton extends IconButton {
    TransferTabButton(OnPress onPress) {
        super(onPress);
    }

    @Override
    protected Icon getIcon() {
        return Icon.ARROW_RIGHT;
    }

    @Override
    public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (!visible) return;
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        if (isFocused()) graphics.renderOutline(getX() - 1, getY() - 1, width + 2, height + 2, 0xFFFFFFFF);
        Icon.TOOLBAR_BUTTON_BACKGROUND.getBlitter().dest(getX(), getY()).blit(graphics);
        getIcon().getBlitter().opacity(active ? 1f : 0.35f).dest(getX(), getY()).blit(graphics);
        RenderSystem.enableDepthTest();
    }
}
