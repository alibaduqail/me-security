package dev.ae2security.client;

import appeng.client.gui.Icon;
import appeng.client.gui.widgets.IconButton;

/** The left-toolbar tab that opens and closes the log of denied attempts. */
final class DenialLogTabButton extends IconButton {
    DenialLogTabButton(OnPress onPress) {
        super(onPress);
    }

    @Override
    protected Icon getIcon() {
        return Icon.INVALID;
    }
}
