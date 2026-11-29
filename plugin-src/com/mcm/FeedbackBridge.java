package com.mcm;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.RandomAccessFile;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Live feedback bridge (owner request 2026-11-29): /pfb and /gfb from allow-listed players are handed to a Claude Code
 * session on the same PC through two files, and Claude answers in game. No network, no API: just files.
 *
 * <pre>
 * feedback/live.yml          enabled + allow-listed player names (re-read on every use, no restart needed)
 * feedback/to_claude.jsonl   server -> Claude: {"id","type":"feedback"|"approve"|"reject"|"reply",...}
 * feedback/to_server.jsonl   Claude -> server, one JSON object per line:
 *   {"type":"say","id":3,"text":"..."}                      chat line to allow-listed players
 *   {"type":"status","text":"..."}                          boss bar for players watching (empty text = hide)
 *   {"type":"propose","id":3,"summary":"...","commands":[...],"restart":false}
 *                                                           ask for approval; commands run only after /pfb approve
 *   {"type":"done","id":3,"text":"..."}                     close an item
 * </pre>
 *
 * Safety: only allow-listed names can trigger it or approve. Approved commands must match a strict whitelist
 * (fill / setblock / clone, optionally wrapped in "execute in &lt;world&gt; run"), with no NBT and no command blocks.
 * Code changes are never run by the server: Claude edits the repo and they apply at the next restart.
 */
final class FeedbackBridge {
    private static final Pattern SAFE_CMD = Pattern.compile(
            "^(execute in [a-z0-9_.\\-]+:[a-z0-9_./\\-]+ run )?(fill|setblock|clone) [a-z0-9_:~^ .\\-\\[\\]=,]+$");
    private static final int MAX_COMMANDS = 400;

    private final MinecraftMondayPlugin plugin;
    private final File dir, liveFile, toClaude, toServer, idFile;
    private long readPos;
    private BukkitTask poll;
    private final Map<Integer, Proposal> pending = new LinkedHashMap<>();
    private final Set<UUID> watchers = new HashSet<>();
    private final BossBar bar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
    private boolean barShown;

    private record Proposal(int id, String summary, List<String> commands, boolean restart, List<Ghost> ghosts) { }
    /** One previewed block: shown only to listed players (client-side), real world untouched until approval. */
    private record Ghost(org.bukkit.World world, int x, int y, int z, org.bukkit.block.data.BlockData data) { }
    private static final int MAX_GHOSTS = 8192, GHOSTS_PER_TICK = 48;
    private static final Pattern ABS = Pattern.compile(
            "^(?:execute in ([a-z0-9_.\\-]+:[a-z0-9_./\\-]+) run )?(setblock|fill) (-?\\d+) (-?\\d+) (-?\\d+)(?: (-?\\d+) (-?\\d+) (-?\\d+))? ([a-z0-9_:]+(?:\\[[a-z0-9_=,]*\\])?)(?: (replace|destroy|keep|hollow|outline).*)?$");

    FeedbackBridge(MinecraftMondayPlugin plugin) {
        this.plugin = plugin;
        this.dir = new File(plugin.getDataFolder(), "feedback");
        this.liveFile = new File(dir, "live.yml");
        this.toClaude = new File(dir, "to_claude.jsonl");
        this.toServer = new File(dir, "to_server.jsonl");
        this.idFile = new File(dir, "live-next-id.txt");
    }

    void start() {
        try {
            if (!dir.isDirectory()) dir.mkdirs();
            if (!liveFile.exists()) {
                YamlConfiguration y = new YamlConfiguration();
                y.options().setHeader(List.of(
                        "Live feedback: /pfb and /gfb from these players go to Claude on the server PC, and Claude replies in game.",
                        "Names are case-insensitive. Edits apply immediately (no restart)."));
                y.set("enabled", true);
                y.set("players", new ArrayList<String>());
                y.save(liveFile);
            }
            if (!toServer.exists()) toServer.createNewFile();
            readPos = toServer.length();          // never replay old lines after a restart
        } catch (Exception e) {
            plugin.getLogger().warning("live feedback: setup failed: " + e);
        }
        poll = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::pollInbox, 20L, 10L);
    }

    void stop() {
        if (poll != null) poll.cancel();
        for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(bar);
    }

    // ------------------------------------------------------------------ allow list

    private YamlConfiguration live() { return YamlConfiguration.loadConfiguration(liveFile); }

    boolean allowed(Player p) {
        YamlConfiguration y = live();
        if (!y.getBoolean("enabled", true)) return false;
        for (String n : y.getStringList("players")) if (n.equalsIgnoreCase(p.getName())) return true;
        return false;
    }

    private List<Player> allowedOnline() {
        List<Player> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) if (allowed(p)) out.add(p);
        return out;
    }

    // ------------------------------------------------------------------ server -> Claude

    /** Called by FeedbackLog after a /pfb or /gfb was saved. Returns the live id, or -1 if not live. */
    int submit(Player p, Map<String, Object> row) {
        if (!allowed(p)) return -1;
        int id = nextId();
        Map<String, Object> ev = new LinkedHashMap<>();
        ev.put("id", id);
        ev.put("type", "feedback");
        ev.putAll(row);
        append(ev);
        p.sendMessage(ChatColor.LIGHT_PURPLE + "[Claude #" + id + "] " + ChatColor.GRAY
                + "Sent live. Replies appear here; " + ChatColor.WHITE + "/pfb watch" + ChatColor.GRAY + " shows what Claude is doing.");
        return id;
    }

    /** /pfb approve|reject|reply|watch|pending ... Returns true if the args were a bridge sub-command. */
    boolean subCommand(Player p, String[] args) {
        if (args.length == 0) return false;
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (!Set.of("approve", "reject", "reply", "watch", "pending").contains(sub)) return false;
        if (!allowed(p)) {
            p.sendMessage(ChatColor.RED + "You are not on the live feedback list.");
            return true;
        }
        switch (sub) {
            case "watch" -> {
                if (watchers.remove(p.getUniqueId())) { p.hideBossBar(bar); p.sendMessage(ChatColor.GRAY + "Live status bar hidden."); }
                else { watchers.add(p.getUniqueId()); if (barShown) p.showBossBar(bar); p.sendMessage(ChatColor.GRAY + "Live status bar on (it shows while Claude is working)."); }
            }
            case "pending" -> {
                if (pending.isEmpty()) p.sendMessage(ChatColor.GRAY + "Nothing waiting for approval.");
                for (Proposal pr : pending.values()) { announce(pr, List.of(p)); show(pr, List.of(p)); }
            }
            case "approve", "reject" -> {
                Integer id = args.length > 1 ? parseId(args[1]) : null;
                if (id == null) { p.sendMessage(ChatColor.YELLOW + "Usage: /pfb " + sub + " <id>"); return true; }
                Proposal pr = pending.remove(id);
                if (pr == null) { p.sendMessage(ChatColor.YELLOW + "No proposal #" + id + " is waiting."); return true; }
                String reason = args.length > 2 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length)) : "";
                Map<String, Object> ev = new LinkedHashMap<>();
                ev.put("id", id);
                ev.put("type", sub);
                ev.put("player", p.getName());
                ev.put("time", Instant.now().toString());
                if (!reason.isEmpty()) ev.put("message", reason);
                unshow(pr);
                if (sub.equals("approve")) {
                    int ran = runCommands(pr, p);
                    if (!pr.ghosts().isEmpty()) applied.put(id, pr.ghosts());
                    ev.put("commandsRun", ran);
                    broadcast(ChatColor.LIGHT_PURPLE + "[Claude #" + id + "] " + ChatColor.GREEN + p.getName() + " approved"
                            + (pr.commands().isEmpty() ? "" : " (" + ran + " block command" + (ran == 1 ? "" : "s") + " applied)")
                            + (pr.restart() ? ChatColor.GRAY + ". Code part applies at the next restart." : "."));
                } else {
                    broadcast(ChatColor.LIGHT_PURPLE + "[Claude #" + id + "] " + ChatColor.RED + p.getName() + " rejected it"
                            + (reason.isEmpty() ? "." : ": " + ChatColor.WHITE + reason));
                }
                append(ev);
            }
            case "reply" -> {
                Integer id = args.length > 2 ? parseId(args[1]) : null;
                if (id == null) { p.sendMessage(ChatColor.YELLOW + "Usage: /pfb reply <id> <message>"); return true; }
                Map<String, Object> ev = new LinkedHashMap<>();
                ev.put("id", id);
                ev.put("type", "reply");
                ev.put("player", p.getName());
                ev.put("time", Instant.now().toString());
                ev.put("message", String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
                append(ev);
                p.sendMessage(ChatColor.LIGHT_PURPLE + "[Claude #" + id + "] " + ChatColor.GRAY + "Reply sent.");
            }
        }
        return true;
    }

    private int runCommands(Proposal pr, Player approver) {
        int ran = 0;
        for (String c : pr.commands()) {
            try {
                if (Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c)) ran++;
            } catch (Throwable t) {
                plugin.getLogger().warning("live feedback #" + pr.id() + ": command failed: " + c + " (" + t + ")");
            }
        }
        plugin.getLogger().info("live feedback #" + pr.id() + " approved by " + approver.getName() + ": ran " + ran + "/" + pr.commands().size());
        return ran;
    }

    // ------------------------------------------------------------------ Claude -> server

    private void pollInbox() {
        List<String> lines = new ArrayList<>();
        try {
            long len = toServer.length();
            if (len < readPos) readPos = 0;                 // file was truncated
            if (len == readPos) return;
            try (RandomAccessFile raf = new RandomAccessFile(toServer, "r")) {
                raf.seek(readPos);
                byte[] buf = new byte[(int) Math.min(len - readPos, 1 << 20)];
                raf.readFully(buf);
                String chunk = new String(buf, StandardCharsets.UTF_8);
                int last = chunk.lastIndexOf('\n');
                if (last < 0) return;                       // wait for a whole line
                readPos += chunk.substring(0, last + 1).getBytes(StandardCharsets.UTF_8).length;
                for (String l : chunk.substring(0, last).split("\n")) if (!l.isBlank()) lines.add(l.trim());
            }
        } catch (Exception e) {
            plugin.getLogger().warning("live feedback: read failed: " + e);
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> { for (String l : lines) handle(l); });
    }

    private void handle(String line) {
        JsonObject o;
        try { o = JsonParser.parseString(line).getAsJsonObject(); }
        catch (Exception e) { plugin.getLogger().warning("live feedback: bad line from Claude: " + line); return; }
        String type = str(o, "type");
        int id = o.has("id") ? o.get("id").getAsInt() : 0;
        String tag = ChatColor.LIGHT_PURPLE + "[Claude" + (id > 0 ? " #" + id : "") + "] " + ChatColor.WHITE;
        switch (type) {
            case "say" -> broadcast(tag + str(o, "text"));
            case "done" -> {
                broadcast(tag + ChatColor.GREEN + "Done: " + ChatColor.WHITE + str(o, "text"));
                status("");
                doneEffects(id, o);
            }
            case "status" -> status(str(o, "text"));
            case "propose" -> {
                List<String> cmds = new ArrayList<>();
                List<String> refused = new ArrayList<>();
                JsonArray arr = o.has("commands") && o.get("commands").isJsonArray() ? o.getAsJsonArray("commands") : new JsonArray();
                for (JsonElement el : arr) {
                    String c = el.getAsString().trim();
                    if (c.startsWith("/")) c = c.substring(1);
                    if (cmds.size() < MAX_COMMANDS && SAFE_CMD.matcher(c).matches() && !c.contains("command_block")) cmds.add(c);
                    else refused.add(c);
                }
                if (!refused.isEmpty())
                    plugin.getLogger().warning("live feedback #" + id + ": refused " + refused.size() + " unsafe command(s), first: " + refused.get(0));
                Proposal pr = new Proposal(id, str(o, "summary"), cmds, o.has("restart") && o.get("restart").getAsBoolean(), ghosts(cmds));
                Proposal old = pending.put(id, pr);
                if (old != null) unshow(old);
                announce(pr, allowedOnline());
                show(pr, allowedOnline());
                if (!refused.isEmpty()) broadcast(tag + ChatColor.RED + refused.size() + " command(s) were refused as unsafe and left out.");
            }
            default -> plugin.getLogger().warning("live feedback: unknown type '" + type + "'");
        }
    }

    private void announce(Proposal pr, Collection<Player> to) {
        Component head = Component.text("[Claude #" + pr.id() + "] ", NamedTextColor.LIGHT_PURPLE)
                .append(Component.text("Proposal: ", NamedTextColor.GOLD))
                .append(Component.text(pr.summary(), NamedTextColor.WHITE));
        String what = (pr.commands().isEmpty() ? "" : pr.commands().size() + " block change(s), applied live on approval")
                + (pr.commands().isEmpty() || !pr.restart() ? "" : " + ")
                + (pr.restart() ? "code change (next restart)" : "");
        Component buttons = Component.text("   ")
                .append(Component.text("[Approve]", NamedTextColor.GREEN, TextDecoration.BOLD)
                        .clickEvent(ClickEvent.runCommand("/pfb approve " + pr.id()))
                        .hoverEvent(HoverEvent.showText(Component.text("Apply #" + pr.id()))))
                .append(Component.text("  "))
                .append(Component.text("[Reject]", NamedTextColor.RED, TextDecoration.BOLD)
                        .clickEvent(ClickEvent.suggestCommand("/pfb reject " + pr.id() + " "))
                        .hoverEvent(HoverEvent.showText(Component.text("Reject #" + pr.id() + " (add a reason)"))))
                .append(Component.text(what.isEmpty() ? "" : "  " + what, NamedTextColor.GRAY));
        for (Player p : to) { p.sendMessage(head); p.sendMessage(buttons); }
    }

    /** Block positions a proposal would change (absolute setblock/fill only; relative coordinates are not previewed). */
    private List<Ghost> ghosts(List<String> cmds) {
        List<Ghost> out = new ArrayList<>();
        for (String c : cmds) {
            java.util.regex.Matcher m = ABS.matcher(c);
            if (!m.matches()) continue;
            org.bukkit.World w = m.group(1) == null ? Bukkit.getWorlds().get(0)
                    : Bukkit.getWorld(org.bukkit.NamespacedKey.fromString(m.group(1)));
            if (w == null) continue;
            org.bukkit.block.data.BlockData data;
            try { data = Bukkit.createBlockData(m.group(9).contains(":") ? m.group(9) : "minecraft:" + m.group(9)); }
            catch (Exception e) { continue; }
            int x1 = Integer.parseInt(m.group(3)), y1 = Integer.parseInt(m.group(4)), z1 = Integer.parseInt(m.group(5));
            int x2 = m.group(6) == null ? x1 : Integer.parseInt(m.group(6));
            int y2 = m.group(7) == null ? y1 : Integer.parseInt(m.group(7));
            int z2 = m.group(8) == null ? z1 : Integer.parseInt(m.group(8));
            String mode = m.group(10) == null ? "replace" : m.group(10);
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
                    for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                        boolean edge = x == x1 || x == x2 || y == y1 || y == y2 || z == z1 || z == z2;
                        if (mode.equals("outline") && !edge) continue;
                        if (out.size() >= MAX_GHOSTS) return out;
                        out.add(new Ghost(w, x, y, z, mode.equals("hollow") && !edge ? Bukkit.createBlockData(org.bukkit.Material.AIR) : data));
                    }
        }
        return out;
    }

    /** Builds the preview up a few blocks per tick, bottom first, so players watch it appear. */
    private void show(Proposal pr, Collection<Player> to) {
        if (pr.ghosts().isEmpty() || to.isEmpty()) return;
        List<Player> viewers = new ArrayList<>(to);
        final int[] i = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!pending.containsKey(pr.id()) || pending.get(pr.id()) != pr) { task.cancel(); return; }
            for (int n = 0; n < GHOSTS_PER_TICK && i[0] < pr.ghosts().size(); n++, i[0]++) {
                Ghost g = pr.ghosts().get(i[0]);
                org.bukkit.Location l = new org.bukkit.Location(g.world(), g.x(), g.y(), g.z());
                for (Player v : viewers) if (v.isOnline() && v.getWorld().equals(g.world())) v.sendBlockChange(l, g.data());
                if (n == 0 && i[0] % 96 == 0) g.world().spawnParticle(org.bukkit.Particle.END_ROD, l.clone().add(0.5, 0.5, 0.5), 2, 0.2, 0.2, 0.2, 0);
            }
            if (i[0] >= pr.ghosts().size()) task.cancel();
        }, 1L, 1L);
        for (Player v : viewers) v.sendMessage(ChatColor.GRAY + "   Preview: " + pr.ghosts().size()
                + " block(s) shown only to the feedback list. Nothing is changed until someone approves.");
    }

    // ------------------------------------------------------------------ "Claude is done!" + highlight

    /** Approved proposals' block positions, so "done" can highlight what changed. */
    private final Map<Integer, List<Ghost>> applied = new java.util.concurrent.ConcurrentHashMap<>();
    private static final int MAX_HIGHLIGHT = 600, HIGHLIGHT_TICKS = 20 * 40;

    /**
     * Owner request: a big on-screen "Claude is done!" and the changed blocks glowing for a while. Blocks come from the
     * approved proposal with the same id, plus an optional {@code "highlight":[[x,y,z],...]} (+ {@code "world"}) in the
     * done message for changes made another way (e.g. code). Only the live-feedback list sees the glow.
     */
    private void doneEffects(int id, JsonObject o) {
        String text = str(o, "text");
        net.kyori.adventure.title.Title title = net.kyori.adventure.title.Title.title(
                Component.text("Claude is done!", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD),
                Component.text(text.length() > 60 ? text.substring(0, 57) + "..." : text, NamedTextColor.WHITE),
                net.kyori.adventure.title.Title.Times.times(java.time.Duration.ofMillis(250), java.time.Duration.ofMillis(3000), java.time.Duration.ofMillis(700)));
        for (Player p : allowedOnline()) {
            p.showTitle(title);
            p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
        }
        List<int[]> pos = new ArrayList<>();
        org.bukkit.World world = null;
        List<Ghost> gs = applied.remove(id);
        if (gs != null) for (Ghost g : gs) { pos.add(new int[] {g.x(), g.y(), g.z()}); world = g.world(); }
        if (o.has("highlight") && o.get("highlight").isJsonArray()) {
            org.bukkit.World w = o.has("world") ? Bukkit.getWorld(org.bukkit.NamespacedKey.fromString(str(o, "world"))) : null;
            if (w == null && o.has("world")) w = Bukkit.getWorld(str(o, "world"));
            if (w != null) world = w;
            for (JsonElement el : o.getAsJsonArray("highlight")) {
                try { JsonArray a = el.getAsJsonArray(); pos.add(new int[] {a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()}); } catch (Exception ignored) { }
            }
        }
        if (world == null || pos.isEmpty()) return;
        highlight(world, pos);
    }

    private void highlight(org.bukkit.World w, List<int[]> pos) {
        List<org.bukkit.entity.Entity> spawned = new ArrayList<>();
        List<Player> viewers = allowedOnline();
        org.bukkit.block.data.BlockData marker = Bukkit.createBlockData(org.bukkit.Material.LIME_STAINED_GLASS);
        for (int i = 0; i < pos.size() && i < MAX_HIGHLIGHT; i++) {
            int[] b = pos.get(i);
            if (!w.isChunkLoaded(b[0] >> 4, b[2] >> 4)) continue;
            org.bukkit.block.Block blk = w.getBlockAt(b[0], b[1], b[2]);
            boolean air = blk.getType().isAir();
            org.bukkit.block.data.BlockData data = air ? marker : blk.getBlockData();
            float s = air ? 0.5f : 1.04f, off = air ? 0.25f : -0.02f;
            org.bukkit.entity.BlockDisplay d = w.spawn(new org.bukkit.Location(w, b[0], b[1], b[2]), org.bukkit.entity.BlockDisplay.class, e -> {
                e.setBlock(data);
                e.setPersistent(false);
                e.setVisibleByDefault(false);
                e.setGlowing(true);
                e.setGlowColorOverride(org.bukkit.Color.LIME);
                e.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
                e.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(off, off, off),
                        new org.joml.Quaternionf(), new org.joml.Vector3f(s, s, s), new org.joml.Quaternionf()));
            });
            for (Player v : viewers) v.showEntity(plugin, d);
            spawned.add(d);
        }
        if (spawned.isEmpty()) return;
        for (Player v : viewers) v.sendMessage(ChatColor.LIGHT_PURPLE + "[Claude] " + ChatColor.GRAY + "Changed blocks glow green for " + HIGHLIGHT_TICKS / 20 + " s"
                + (pos.size() > MAX_HIGHLIGHT ? " (first " + MAX_HIGHLIGHT + " of " + pos.size() + ")" : "") + ".");
        Bukkit.getScheduler().runTaskLater(plugin, () -> { for (org.bukkit.entity.Entity e : spawned) if (e.isValid()) e.remove(); }, HIGHLIGHT_TICKS);
    }

    /** Puts the real blocks back on every listed player's screen. */
    private void unshow(Proposal pr) {
        for (Ghost g : pr.ghosts()) {
            org.bukkit.Location l = new org.bukkit.Location(g.world(), g.x(), g.y(), g.z());
            org.bukkit.block.data.BlockData real = l.getBlock().getBlockData();
            for (Player v : Bukkit.getOnlinePlayers()) if (v.getWorld().equals(g.world())) v.sendBlockChange(l, real);
        }
    }

    private void status(String text) {
        if (text == null || text.isBlank()) {
            barShown = false;
            for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(bar);
            return;
        }
        bar.name(Component.text("Claude: ", NamedTextColor.LIGHT_PURPLE).append(Component.text(text, NamedTextColor.WHITE)));
        barShown = true;
        for (Player p : Bukkit.getOnlinePlayers()) if (watchers.contains(p.getUniqueId())) p.showBossBar(bar);
    }

    private void broadcast(String msg) { for (Player p : allowedOnline()) p.sendMessage(msg); }

    // ------------------------------------------------------------------ files

    private synchronized int nextId() {
        int id = 1;
        try { if (idFile.exists()) id = Integer.parseInt(Files.readString(idFile.toPath()).trim()); } catch (Exception ignored) { }
        try { Files.writeString(idFile.toPath(), String.valueOf(id + 1)); } catch (Exception e) { plugin.getLogger().warning("live feedback: id file: " + e); }
        return id;
    }

    private void append(Map<String, Object> ev) {
        String line = FeedbackLog.json(ev);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            synchronized (this) {
                try (Writer w = new OutputStreamWriter(new FileOutputStream(toClaude, true), StandardCharsets.UTF_8)) {
                    w.write(line);
                    w.write("\n");
                } catch (Exception e) {
                    plugin.getLogger().warning("live feedback: write failed: " + e);
                }
            }
        });
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
    }

    private static Integer parseId(String s) {
        try { return Integer.parseInt(s.replace("#", "")); } catch (NumberFormatException e) { return null; }
    }
}
