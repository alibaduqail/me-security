package dev.ae2security.client;

import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.component.ResolvableProfile;

/** Player faces, found the way Minecraft finds them for the tab list and, for offline players, for player heads. */
final class PlayerFaces {
    private PlayerFaces() {}

    static void draw(GuiGraphicsExtractor graphics, UUID player, int x, int y, int size) {
        PlayerFaceExtractor.extractRenderState(graphics, skin(player), x, y, size);
    }

    /** A default skin until the real one has loaded, or for good when there is none. Safe to ask every frame. */
    private static PlayerSkin skin(UUID player) {
        var minecraft = Minecraft.getInstance();
        var connection = minecraft.getConnection();
        var listed = connection == null ? null : connection.getPlayerInfo(player);
        if (listed != null) return listed.getSkin();
        return minecraft.playerSkinRenderCache().getOrDefault(ResolvableProfile.createUnresolved(player)).playerSkin();
    }
}
