package com.mcm.games.wizardbattle;

import com.mcm.api.McmApi;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

public final class WizardBattlePlugin extends JavaPlugin {
    private WizardBattleGame game;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        game = new WizardBattleGame(this);
        getServer().getPluginManager().registerEvents(new GameListener(game), this);
        getServer().getPluginManager().registerEvents(game.features, this);
        PluginCommand cmd = getCommand("wzb");
        if (cmd != null) { cmd.setExecutor(this); cmd.setTabCompleter(this); }
        McmApi.registerGame(this, game);
        // create the world at enable (LESSONS: per-world combat settings key off the world existing at startup)
        try { game.map.ensureWorld(); } catch (Throwable t) { getLogger().warning("Wizard Battle: could not create world: " + t); }
        getLogger().info("Wizard Battle ready (Sky Battle map generator from McmSkyBattle, " + com.mcm.games.skybattle.loot.Loot.TABLES.size() + " loot tables)");
    }

    @Override
    public void onDisable() {
        if (game != null) {
            try { game.stop(); } catch (Throwable t) { getLogger().warning("Error stopping Wizard Battle: " + t); }
        }
        McmApi.unregisterAll(this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(ChatColor.GOLD + "Wizard Battle admin: " + ChatColor.YELLOW + "/wzb build [teams] [seed]" + ChatColor.GRAY + " preview map, "
                    + ChatColor.YELLOW + "/wzb tp" + ChatColor.GRAY + " go to the mid island, "
                    + ChatColor.YELLOW + "/wzb info" + ChatColor.GRAY + " map + border info, "
                    + ChatColor.YELLOW + "/wzb loot <table>" + ChatColor.GRAY + " roll a chest, "
                    + ChatColor.YELLOW + "/wzb respawn <player> [force]" + ChatColor.GRAY + " bring back a player who died (not to PvP unless force), "
                    + ChatColor.YELLOW + "/wzb clear" + ChatColor.GRAY + " wipe the map, "
                    + ChatColor.YELLOW + "/wzb reload" + ChatColor.GRAY + " reload config.");
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "build" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                int wedges = 4;
                long seed = 0;
                try {
                    if (args.length > 1) wedges = Math.max(1, Math.min(12, Integer.parseInt(args[1])));
                    if (args.length > 2) seed = Long.parseLong(args[2]);
                } catch (NumberFormatException e) { sender.sendMessage(ChatColor.RED + "Usage: /wzb build [teams] [seed]"); return true; }
                game.adminBuild(p, wedges, seed);
            }
            case "tp" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (game.map.world() == null) { sender.sendMessage(ChatColor.RED + "World missing."); return true; }
                p.teleport(game.map.overview());
            }
            case "info" -> {
                MapModel m = game.map.model();
                if (m == null) { sender.sendMessage(ChatColor.GRAY + "No map built yet (/wzb build)."); return true; }
                sender.sendMessage(ChatColor.GOLD + "Map: " + ChatColor.WHITE + m.wedges + " teams, seed " + m.seed + ", " + m.blocks.size()
                        + " blocks, radius " + m.mapRadius + ", mid r" + m.castleRadius + ", y " + m.minY + ".." + m.maxY);
                sender.sendMessage(ChatColor.GOLD + "Chests: " + ChatColor.WHITE + game.map.chestCounts() + ", " + game.map.featureSummary()
                        + ", spawns " + m.spawns.size() + ", team markers " + m.teamMarkers.size());
                sender.sendMessage(ChatColor.GOLD + "Rings: " + ChatColor.WHITE + m.rings);
                if (!m.notes.isEmpty()) sender.sendMessage(ChatColor.GOLD + "Notes: " + ChatColor.WHITE + m.notes);
                Settings s = Settings.load(getConfig(), getLogger());
                BorderSchedule b = s.border(m, getLogger());
                StringBuilder sb = new StringBuilder(ChatColor.GOLD + "Border: " + ChatColor.WHITE);
                for (int t : new int[]{0, 360, 420, 540, 600, 780, 930, 1020, 1080}) sb.append(WizardBattleGame.fmt(t)).append("=").append((int) Math.round(b.radiusAt(t)))
                        .append(" (").append(String.format(Locale.ROOT, "%.1f", b.damageAt(t))).append("/s) ");
                sender.sendMessage(sb.toString());
            }
            case "loot" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                String type = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "spawn";
                com.mcm.games.skybattle.loot.Loot.Table lt = com.mcm.games.skybattle.loot.Loot.TABLES.get(type);
                if (lt == null) { sender.sendMessage(ChatColor.RED + "No table '" + type + "'. Tables: " + com.mcm.games.skybattle.loot.Loot.TABLES.keySet()); return true; }
                Inventory inv = Bukkit.createInventory(null, 27, "Loot roll: " + type);
                for (com.mcm.games.skybattle.loot.Loot.Stack st : com.mcm.games.skybattle.loot.Loot.roll(lt, new Random())) inv.addItem(game.loot.item(st));
                p.openInventory(inv);
            }
            case "clear" -> {
                if (game.active()) { sender.sendMessage(ChatColor.RED + "A game is running."); return true; }
                game.map.wipe(() -> sender.sendMessage(ChatColor.GREEN + "Wizard Battle map wiped."));
            }
            case "respawn", "revive" -> {
                if (args.length < 2) { sender.sendMessage(ChatColor.RED + "Usage: /wzb respawn <player> [force]"); return true; }
                Player target = org.bukkit.Bukkit.getPlayerExact(args[1]);
                if (target == null) { sender.sendMessage(ChatColor.RED + "Player not online: " + args[1]); return true; }
                boolean force = args.length >= 3 && args[2].equalsIgnoreCase("force");
                String refused = game.adminRespawn(target, force);
                sender.sendMessage(refused == null ? ChatColor.GREEN + "Respawned " + target.getName() + " on their island." : ChatColor.RED + refused);
            }
            case "reload" -> {
                reloadConfig();
                sender.sendMessage(ChatColor.GREEN + "Reloaded config. Applies from the next game.");
            }
            default -> sender.sendMessage(ChatColor.RED + "Unknown subcommand. /wzb for help.");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("build", "tp", "info", "loot", "clear", "reload")) if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("loot")) {
            for (String k : com.mcm.games.skybattle.loot.Loot.TABLES.keySet())
                if (k.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(k);
        }
        return out;
    }
}
