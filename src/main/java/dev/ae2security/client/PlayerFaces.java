package dev.ae2security.client;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

/** Player faces, from the tab list or, for players who are not online, from their account. */
final class PlayerFaces {
    /** Profiles of players who are not online, with their skin once it has been looked up. Render thread only. */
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
            lookUp(player, name);
        }
        var skins = minecraft.getSkinManager();
        var texture = skins.getInsecureSkinInformation(profile).get(MinecraftProfileTexture.Type.SKIN);
        return texture == null ? DefaultPlayerSkin.getDefaultSkin(player)
                : skins.registerTexture(texture, MinecraftProfileTexture.Type.SKIN);
    }

    /**
     * By account id, never by name: player heads ask for the name, which may belong to somebody else by now, and the
     * owner must not see a stranger's face beside a player they are about to trust.
     */
    private static void lookUp(UUID player, String name) {
        var minecraft = Minecraft.getInstance();
        Util.backgroundExecutor().execute(() -> {
            // The service also writes to the profile it is given, so it gets one that nothing else reads.
            var found = minecraft.getMinecraftSessionService().fillProfileProperties(new GameProfile(player, name), false);
            minecraft.execute(() -> OFFLINE.put(player, found));
        });
    }
}
