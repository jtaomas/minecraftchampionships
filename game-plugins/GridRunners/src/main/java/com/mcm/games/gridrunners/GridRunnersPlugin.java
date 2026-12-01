package com.mcm.games.gridrunners;

import com.mcm.api.McmApi;
import org.bukkit.plugin.java.JavaPlugin;

public final class GridRunnersPlugin extends JavaPlugin {
    private GridRunnersGame game;
    private Mcc15Game game15;
    private MrGame gameMcc;

    @Override
    public void onEnable() {
        // owner 2026-12-01: the original home-made Grid Runners (id gridrunners) is removed; only the MCC x MC 15 course is
        // registered. Its code stays in the source (GridRunnersGame) but is no longer loaded.
        // MCC x Minecraft 15th Anniversary Party course (converted Noxcrew map in the mcc15_gridrunners folder)
        game15 = new Mcc15Game(this);
        if (Mcc15Game.installed() && game15.ensureWorld() == null) getLogger().severe("Could not load world " + Mcc15Course.WORLD);
        if (!Mcc15Game.installed()) getLogger().warning("World folder " + Mcc15Course.WORLD + " is missing: '" + Mcc15Game.ID + "' will refuse to start.");
        getServer().getPluginManager().registerEvents(new Mcc15Listener(game15), this);
        // build the annex rooms of all lanes in the background (once); a game start waits for it if it is still running
        if (Mcc15Game.installed()) getServer().getScheduler().runTaskLater(this, () -> { try { game15.prewarm(); } catch (Throwable t) { getLogger().warning("annex pre-warm: " + t); } }, 200L);
        // MCC Grid Runners replica (gridrunnersmcc): its own void world and course, built by code (MrBuild) in the background
        gameMcc = new MrGame(this);
        getServer().getPluginManager().registerEvents(new MrListener(gameMcc), this);
        // owner 2026-12-01: one "Grid Runners" game (id gridrunners) with two maps: MCC replica and 15th Anniversary
        McmApi.registerGame(this, new GrMapsGame(gameMcc, game15));
        getServer().getScheduler().runTaskLater(this, () -> { try { gameMcc.prewarm(); } catch (Throwable t) { getLogger().warning("replica pre-build: " + t); } }, 400L);
    }

    @Override
    public void onDisable() {
        if (gameMcc != null) {
            try { gameMcc.shutdown(); } catch (Throwable t) { getLogger().warning("Error stopping Grid Runners MCC replica: " + t); }
        }
        if (game15 != null) {
            try { game15.shutdown(); } catch (Throwable t) { getLogger().warning("Error stopping Grid Runners MCC15: " + t); }
        }
        if (game != null) {
            try {
                game.stop();
            } catch (Throwable t) {
                getLogger().warning("Error stopping Grid Runners: " + t);
            }
            game.shutdown();
        }
    }
}
