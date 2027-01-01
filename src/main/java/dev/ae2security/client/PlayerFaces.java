package dev.ae2security.client;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.SkullBlockEntity;

/** Player faces, found the way Minecraft finds them for the tab list and, for offline players, for player heads. */
final class PlayerFaces {
    /** Profiles of players who are not online, complete once Minecraft has looked up their skin. Render thread only. */
    private static final Map<UUID, GameProfile> OFFLINE = new HashMap<>();
    private static final int MAX_OFFLINE = 256;

    private PlayerFaces() {}

    static void draw(GuiGraphics graphics, UUID player, String name, int x, int y, int size) {
        PlayerFaceRenderer.draw(graphics, skin(player, name), x, y, size);
    }

    /** A default skin until the real one has loaded, or for good when there is none. Safe to ask every frame. */
    private static ResourceLocation skin(UUID player, String name) {
        var minecraft = Minecraft.getInstance();
        var connection = minecraft.getConnection();
        var listed = connection == null ? null : connection.getPlayerInfo(player);
        if (listed != null) return listed.getSkinLocation();
        var profile = OFFLINE.get(player);
        if (profile == null) {
            if (OFFLINE.size() >= MAX_OFFLINE) OFFLINE.clear();
            OFFLINE.put(player, profile = new GameProfile(player, name));
            // Answers on this thread, at once or after the lookup; a name without an account gets its own profile back.
            SkullBlockEntity.updateGameprofile(profile, found -> OFFLINE.put(player, found));
            profile = OFFLINE.get(player);
        }
        var skins = minecraft.getSkinManager();
        var texture = skins.getInsecureSkinInformation(profile).get(MinecraftProfileTexture.Type.SKIN);
        return texture == null ? DefaultPlayerSkin.getDefaultSkin(player)
                : skins.registerTexture(texture, MinecraftProfileTexture.Type.SKIN);
    }
}
