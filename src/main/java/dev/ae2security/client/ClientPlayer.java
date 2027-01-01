package dev.ae2security.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

/** Keeps the client's classes out of code that a dedicated server also loads. */
public final class ClientPlayer {
    private ClientPlayer() {}

    /** The player at this client, or null outside a world. */
    public static Player get() { return Minecraft.getInstance().player; }
}
