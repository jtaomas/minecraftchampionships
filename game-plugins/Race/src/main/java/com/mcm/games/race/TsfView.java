package com.mcm.games.race;

import com.mcm.api.McmEditSpace;
import com.mcm.api.McmMapOverlay;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.entity.Player;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * View-only entry in {@code /mcm mapedit} (Race): the whole downloaded Noxcrew "Terra Swoop Force" world, already upgraded
 * to 1.21 and cleaned of command blocks / entities, in the server-root folder {@code tsf_view} (same idea as the Sky Battle
 * {@code skybattle_downloaded} and the SG {@code sgview_*} worlds). The world is loaded when the session opens, is never
 * saved, and is unloaded when the editor leaves. Nothing here touches the Race game, its maps or its overlays.
 */
final class TsfView {
    static final String ID = "tsf_view";
    static final String WORLD = "tsf_view";
    private static final int R = 24;

    private TsfView() { }

    static File folder() { return new File(Bukkit.getWorldContainer(), WORLD); }

    static boolean present() { return new File(folder(), "level.dat").isFile() && new File(folder(), "region").isDirectory(); }

    static String blockedReason() {
        return present() ? null : "view-only map: world folder " + WORLD + " is not in the server folder";
    }

    private static final class VoidGen extends ChunkGenerator {
        @Override public boolean shouldGenerateNoise() { return false; }
        @Override public boolean shouldGenerateSurface() { return false; }
        @Override public boolean shouldGenerateCaves() { return false; }
        @Override public boolean shouldGenerateDecorations() { return false; }
        @Override public boolean shouldGenerateMobs() { return false; }
        @Override public boolean shouldGenerateStructures() { return false; }
    }

    static void open(Plugin plugin, Consumer<McmEditSpace> done) {
        try {
            File of = McmMapOverlay.file(plugin, ID);
            if (of.isFile()) of.delete();
            McmMapOverlay.invalidate(of);
            World w = Bukkit.getWorld(WORLD);
            if (w == null) {
                WorldCreator wc = new WorldCreator(WORLD);
                wc.environment(World.Environment.NORMAL);
                wc.generateStructures(false);
                wc.generator(new VoidGen());
                w = wc.createWorld();
            }
            if (w == null) { plugin.getLogger().warning("Race TSF view: the server could not load " + WORLD); done.accept(null); return; }
            w.setDifficulty(Difficulty.PEACEFUL);
            w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
            w.setGameRule(GameRule.DO_FIRE_TICK, false);
            w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
            w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
            w.setGameRule(GameRule.RANDOM_TICK_SPEED, 0);
            w.setGameRule(GameRule.MOB_GRIEFING, false);
            w.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
            w.setTime(6000L); w.setStorm(false); w.setThundering(false);
            w.setAutoSave(false); w.setKeepSpawnInMemory(false);
            int sx = 316, sy = 216, sz = 676;   // Tunnel 1 start
            w.setSpawnLocation(sx, sy, sz);
            McmEditSpace sp = new McmEditSpace(w, sx, sy, sz, -R, -16, -R, R, 32, R, new Location(w, sx + 0.5, sy, sz + 0.5, 0f, 10f));
            sp.anchor("lobby", new Location(w, 25.5, 58, 2.5, 0f, 0f));
            sp.anchor("station", new Location(w, 300.5, 238, 640.5, 0f, 0f));
            sp.anchor("tunnel1_start", new Location(w, 316.5, 216, 676.5, 0f, 10f));
            sp.anchor("tunnel1_end", new Location(w, 322.5, 30, 2010.5, 0f, 0f));
            sp.anchor("tunnel2_start", new Location(w, 308.5, 226, 4580.5, 180f, 0f));
            sp.anchor("tunnel3_start", new Location(w, 313.5, 225, 5672.5, 0f, 0f));
            sp.anchor("drill", new Location(w, 290.5, 120, 8280.5, 0f, 0f));
            sp.anchor("tunnel4_start", new Location(w, 321.5, 201, 9820.5, 0f, 0f));
            sp.note("View-only map: Noxcrew Terra Swoop Force, command blocks and entities removed. Changes are never kept.");
            sp.note("Fly with creative flight. The world is long (z 0..11300): use the anchors to jump between the lobby, station and the four tunnels.");
            sp.note("Credit: Noxcrew, https://noxcrew.com/tsf");
            done.accept(sp);
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "Race TSF view: could not open", t);
            done.accept(null);
        }
    }

    static void closed(Plugin plugin, McmEditSpace space) {
        try { File of = McmMapOverlay.file(plugin, ID); if (of.isFile()) of.delete(); McmMapOverlay.invalidate(of); } catch (Throwable ignored) { }
        World w = space == null ? null : space.world;
        if (w != null) unloadSoon(plugin, w, 0);
    }

    private static void unloadSoon(Plugin plugin, World w, int attempt) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (Bukkit.getWorld(w.getName()) == null) return;
            World lobby = Bukkit.getWorlds().get(0);
            for (Player p : new ArrayList<>(w.getPlayers())) if (attempt < 3) p.teleport(lobby.getSpawnLocation());
            boolean ok = false;
            try { ok = w.getPlayers().isEmpty() && Bukkit.unloadWorld(w, false); } catch (Throwable ignored) { }
            if (!ok && attempt < 5) unloadSoon(plugin, w, attempt + 1);
        }, attempt == 0 ? 5L : 20L);
    }

    static void shutdown() {
        World w = Bukkit.getWorld(WORLD);
        if (w == null) return;
        try {
            for (Player p : new ArrayList<>(w.getPlayers())) p.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
            Bukkit.unloadWorld(w, false);
        } catch (Throwable ignored) { }
    }
}
