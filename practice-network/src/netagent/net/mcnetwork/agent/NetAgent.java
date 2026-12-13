package net.mcnetwork.agent;

import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Runs on every on-demand backend (hub, practice, smp):
 *  - stops the server after idle-minutes with nobody online (the proxy starts it again when someone wants it)
 *  - removes any server resource pack a player still has from another server (the MCC pack stays on MCC)
 */
public final class NetAgent extends JavaPlugin implements Listener {
    private long emptySince = System.currentTimeMillis();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Bukkit.getPluginManager().registerEvents(this, this);
        int idle = getConfig().getInt("idle-minutes", 15);
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (!Bukkit.getOnlinePlayers().isEmpty()) { emptySince = System.currentTimeMillis(); return; }
            if (idle > 0 && System.currentTimeMillis() - emptySince >= idle * 60_000L) {
                getLogger().info("Nobody online for " + idle + " minutes: stopping (the proxy starts this server again when needed).");
                Bukkit.shutdown();
            }
        }, 20L * 30, 20L * 30);
        getLogger().info("Idle stop after " + idle + " min; clear packs on join: " + getConfig().getBoolean("clear-resource-packs", true));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        emptySince = System.currentTimeMillis();
        if (getConfig().getBoolean("clear-resource-packs", true)) {
            try { e.getPlayer().removeResourcePacks(); } catch (Throwable ignored) { }
        }
    }
}
