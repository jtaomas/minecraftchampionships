package com.mcm.games.skybattlemcc;

import com.mcm.api.McmApi;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MccSkyBattlePlugin extends JavaPlugin {
    private MccSkyBattleGame game;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        game = new MccSkyBattleGame(this);
        getServer().getPluginManager().registerEvents(new GameListener(game), this);
        PluginCommand cmd = getCommand("sbm");
        if (cmd != null) { cmd.setExecutor(this); cmd.setTabCompleter(this); }
        PluginCommand sm = getCommand("skymart");
        if (sm != null) sm.setExecutor(this);
        McmApi.registerGame(this, game);
        try { game.map.ensureWorld(); } catch (Throwable t) { getLogger().warning("Sky Battle: could not create world: " + t); }
        getLogger().info("Sky Battle (MCC 1:1, id mccskybattle) ready on the McmSkyBattle map generator");
    }

    @Override
    public void onDisable() {
        if (game != null) {
            try { game.stop(); } catch (Throwable t) { getLogger().warning("Error stopping Sky Battle: " + t); }
        }
        McmApi.unregisterAll(this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("skymart")) {
            if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
            if (!game.active() || game.map.world() == null || p.getWorld() != game.map.world()) { p.sendMessage(ChatColor.RED + "Skymart is only open during Sky Battle."); return true; }
            game.skymart.open(p);
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(ChatColor.GOLD + "Sky Battle admin: " + ChatColor.YELLOW + "/sbm build [teams] [seed]" + ChatColor.GRAY + " preview map, "
                    + ChatColor.YELLOW + "/sbm tp, info, map, clear, reload");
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
                } catch (NumberFormatException e) { sender.sendMessage(ChatColor.RED + "Usage: /sbm build [teams] [seed]"); return true; }
                game.adminBuild(p, wedges, seed);
            }
            case "tp" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (game.map.world() == null) { sender.sendMessage(ChatColor.RED + "World missing."); return true; }
                p.teleport(game.map.overview());
            }
            case "info" -> {
                MapModel m = game.map.model();
                if (m == null) { sender.sendMessage(ChatColor.GRAY + "No map built yet (/sbm build)."); return true; }
                sender.sendMessage(ChatColor.GOLD + "Map: " + ChatColor.WHITE + m.wedges + " teams, seed " + m.seed + ", " + m.blocks.size()
                        + " blocks, radius " + m.mapRadius + ", mid r" + m.castleRadius + ", y " + m.minY + ".." + m.maxY + ", centre top y " + m.castleY);
                sender.sendMessage(ChatColor.GOLD + "Barrels: " + ChatColor.WHITE + game.map.chestCounts() + ", spawns " + m.spawns.size());
            }
            case "give" -> {
                if (args.length < 4) { sender.sendMessage(ChatColor.RED + "Usage: /sbm give <player> <gold> <diamonds>"); return true; }
                Player t = org.bukkit.Bukkit.getPlayerExact(args[1]);
                if (t == null) { sender.sendMessage(ChatColor.RED + "Not online."); return true; }
                try {
                    game.skymart.add(t.getUniqueId(), Integer.parseInt(args[2]), Integer.parseInt(args[3]));
                    int[] w = game.skymart.walletOf(t.getUniqueId());
                    sender.sendMessage(ChatColor.GREEN + "Wallet of " + t.getName() + ": " + w[0] + " team gold, " + w[1] + " team diamonds.");
                } catch (NumberFormatException e) { sender.sendMessage(ChatColor.RED + "Numbers please."); }
            }
            case "clear" -> {
                if (game.active()) { sender.sendMessage(ChatColor.RED + "A game is running."); return true; }
                game.map.wipe(() -> sender.sendMessage(ChatColor.GREEN + "Sky Battle map wiped."));
            }
            case "map" -> {
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.GOLD + "Sky Battle map: " + ChatColor.WHITE + getConfig().getString("map.layout", "rotate")
                            + ChatColor.GRAY + "  (/sbm map <" + String.join("|", MapWorld.LAYOUTS) + ">)");
                    return true;
                }
                String l = args[1].toLowerCase(Locale.ROOT);
                if (!MapWorld.LAYOUTS.contains(l)) { sender.sendMessage(ChatColor.RED + "Maps: " + String.join(", ", MapWorld.LAYOUTS)); return true; }
                getConfig().set("map.layout", l);
                saveConfig();
                sender.sendMessage(ChatColor.GREEN + "Sky Battle map set to " + l + ". Applies from the next game / build.");
            }
            case "reload" -> {
                reloadConfig();
                sender.sendMessage(ChatColor.GREEN + "Reloaded config. Applies from the next game.");
            }
            default -> sender.sendMessage(ChatColor.RED + "Unknown subcommand. /sbm for help.");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1 && command.getName().equalsIgnoreCase("sbm")) {
            for (String s : List.of("build", "tp", "info", "map", "clear", "reload")) if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
        } else if (args.length == 2 && command.getName().equalsIgnoreCase("sbm") && args[0].equalsIgnoreCase("map")) {
            for (String s : MapWorld.LAYOUTS) if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
        }
        return out;
    }
}
