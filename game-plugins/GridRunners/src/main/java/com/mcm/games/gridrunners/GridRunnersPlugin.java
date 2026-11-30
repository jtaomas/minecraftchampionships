package com.mcm.games.gridrunners;

import com.mcm.api.McmApi;
import org.bukkit.plugin.java.JavaPlugin;

public final class GridRunnersPlugin extends JavaPlugin {
    private GridRunnersGame game;
    private Mcc15Game game15;

    @Override
    public void onEnable() {
        // Create the world now (server start), never lazily at game start: world creation stalls the main thread.
        if (Arena.ensureWorld() == null) getLogger().severe("Could not create world " + GridRunnersGame.WORLD);
        game = new GridRunnersGame(this);
        getServer().getPluginManager().registerEvents(new GameListener(game), this);
        McmApi.registerGame(this, game);
        // MCC x Minecraft 15th Anniversary Party course (converted Noxcrew map in the mcc15_gridrunners folder)
        game15 = new Mcc15Game(this);
        if (Mcc15Game.installed() && game15.ensureWorld() == null) getLogger().severe("Could not load world " + Mcc15Course.WORLD);
        if (!Mcc15Game.installed()) getLogger().warning("World folder " + Mcc15Course.WORLD + " is missing: '" + Mcc15Game.ID + "' will refuse to start.");
        getServer().getPluginManager().registerEvents(new Mcc15Listener(game15), this);
        McmApi.registerGame(this, game15);
    }

    @Override
    public void onDisable() {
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
