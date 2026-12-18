package com.mcm.games.bingo;

import com.mcm.api.McmApi;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class BingoPlugin extends JavaPlugin {
    private BingoWorld world;
    private BingoGame bingo;
    private BingoGame lockout;
    private NamespacedKey cardKey, toolKey;

    @Override
    public void onEnable() {
        cardKey = new NamespacedKey(this, "bingo_card");
        toolKey = new NamespacedKey(this, "bingo_tool");
        saveDefaultConfig();
        world = new BingoWorld(this);
        world.settings(loadSettings());
        if (loadSettings().cavePack) CavePack.ensureInstalled(this);
        // A leftover folder from a crash/shutdown is not loaded at this point; clear it out and generate a fresh
        // world now (server start). Games never create worlds: each one uses a new area of this world.
        if (world.prepare() == null) getLogger().severe("Could not generate " + BingoWorld.NAME + "; Bingo games will be skipped.");

        bingo = new BingoGame(this, world, false);
        lockout = new BingoGame(this, world, true);
        Bukkit.getPluginManager().registerEvents(bingo, this);
        Bukkit.getPluginManager().registerEvents(lockout, this);
        McmApi.registerGame(this, bingo);
        // Owner (playtest): Lockout Bingo is hidden from the games screen unless switched back on in config.
        if (getConfig().getBoolean("lockout-enabled", false)) McmApi.registerGame(this, lockout);

        PluginCommand top = getCommand("top");
        if (top != null) {
            top.setExecutor((sender, cmd, label, args) -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                if (bingo.handleTop(p) || lockout.handleTop(p)) return true;
                p.sendMessage(BingoGame.txt("§c/top only works during a Bingo game."));
                return true;
            });
        }

        // Admin: /bingo challenges | /bingo testcard <id...> (owner 2026-12-18: tick every challenge off by hand)
        PluginCommand bc = getCommand("bingo");
        if (bc != null) {
            bc.setExecutor((sender, cmd, label, args) -> { bingoCommand(sender, label, args); return true; });
            bc.setTabCompleter((sender, cmd, label, args) -> bingoTab(args));
        }
    }

    private void bingoCommand(CommandSender sender, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        BingoGame live = bingo.hasCard() ? bingo : lockout.hasCard() ? lockout : bingo;
        switch (sub) {
            case "challenges" -> live.listChallenges(sender);
            case "testcard" -> {
                if (args.length < 2) { sender.sendMessage(BingoGame.txt("§cUsage: /" + label + " testcard <challenge_id...>")); return; }
                live.testCard(sender, Arrays.asList(args).subList(1, args.length));
            }
            default -> sender.sendMessage(BingoGame.txt("§7/" + label + " challenges §8- list challenge ids\n§7/" + label
                    + " testcard <id...> §8- replace the running card with these challenges (+ easy items)"));
        }
    }

    private List<String> bingoTab(String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length <= 1) {
            String p = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            for (String s : List.of("challenges", "testcard")) if (s.startsWith(p)) out.add(s);
            return out;
        }
        if (!args[0].equalsIgnoreCase("testcard")) return out;
        String p = args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> already = Arrays.asList(args).subList(1, args.length - 1);
        for (BingoItem c : BingoItem.CHALLENGES) if (c.challenge.startsWith(p) && !already.contains(c.challenge)) out.add(c.challenge);
        return out;
    }

    /** Re-reads config.yml (each game start). */
    Settings loadSettings() {
        try {
            reloadConfig();
            Settings s = Settings.load(getConfig());
            if (world != null) world.settings(s);
            return s;
        } catch (Throwable t) {
            getLogger().warning("Bad config.yml, using defaults: " + t.getMessage());
            return new Settings();
        }
    }

    @Override
    public void onDisable() {
        if (bingo != null) bingo.shutdown();
        if (lockout != null) lockout.shutdown();
        if (world != null) {
            try { world.unloadNow(); } catch (Throwable t) { getLogger().warning("Unload on disable failed: " + t.getMessage()); }
        }
    }

    /** One-shot test card ids already used (owner 2026-12-18); kept in the data folder, never in config.yml (it comes from git). */
    private java.io.File usedTestCardsFile() { return new java.io.File(getDataFolder(), "used-test-cards.txt"); }

    boolean testCardUsed(String id) {
        if (id == null || id.isEmpty()) return true;
        try {
            java.io.File f = usedTestCardsFile();
            if (!f.exists()) return false;
            for (String line : java.nio.file.Files.readAllLines(f.toPath())) if (line.trim().equals(id)) return true;
            return false;
        } catch (java.io.IOException e) {
            getLogger().warning("Could not read used-test-cards.txt (" + e.getMessage() + "); no test card this game.");
            return true;
        }
    }

    void markTestCardUsed(String id) {
        try {
            java.io.File f = usedTestCardsFile();
            if (!f.getParentFile().exists()) f.getParentFile().mkdirs();
            java.nio.file.Files.writeString(f.toPath(), id + System.lineSeparator(), java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (java.io.IOException e) {
            getLogger().warning("Could not record test card id " + id + " in used-test-cards.txt: " + e.getMessage());
        }
    }

    public NamespacedKey cardKey() { return cardKey; }

    public NamespacedKey toolKey() { return toolKey; }
}
