package com.mcm.lobby;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;

/**
 * Owner request 2026-12-07 "make the lobby more interesting": the lobby parkour ({@link LobbyParkour}, the imported
 * "Christmas Parkour" tower by TryzzMC on the south beach) and lobby flight ({@link LobbyFlight}: elytra + endless
 * fireworks in the lobby). Settings live in their own file {@code plugins/MinecraftMondayCore/lobby.yml}
 * (keys {@code lobby.flight.*}, {@code lobby.parkour.*}), written with defaults on first start.
 * <p>
 * The core only calls {@link #start} once the hub exists and {@link #stop} on disable.
 */
public final class LobbyExtras {
    private static LobbyExtras instance;

    final JavaPlugin plugin;
    final Supplier<HubManager> hub;
    /** True while no game is running and no Decision Dome vote is on (the core's lobby phase). */
    final BooleanSupplier lobbyPhase;
    final File file;
    YamlConfiguration cfg;
    LobbyFlight flight;
    LobbyParkour parkour;
    LobbyBuilds builds;

    private LobbyExtras(JavaPlugin plugin, Supplier<HubManager> hub, BooleanSupplier lobbyPhase) {
        this.plugin = plugin;
        this.hub = hub;
        this.lobbyPhase = lobbyPhase;
        this.file = new File(plugin.getDataFolder(), "lobby.yml");
    }

    /** Called by the core after the MCC hub is created (hub may still be building). Never throws. */
    public static void start(JavaPlugin plugin, Supplier<HubManager> hub, BooleanSupplier lobbyPhase) {
        stop();
        try {
            LobbyExtras x = new LobbyExtras(plugin, hub, lobbyPhase);
            x.loadConfig();
            instance = x;
            x.flight = new LobbyFlight(x);
            x.flight.enable();
            x.parkour = new LobbyParkour(x);
            x.parkour.enable();
            x.builds = new LobbyBuilds(x);
            x.builds.enable();
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "[lobby] lobby parkour/flight failed to start", t);
        }
    }

    public static void stop() {
        LobbyExtras x = instance;
        instance = null;
        if (x == null) return;
        try { if (x.builds != null) x.builds.disable(); } catch (Throwable t) { x.plugin.getLogger().log(Level.WARNING, "[lobby] builds stop", t); }
        try { if (x.parkour != null) x.parkour.disable(); } catch (Throwable t) { x.plugin.getLogger().log(Level.WARNING, "[lobby] parkour stop", t); }
        try { if (x.flight != null) x.flight.disable(); } catch (Throwable t) { x.plugin.getLogger().log(Level.WARNING, "[lobby] flight stop", t); }
    }

    /** Remove the lobby flight kit from a player now (for callers that hand out a game kit). Safe any time. */
    public static void stripFlightKit(Player p) {
        LobbyExtras x = instance;
        if (x != null && x.flight != null && p != null) x.flight.strip(p);
    }

    /** The Decision Dome vote just started: take the lobby flight kit from everyone now and stop their glides. */
    public static void stripAllFlightKits() {
        LobbyExtras x = instance;
        if (x != null && x.flight != null) x.flight.stripAll();
    }

    HubManager hubOrNull() {
        try { return hub.get(); } catch (Throwable t) { return null; }
    }

    boolean inLobbyPhase() {
        try { return lobbyPhase.getAsBoolean(); } catch (Throwable t) { return false; }
    }

    private void loadConfig() {
        cfg = YamlConfiguration.loadConfiguration(file);
        cfg.options().setHeader(List.of(
                "Lobby extras (core, LobbyExtras/LobbyFlight/LobbyParkour). Restart or /lobby parkour reload (op) to apply.",
                "lobby.flight: every player in the lobby worlds gets an elytra (chest slot) and fireworks refilled to 64 while no",
                "  game or Decision Dome vote is running; both are removed as soon as they leave the lobby or a game starts.",
                "lobby.parkour: the imported Christmas Parkour tower (by TryzzMC, credit required by its terms of use) pasted into",
                "  the MCC hub on startup when it is missing; start plate, 13 checkpoints, finish with time and best-time board.",
                "  While a player is on a parkour run the lobby elytra and fireworks are taken away (given back when the run ends).",
                "lobby.builds: imported third-party builds around the hub (files in lobby-builds/, credit hologram at each).",
                "  Nothing pastes while lobby.builds.enabled is false; each entry also needs enabled: true. lobby.builds.ocean",
                "  carries the hub's sea on past its edge (area [x1, z1, x2, z2]) to cover the sea islands; it pastes first.",
                "  A paste is permanent world editing (re-pastes only when the file or origin changes, lobby-builds/pasted.yml)."));
        cfg.addDefault("lobby.flight.enabled", true);
        cfg.addDefault("lobby.flight.worlds", List.of(HubManager.WORLD));
        cfg.addDefault("lobby.flight.firework-slot", 2);
        cfg.addDefault("lobby.flight.firework-flight-duration", 1);
        cfg.addDefault("lobby.flight.check-ticks", 10);

        cfg.addDefault("lobby.parkour.enabled", true);
        cfg.addDefault("lobby.parkour.file", "lobby-parkour/christmas_parkour.mcmi.gz");
        cfg.addDefault("lobby.parkour.origin.x", -10);
        cfg.addDefault("lobby.parkour.origin.y", 73);   // owner 2026-12-07: base on the sea/beach, trough walk-in at beach level
        cfg.addDefault("lobby.parkour.origin.z", 178);
        cfg.addDefault("lobby.parkour.paste-on-startup", true);
        cfg.addDefault("lobby.parkour.clear-from-y", 63);
        cfg.addDefault("lobby.parkour.clear-margin", 0);   // cohesion pass: the ring removed hub decor (restored by restore-file)
        cfg.addDefault("lobby.parkour.restore-file", "lobby-parkour/restore_margin.mcmi.gz");
        cfg.addDefault("lobby.parkour.radius", 35);
        cfg.addDefault("lobby.parkour.fall-margin", 7);   // blocks below the segment's route floor (bottleneck); shortest routes dip up to 5 below it
        cfg.addDefault("lobby.parkour.leave-distance", 20);
        cfg.addDefault("lobby.parkour.teleport-to-start-after-finish", true);
        cfg.addDefault("lobby.parkour.leaderboard-size", 10);
        cfg.addDefault("lobby.parkour.title-offset", List.of(0.5, 2.7, 0.5));
        cfg.addDefault("lobby.parkour.leaderboard-offset", List.of(6.5, 3.2, -3.5));
        // the source map's world spawn, 2 blocks behind the start plate facing the first jump (rotated with the tower)
        cfg.addDefault("lobby.parkour.start-spawn-offset", List.of(-2.0, 0.0, 0.0));
        cfg.addDefault("lobby.parkour.start-spawn-yaw", -90.0);
        cfg.addDefault("lobby.parkour.name", "Christmas Parkour");
        cfg.addDefault("lobby.parkour.credit", "Map: Christmas Parkour by TryzzMC - curseforge.com/minecraft/worlds/christmas-parkour");
        // owner 2026-12-07: imported builds, staged for approval (see LobbyBuilds); everything off by default
        // owner approved all builds 2026-12-07; the master switch stays an explicit yes in lobby.yml (no paste by default)
        cfg.addDefault("lobby.builds.enabled", false);
        cfg.addDefault("lobby.builds.blocks-per-tick", 20000);
        // cohesion pass: the hub's sea carried on past its edge to cover the sea islands (see LobbyBuilds#ocean)
        cfg.addDefault("lobby.builds.ocean.enabled", true);
        cfg.addDefault("lobby.builds.ocean.area", List.of(-700, -640, 329, 329));
        cfg.addDefault("lobby.builds.ocean.floor-y", 51);
        String sd = "SirDrake2 (free to use with credit, not for resale or to pass off as your own)";
        String mb = "meowbeard (shared for download; no explicit licence - owner to confirm)";
        cfg.addDefault("lobby.builds.list", List.of(
                build("castle_island", "Castle Island", "SirDrake2", "curseforge.com/projects/1458472", sd, -500, 62, 0, null, 0),
                build("buccaneer_island", "Buccaneer Island", "SirDrake2", "curseforge.com/projects/1458501", sd, 0, 62, -480, null, 0),
                build("village_island", "Village Island Lobby", "SirDrake2", "curseforge.com/projects/1730557", sd, -240, 62, -240, null, 0),
                build("epickia", "Epickia", "SirDrake2", "curseforge.com/projects/1459031", sd, -235, 160, 240, null, 0),
                build("balloon_witch", "Hot Air Balloon (Witch)", "meowbeard", "curseforge.com/projects/616645", mb, -300, 150, 40, null, 0),
                build("balloon_pig", "Hot Air Balloon (Pig)", "meowbeard", "curseforge.com/projects/616645", mb, -110, 140, -290, null, 0),
                build("balloon_mooshroom", "Hot Air Balloon (Mooshroom)", "meowbeard", "curseforge.com/projects/616645", mb, -100, 155, 295, null, 0),
                build("balloon_axolotl", "Hot Air Balloon (Axolotl)", "meowbeard", "curseforge.com/projects/616645", mb, -300, 140, -95, null, 0),
                build("balloon_bee", "Hot Air Balloon (Bee)", "meowbeard", "curseforge.com/projects/616645", mb, 160, 145, -285, null, 0),
                build("balloon_creeper", "Hot Air Balloon (Creeper)", "meowbeard", "curseforge.com/projects/616645", mb, 295, 150, -160, null, 0),
                build("balloon_enderman", "Hot Air Balloon (Enderman)", "meowbeard", "curseforge.com/projects/616645", mb, 60, 160, -300, null, 0)));
        cfg.options().copyDefaults(true);
        try { cfg.save(file); } catch (Throwable t) { plugin.getLogger().log(Level.WARNING, "[lobby] could not write lobby.yml", t); }
    }

    private static java.util.Map<String, Object> build(String id, String name, String author, String url, String license,
                                                       int x, int y, int z, List<Integer> apron, int floor) {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("id", id);
        m.put("enabled", true);   // owner 2026-12-07: all approved
        m.put("name", name);
        m.put("author", author);
        m.put("url", url);
        m.put("license", license);
        m.put("file", "lobby-builds/" + id + ".mcmi.gz");
        m.put("origin", List.of(x, y, z));
        if (apron != null) { m.put("sea-apron", apron); m.put("sea-floor-y", floor); }
        return m;
    }

    /** /lobby parkour reload (op): re-read lobby.yml and restart both features. */
    void reload() {
        Bukkit.getScheduler().runTask(plugin, () -> start(plugin, hub, lobbyPhase));
    }
}
