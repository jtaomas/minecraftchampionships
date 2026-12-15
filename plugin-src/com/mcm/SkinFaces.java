package com.mcm;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * owner 2026-12-16 ("instead of those default player thingy-majiggies, can you just make it Minecraft skins"): the 8 x 8
 * face (plus hat layer) of each player's real skin, for the teammate heads of the top-left team row (McmTopHud).
 *
 * <p>Why pixels and not the 1.21.9+ "object" text component with a player sprite: this server is Paper 1.21.1, whose
 * component codec has no object contents, so it cannot send one; ViaVersion only translates what the server sends upward
 * (and ViaBackwards turns object components into plain text for older clients). So every version gets the same thing:
 * the face as 64 coloured 1 px glyphs of the pack font mcc:pos (see McmTopHud#face).
 *
 * <p>The skin is read from the player's game profile (the textures property Mojang signs at login) and downloaded once,
 * off the main thread, from textures.minecraft.net only. Colours are rounded to 16 levels per channel, so a face needs
 * few text runs. Unknown / failed: null (the row shows a person icon in the team colour).
 */
final class SkinFaces {
    private final Plugin plugin;
    private final Map<UUID, int[]> faces = new ConcurrentHashMap<>();
    private final Map<UUID, String> urlOf = new ConcurrentHashMap<>();
    private final Set<UUID> loading = ConcurrentHashMap.newKeySet();

    SkinFaces(Plugin plugin) { this.plugin = plugin; }

    /** 64 RGB values (row by row) of the player's face, or null while unknown (a download is started). Main thread. */
    int[] face(Player p) {
        UUID id = p.getUniqueId();
        String url = skinUrl(p);
        if (url == null) return null;
        int[] f = faces.get(id);
        if (f != null && url.equals(urlOf.get(id))) return f;
        if (loading.add(id)) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    int[] got = download(url);
                    if (got != null) { faces.put(id, got); urlOf.put(id, url); }
                } catch (Throwable t) {
                    plugin.getLogger().fine("[hud] skin face of " + id + ": " + t);
                } finally {
                    loading.remove(id);
                }
            });
        }
        return f;
    }

    private static String skinUrl(Player p) {
        try {
            URL u = p.getPlayerProfile().getTextures().getSkin();
            if (u == null) return null;
            String host = u.getHost();
            if (!"textures.minecraft.net".equalsIgnoreCase(host)) return null;
            return u.toString().replace("http://", "https://");
        } catch (Throwable t) {
            return null;
        }
    }

    private static int[] download(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(5000);
        c.setReadTimeout(5000);
        c.setRequestProperty("User-Agent", "MinecraftServer");
        BufferedImage img;
        try (InputStream in = c.getInputStream()) { img = ImageIO.read(in); }
        if (img == null || img.getWidth() < 64 || img.getHeight() < 32) return null;
        int s = img.getWidth() / 64;   // HD skins: 128 / 256 wide
        int[] out = new int[64];
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                int base = img.getRGB((8 + x) * s, (8 + y) * s);
                int hat = img.getRGB((40 + x) * s, (8 + y) * s);
                int ha = (hat >>> 24) & 0xFF;
                int r = ch(base, 16), g = ch(base, 8), b = ch(base, 0);
                if (ha > 0) {
                    r = (ch(hat, 16) * ha + r * (255 - ha)) / 255;
                    g = (ch(hat, 8) * ha + g * (255 - ha)) / 255;
                    b = (ch(hat, 0) * ha + b * (255 - ha)) / 255;
                }
                out[y * 8 + x] = (q(r) << 16) | (q(g) << 8) | q(b);
            }
        }
        return out;
    }

    private static int ch(int argb, int shift) { return (argb >> shift) & 0xFF; }

    private static int q(int v) { return Math.min(255, Math.round(v / 17f) * 17); }
}
