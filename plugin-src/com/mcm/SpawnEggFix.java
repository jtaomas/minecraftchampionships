package com.mcm;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.HashSet;
import java.util.Set;

/**
 * owner 2026-12-04: spawn eggs work in every game.
 *
 * server.properties has spawn-monsters=false / spawn-animals=false, and Paper deletes every non-CUSTOM mob
 * (spawn eggs included) in a world whose allow-monsters / allow-animals flag is off, before any plugin sees a
 * CreatureSpawnEvent. Paper also turns allow-monsters back off on every World#setDifficulty call, so a game
 * setting the flags once at start is not enough. Here the flags are opened right before an egg is used and put
 * back next tick, so natural spawning never changes. Each game's own CreatureSpawnEvent guard still decides
 * whether egg mobs are allowed in its world (Sky Battle allows SPAWNER_EGG).
 */
final class SpawnEggFix implements Listener {
    private final Plugin plugin;
    private final Set<World> pending = new HashSet<>();

    SpawnEggFix(Plugin plugin) { this.plugin = plugin; }

    private static boolean isEgg(ItemStack it) {
        return it != null && it.getType().name().endsWith("_SPAWN_EGG");
    }

    private void open(World w) {
        if (w == null || (w.getAllowMonsters() && w.getAllowAnimals()) || !pending.add(w)) return;
        final boolean monsters = w.getAllowMonsters(), animals = w.getAllowAnimals();
        w.setSpawnFlags(true, true);
        Bukkit.getScheduler().runTask(plugin, () -> {
            pending.remove(w);
            if (Bukkit.getWorld(w.getUID()) != null) w.setSpawnFlags(monsters, animals);
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK && e.getAction() != Action.RIGHT_CLICK_AIR) return;
        if (isEgg(e.getItem())) open(e.getPlayer().getWorld());
    }

    /** Egg on a mob (spawns a baby). */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onUseOnEntity(PlayerInteractEntityEvent e) {
        if (isEgg(e.getPlayer().getInventory().getItem(e.getHand()))) open(e.getPlayer().getWorld());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDispense(BlockDispenseEvent e) {
        if (isEgg(e.getItem())) open(e.getBlock().getWorld());
    }
}
