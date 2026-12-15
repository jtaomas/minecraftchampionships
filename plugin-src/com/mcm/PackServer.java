package com.mcm;

import com.mcm.api.McmFx;
import com.sun.net.httpserver.HttpServer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

/**
 * Serves the server resource pack straight from this machine and sends it to every player on join.
 *
 * <p>The zip lives in {@code plugins/MinecraftMondayCore/pack/} (never in the repo or the jar). A tiny HTTP server on
 * {@code resource-pack.port} hands it out; each player is told to fetch it from the same host name they typed to join
 * the game, so it works for localhost, LAN and a forwarded port alike (the pack port must be forwarded too).
 * {@code resource-pack.public-host} overrides the host name. A player whose download fails keeps playing without the
 * pack; with {@code force} on, a player who refuses the pack is disconnected by their own client.
 */
final class PackServer implements Listener {
    private final JavaPlugin plugin;
    private final Map<UUID, String> joinHost = new ConcurrentHashMap<>();
    private HttpServer http;
    private byte[] bytes;
    private byte[] sha1;
    private String sha1Hex;
    private int port;
    private boolean force;
    private String publicHost;
    private String prompt;

    // owner 2026-12-01: the terracotta "arrow" textures (Ace Race speed pads) only show in Ace Race. They are cut out of
    // the main pack at startup into a small overlay pack that is added while a player is in an Ace Race world.
    private static final UUID BASE_ID = UUID.nameUUIDFromBytes("mcm-pack-base".getBytes());
    private static final UUID OVERLAY_ID = UUID.nameUUIDFromBytes("mcm-pack-acerace".getBytes());
    private byte[] overlayBytes, overlaySha1;
    private String overlaySha1Hex;
    private Set<String> overlayWorlds = Set.of();
    private final Set<UUID> hasOverlay = ConcurrentHashMap.newKeySet();

    PackServer(JavaPlugin plugin) { this.plugin = plugin; }

    /** True when the zip holds this entry. */
    private static boolean containsEntry(byte[] zip, String name) {
        try (ZipInputStream in = new ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) if (name.equals(e.getName())) return true;
        } catch (java.io.IOException | RuntimeException ignored) { }
        return false;
    }

    void start() {
        FileConfiguration c = plugin.getConfig();
        if (!c.getBoolean("resource-pack.enabled", true)) return;
        File f = new File(plugin.getDataFolder(), c.getString("resource-pack.file", "pack/BlockShowdown_Pack.zip"));
        if (!f.isFile()) {
            File fallback = new File("resourcepack/dist/BlockShowdownPack.zip");
            if (fallback.isFile()) {
                f = fallback;
            } else {
                plugin.getLogger().info("[pack] no resource pack at " + f + " (or " + fallback + ") - none is sent.");
                return;
            }
        }
        port = c.getInt("resource-pack.port", 25581);
        force = c.getBoolean("resource-pack.force", false);
        publicHost = c.getString("resource-pack.public-host", "");
        prompt = c.getString("resource-pack.prompt", "Minecraft Championships uses this pack for the MCC look and sounds.");
        try {
            bytes = Files.readAllBytes(f.toPath());
            // owner 2026-12-15: the top HUD / MCC tab need the pack font mcc:pos (resourcepack/src/overlay_hud.py); an older
            // pack would show missing-glyph boxes, so they stay off until the served zip has it
            McmTopHud.packReady = containsEntry(bytes, "assets/mcc/font/pos.json");
            if (!McmTopHud.packReady) plugin.getLogger().info("[pack] no mcc:pos font in the pack (run resourcepack/src/overlay_hud.py --write): top HUD overlay off");
            // owner 2026-12-16: the full MCC team row (teammate faces, skulls, VS) and the event banners need new glyphs
            McmTopHud.rowReady = containsEntry(bytes, "assets/mcc/textures/font/pos/vs.png");
            McmBanner.packReady = containsEntry(bytes, "assets/mcm/font/banner.json");
            if (!McmTopHud.rowReady) plugin.getLogger().info("[pack] no teammate glyphs in mcc:pos (run resourcepack/src/overlay_hud.py --write): team row without teammates / VS");
            if (!McmBanner.packReady) plugin.getLogger().info("[pack] no mcm:banner font (run resourcepack/src/event_banner.py --write): event banners shown as subtitles");
            splitOverlay(c);
            sha1 = MessageDigest.getInstance("SHA-1").digest(bytes);
            StringBuilder sb = new StringBuilder();
            for (byte b : sha1) sb.append(String.format("%02x", b));
            sha1Hex = sb.toString();
            http = HttpServer.create(new InetSocketAddress(port), 0);
            http.createContext("/", ex -> {
                try {
                    String path = ex.getRequestURI().getPath();
                    boolean ok = path.endsWith(".zip");
                    if (!ok) { ex.sendResponseHeaders(404, -1); return; }
                    byte[] body = path.contains("/acerace-") && overlayBytes != null ? overlayBytes : bytes;
                    ex.getResponseHeaders().set("Content-Type", "application/zip");
                    if ("HEAD".equalsIgnoreCase(ex.getRequestMethod())) {
                        ex.sendResponseHeaders(200, -1);
                        return;
                    }
                    ex.sendResponseHeaders(200, body.length);
                    try (OutputStream o = ex.getResponseBody()) { o.write(body); }
                } finally {
                    ex.close();
                }
            });
            http.setExecutor(Executors.newFixedThreadPool(4, r -> { Thread t = new Thread(r, "MCM-pack-http"); t.setDaemon(true); return t; }));
            http.start();
            Bukkit.getPluginManager().registerEvents(this, plugin);
            plugin.getLogger().info("[pack] serving " + f.getName() + " (" + bytes.length / 1024 + " KB, sha1 " + sha1Hex + ") on port "
                    + port + (force ? ", required" : ", optional"));
            for (Player p : Bukkit.getOnlinePlayers()) send(p);
        } catch (Throwable t) {
            plugin.getLogger().warning("[pack] could not start the pack server on port " + port + ": " + t);
            http = null;
        }
    }

    void stop() {
        if (http != null) { try { http.stop(0); } catch (Throwable ignored) {} http = null; }
    }

    @EventHandler
    public void onLogin(PlayerLoginEvent e) {
        String h = e.getHostname();
        if (h == null) return;
        int nul = h.indexOf('\0');
        if (nul >= 0) h = h.substring(0, nul);
        if (h.startsWith("[")) { int end = h.indexOf(']'); if (end > 0) h = h.substring(0, end + 1); }
        else { int colon = h.lastIndexOf(':'); if (colon > 0) h = h.substring(0, colon); }
        if (h.endsWith(".")) h = h.substring(0, h.length() - 1);
        if (!h.isEmpty() && h.matches("[A-Za-z0-9.\\-\\[\\]:]+")) joinHost.put(e.getPlayer().getUniqueId(), h);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        McmFx.packLoaded(p.getUniqueId(), false);
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) send(p); }, 30L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        joinHost.remove(e.getPlayer().getUniqueId());
        hasOverlay.remove(e.getPlayer().getUniqueId());
        McmFx.packLoaded(e.getPlayer().getUniqueId(), false);
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent e) {
        Player p = e.getPlayer();
        if (OVERLAY_ID.equals(e.getID())) {
            plugin.getLogger().info("[pack] " + p.getName() + " Ace Race overlay: " + e.getStatus());
            return;
        }
        switch (e.getStatus()) {
            case ACCEPTED, DOWNLOADED -> plugin.getLogger().info("[pack] " + p.getName() + " status: " + e.getStatus());
            case SUCCESSFULLY_LOADED -> {
                McmFx.packLoaded(p.getUniqueId(), true);
                // owner 2026-12-04 fix: adding the overlay makes the client reload every pack, which reports the main pack
                // SUCCESSFULLY_LOADED again; clearing hasOverlay here re-sent the overlay forever (endless downloads).
                // hasOverlay is only cleared where the overlay really goes away (send() replaces all packs, quit, removal).
                syncOverlay(p);
                plugin.getLogger().info("[pack] " + p.getName() + " loaded the resource pack.");
            }
            case FAILED_DOWNLOAD, INVALID_URL, FAILED_RELOAD -> {
                McmFx.packLoaded(p.getUniqueId(), false);
                plugin.getLogger().warning("[pack] " + p.getName() + " could not load the pack (" + e.getStatus() + ") from "
                        + url(p) + " - is port " + port + " reachable for them?");
                p.sendMessage(ChatColor.YELLOW + "The server pack did not download, so you are playing without the MCC look and sounds.");
            }
            case DECLINED, DISCARDED -> {
                McmFx.packLoaded(p.getUniqueId(), false);
                plugin.getLogger().info("[pack] " + p.getName() + " declined/discarded the resource pack (" + e.getStatus() + ").");
                p.sendMessage(ChatColor.YELLOW + "Server resource pack was declined. Set 'Server Resource Packs: Enabled' in your server list entry to load the MCC pack.");
            }
            default -> { }
        }
    }

    private String url(Player p) {
        String h = publicHost != null && !publicHost.isBlank() ? publicHost.trim() : joinHost.getOrDefault(p.getUniqueId(), "localhost");
        return "http://" + h + ":" + port + "/pack-" + sha1Hex.substring(0, 10) + ".zip";
    }

    private void send(Player p) {
        if (http == null) return;
        try {
            String u = url(p);
            plugin.getLogger().info("[pack] sending " + u + " to " + p.getName());
            hasOverlay.remove(p.getUniqueId());
            p.setResourcePack(BASE_ID, u, sha1, prompt, force);
        } catch (Throwable t) {
            plugin.getLogger().warning("[pack] could not send the pack to " + p.getName() + ": " + t);
        }
    }

    // ------------------------------------------------------------------ Ace Race overlay

    /** Moves the configured entries (terracotta arrow textures) out of {@link #bytes} into {@link #overlayBytes}. */
    private void splitOverlay(FileConfiguration c) {
        List<String> worlds = c.getStringList("resource-pack.acerace-overlay.worlds");
        if (worlds.isEmpty()) worlds = List.of("mcc_clouds2", "mcc15_acerace", "mcc_spacerace", "mcc_yetisetgo", "mcc_acerace", "mcc_acerace_v2");
        overlayWorlds = new HashSet<>(worlds);
        overlayBytes = null;
        if (!c.getBoolean("resource-pack.acerace-overlay.enabled", true)) return;
        Pattern move = Pattern.compile(c.getString("resource-pack.acerace-overlay.entries",
                "assets/minecraft/textures/block/[a-z_]*terracotta\\.png(\\.mcmeta)?"));
        try {
            ByteArrayOutputStream base = new ByteArrayOutputStream(bytes.length), over = new ByteArrayOutputStream();
            int moved = 0;
            byte[] mcmeta = null;
            try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(bytes));
                 ZipOutputStream bo = new ZipOutputStream(base); ZipOutputStream oo = new ZipOutputStream(over)) {
                ZipEntry e;
                while ((e = in.getNextEntry()) != null) {
                    if (e.isDirectory()) continue;
                    byte[] data = in.readAllBytes();
                    if (e.getName().equals("pack.mcmeta")) mcmeta = data;
                    boolean toOverlay = move.matcher(e.getName()).matches();
                    ZipOutputStream out = toOverlay ? oo : bo;
                    ZipEntry ne = new ZipEntry(e.getName());
                    ne.setTime(e.getTime());
                    out.putNextEntry(ne);
                    out.write(data);
                    out.closeEntry();
                    if (toOverlay) moved++;
                }
                if (moved > 0) {
                    oo.putNextEntry(new ZipEntry("pack.mcmeta"));
                    oo.write(mcmeta != null ? mcmeta : "{\"pack\":{\"pack_format\":34,\"description\":\"MCC Ace Race\"}}".getBytes());
                    oo.closeEntry();
                }
            }
            if (moved == 0) return;
            bytes = base.toByteArray();
            overlayBytes = over.toByteArray();
            overlaySha1 = MessageDigest.getInstance("SHA-1").digest(overlayBytes);
            StringBuilder sb = new StringBuilder();
            for (byte b : overlaySha1) sb.append(String.format("%02x", b));
            overlaySha1Hex = sb.toString();
            plugin.getLogger().info("[pack] Ace Race overlay: " + moved + " terracotta textures moved out of the main pack ("
                    + overlayBytes.length / 1024 + " KB); added only in " + overlayWorlds);
        } catch (Throwable t) {
            plugin.getLogger().warning("[pack] could not split the Ace Race overlay, the arrows stay everywhere: " + t);
            overlayBytes = null;
        }
    }

    private boolean inOverlayWorld(Player p) { return overlayWorlds.contains(p.getWorld().getName()); }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) { syncOverlay(e.getPlayer()); }

    /** Adds the overlay in an Ace Race world, removes it elsewhere (only for players who loaded the main pack). */
    private void syncOverlay(Player p) {
        if (http == null || overlayBytes == null || !McmFx.hasPack(p)) return;
        boolean want = inOverlayWorld(p);
        UUID u = p.getUniqueId();
        try {
            if (want && hasOverlay.add(u)) {
                String h = publicHost != null && !publicHost.isBlank() ? publicHost.trim() : joinHost.getOrDefault(u, "localhost");
                String url = "http://" + h + ":" + port + "/acerace-" + overlaySha1Hex.substring(0, 10) + ".zip";
                p.addResourcePack(OVERLAY_ID, url, overlaySha1, prompt, false);
            } else if (!want && hasOverlay.remove(u)) {
                p.removeResourcePack(OVERLAY_ID);
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("[pack] Ace Race overlay for " + p.getName() + ": " + t);
        }
    }
}
