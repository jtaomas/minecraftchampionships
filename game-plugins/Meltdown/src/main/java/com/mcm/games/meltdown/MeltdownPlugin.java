package com.mcm.games.meltdown;

import com.mcm.api.McmApi;
import org.bukkit.plugin.java.JavaPlugin;

public final class MeltdownPlugin extends JavaPlugin {
    private MeltdownGame game;
    private com.mcm.games.meltdown.mcc15.Md15Game mcc15;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (getConfig().getBoolean("games.classic", false)) {
            game = new MeltdownGame(this);
            getServer().getPluginManager().registerEvents(new MeltdownListener(game), this);
            McmApi.registerGame(this, game);
        }
        // MCC x Minecraft 15th Anniversary Meltdown on the converted facility map (id meltdown15)
        if (getConfig().getBoolean("games.mcc15", true)) {
            mcc15 = new com.mcm.games.meltdown.mcc15.Md15Game(this);
            getServer().getPluginManager().registerEvents(new com.mcm.games.meltdown.mcc15.Md15Listener(mcc15), this);
            McmApi.registerGame(this, mcc15);
            mcc15.onEnable();
        }
    }

    @Override
    public void onDisable() {
        if (game != null) {
            try {
                game.stop();
            } catch (Throwable t) {
                getLogger().warning("Error while stopping Meltdown: " + t);
            }
        }
        if (mcc15 != null) {
            try {
                mcc15.stop();
                mcc15.onDisable();
            } catch (Throwable t) {
                getLogger().warning("Error while stopping Meltdown 15: " + t);
            }
        }
        McmApi.unregisterAll(this);
    }
}
