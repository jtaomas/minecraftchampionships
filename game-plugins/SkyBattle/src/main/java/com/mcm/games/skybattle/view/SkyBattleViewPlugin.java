package com.mcm.games.skybattle.view;

import com.mcm.api.McmApi;
import org.bukkit.plugin.java.JavaPlugin;

/** Sky Battle: registers the view-only Map Edit entries (generated map, every island). No game is registered yet. */
public final class SkyBattleViewPlugin extends JavaPlugin {
    private SkyViewEdit viewEdit;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        try {
            viewEdit = new SkyViewEdit(this);
            McmApi.registerMapEditable(this, SkyViewEdit.GAME, viewEdit);
        } catch (Throwable t) {
            getLogger().info("Map Edit is not available on this core (" + t.getClass().getSimpleName() + ").");
        }
    }

    @Override
    public void onDisable() {
        if (viewEdit != null) {
            try { viewEdit.shutdown(); } catch (Throwable ignored) { }
        }
    }
}
