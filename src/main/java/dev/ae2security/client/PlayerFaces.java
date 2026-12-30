package dev.ae2security.client;

import java.util.Optional;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.level.block.entity.SkullBlockEntity;

/** Player faces, found the way Minecraft finds them for the tab list and, for offline players, for player heads. */
final class PlayerFaces {
    private PlayerFaces() {}

    static void draw(GuiGraphics graphics, UUID player, int x, int y, int size) {
        PlayerFaceRenderer.draw(graphics, skin(player), x, y, size);
    }

    /** A default skin until the real one has loaded, or for good when there is none. Safe to ask every frame. */
    private static PlayerSkin skin(UUID player) {
        var minecraft = Minecraft.getInstance();
        var connection = minecraft.getConnection();
        var listed = connection == null ? null : connection.getPlayerInfo(player);
        if (listed != null) return listed.getSkin();
        return SkullBlockEntity.fetchGameProfile(player).getNow(Optional.empty())
                .map(minecraft.getSkinManager()::getInsecureSkin)
                .orElseGet(() -> DefaultPlayerSkin.get(player));
    }
}
