package com.mcm.api;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;

/**
 * Shared event-presentation helpers (titles, countdowns, sounds, fireworks, team colours, placements)
 * so every MCC game looks and sounds the same. Since core 3.2.0.
 *
 * <p><b>Threading:</b> every method must be called on the server main thread.
 * <p><b>Text:</b> all strings are legacy-formatted with section-sign codes (use {@link ChatColor}, e.g.
 * {@code ChatColor.RED + "Hi"}). {@code null} strings are treated as empty.
 * <p><b>Player collections:</b> collections are copied when a method schedules work, and players that
 * went offline in the meantime are skipped, so passing {@code ctx.participants()} or
 * {@code Bukkit.getOnlinePlayers()} is always safe.
 * <p><b>Fireworks:</b> every firework spawned here is tagged {@link #FX_TAG}, explodes instantly and
 * never deals damage or knockback (the core cancels damage from tagged fireworks in every world, even
 * during external games).
 */
public final class McmFx {
    private McmFx() {}

    /** Scoreboard tag put on every firework spawned by McmFx. The core cancels all damage from entities with this tag. */
    public static final String FX_TAG = "mcm_fx";

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    // =====================================================================================
    // Titles, action bars, sounds
    // =====================================================================================

    /** MCC's HUD font from the server pack ({@code mcc:hud}); titles and action bars use it for players who have the pack. */
    public static final net.kyori.adventure.key.Key HUD_FONT = net.kyori.adventure.key.Key.key("mcc", "hud");

    /** The component in MCC's HUD font when this player has the server pack, unchanged otherwise. */
    public static Component hudFont(Player p, Component c) {
        return hasPack(p) && c != null ? c.font(HUD_FONT) : c;
    }

    /** mcc:hud advances (hud.ttf at size 7, measured), for ' '..'~'. */
    private static final String HUD_CHARS = " !\"#$%&'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`{|}~";
    private static final int[] HUD_W = {4, 2, 4, 6, 6, 6, 6, 2, 3, 3, 4, 6, 3, 5, 2, 6, 5, 4, 5, 5, 5, 5, 5, 5, 5, 5, 2, 3, 4, 5, 4, 5, 6, 6, 6, 6, 6, 5, 5, 6, 6, 6, 6, 5, 5, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 3, 6, 3, 6, 5, 3, 4, 2, 4, 5};

    /**
     * Width in GUI pixels of text in the mcc:hud font. owner 2026-12-01: mcc:hud now draws the normal Minecraft font
     * (the pack's hud.ttf was hard to read), so this is the vanilla default-font advance. @since 3.7.0
     */
    public static int hudWidth(String s) {
        int w = 0;
        if (s == null) return 0;
        for (int i = 0; i < s.length(); i++) {
            w += switch (s.charAt(i)) {
                case '!', '\'', ',', '.', ':', ';', 'i', '|' -> 2;
                case '`', 'l' -> 3;
                case ' ', 'I', 't', '[', ']' -> 4;
                case '"', '(', ')', '*', '<', '>', 'f', 'k', '{', '}' -> 5;
                case '@', '~' -> 7;
                default -> 6;
            };
        }
        return w;
    }

    /** Width in GUI pixels of upper-case text in the callout fonts (still hud.ttf at half size x2). */
    public static int calloutWidth(String s) {
        int w = 0;
        if (s == null) return 0;
        for (int i = 0; i < s.length(); i++) {
            int k = HUD_CHARS.indexOf(Character.toUpperCase(s.charAt(i)));
            w += k < 0 ? 6 : HUD_W[k];
        }
        return w;
    }

    // ---- top bar plate (font mcc:bar from resourcepack/src/overlay_pvp.py; HUD audit #5) ----
    /** Font with the plate / strip / fill-line pieces and exact spaces used by {@link #topBar} and {@link #plate}. */
    public static final net.kyori.adventure.key.Key BAR_FONT = net.kyori.adventure.key.Key.key("mcc", "bar");
    private static final char PLATE0 = '', LINE0 = '', NEG0 = '', POS0 = '', STRIP0 = '';

    /**
     * MCC's top timer [frames BB21519, BB22106, SoTbar]: a dark translucent plate behind {@code LABEL: 00:20} (label
     * white, time yellow, pixel font) with a thin fill line along the plate's bottom edge. For a boss bar name; only
     * for players with the pack. {@code seconds < 0} shows the label alone (yellow); {@code progress < 0} = no line.
     * @since 3.7.0
     */
    public static Component topBar(String label, int seconds, float progress, net.kyori.adventure.text.format.TextColor fill) {
        String time = seconds < 0 ? "" : String.format(java.util.Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
        Component text = seconds < 0 ? Component.text(label, net.kyori.adventure.text.format.NamedTextColor.YELLOW).font(HUD_FONT)
                : Component.text(label + ": ", net.kyori.adventure.text.format.NamedTextColor.WHITE).font(HUD_FONT)
                .append(Component.text(time, net.kyori.adventure.text.format.NamedTextColor.YELLOW).font(HUD_FONT));
        int tw = hudWidth(seconds < 0 ? label : label + ": " + time);
        return plate(text, tw, net.kyori.adventure.text.format.NamedTextColor.BLACK, false, 6, progress, fill);
    }

    /**
     * {@code content} (of {@code contentWidth} px, e.g. {@link #hudWidth}) centred on a plate {@code pad} px wider on
     * each side. {@code solid} = the opaque strip (e.g. Dodgebolt's red FINAL DUEL banner) instead of the translucent
     * plate; {@code plateColor} tints it. Optional fill line ({@code progress} 0..1, negative = none). The total advance
     * is the plate width, so vanilla centring (boss bar, title, action bar) holds. @since 3.7.0
     */
    public static Component plate(Component content, int contentWidth, net.kyori.adventure.text.format.TextColor plateColor,
                                  boolean solid, int pad, float progress, net.kyori.adventure.text.format.TextColor fill) {
        // content without its own font would inherit mcc:bar (plate pieces only) and draw as missing-glyph boxes
        if (content != null && content.font() == null) content = content.font(net.kyori.adventure.key.Key.key("minecraft", "default"));
        int w = Math.max(1, Math.min(511, contentWidth + 2 * pad));
        int line = progress < 0 ? 0 : Math.round(w * Math.max(0f, Math.min(1f, progress)));
        Component out = Component.text(pieces(solid ? STRIP0 : PLATE0, w) + space(-w), plateColor).font(BAR_FONT);
        if (line > 0) out = out.append(Component.text(pieces(LINE0, line) + space(-line),
                fill == null ? net.kyori.adventure.text.format.NamedTextColor.YELLOW : fill).font(BAR_FONT));
        return out.append(Component.text(space(pad), net.kyori.adventure.text.format.NamedTextColor.WHITE).font(BAR_FONT))
                .append(content)
                .append(Component.text(space(w - pad - contentWidth), net.kyori.adventure.text.format.NamedTextColor.WHITE).font(BAR_FONT));
    }

    /** Glyphs of widths 1,2,4..256 adding up to {@code px}; each is followed by -1 px (a bitmap glyph advances width + 1). */
    private static String pieces(char base, int px) {
        StringBuilder sb = new StringBuilder();
        for (int k = 8; k >= 0; k--) if ((px & (1 << k)) != 0) sb.append((char) (base + k)).append(NEG0);
        return sb.toString();
    }

    /** Exact horizontal shift from the mcc:bar space glyphs (any total; negative = left). @since 3.7.0 */
    public static String space(int px) {
        StringBuilder sb = new StringBuilder();
        char base = px < 0 ? NEG0 : POS0;
        int n = Math.abs(px);
        while (n >= 512) { sb.append((char) (base + 8)).append((char) (base + 8)); n -= 512; }
        for (int k = 8; k >= 0; k--) if ((n & (1 << k)) != 0) sb.append((char) (base + k));
        return sb.toString();
    }

    /** Converts a legacy section-sign string to an Adventure component (null-safe). */
    public static Component text(String legacy) {
        return LEGACY.deserialize(legacy == null ? "" : legacy);
    }

    /**
     * Shows a title to one player. Timings are in ticks.
     */
    public static void title(Player p, String title, String subtitle, int fadeInTicks, int stayTicks, int fadeOutTicks) {
        if (p == null || !p.isOnline()) return;
        p.showTitle(Title.title(hudFont(p, text(title)), hudFont(p, text(subtitle)), Title.Times.times(
                Duration.ofMillis(Math.max(0, fadeInTicks) * 50L),
                Duration.ofMillis(Math.max(0, stayTicks) * 50L),
                Duration.ofMillis(Math.max(0, fadeOutTicks) * 50L))));
    }

    /** Shows a title to every player in the collection. Timings are in ticks. */
    public static void title(Collection<? extends Player> players, String title, String subtitle, int fadeInTicks, int stayTicks, int fadeOutTicks) {
        if (players == null) return;
        for (Player p : new ArrayList<>(players)) title(p, title, subtitle, fadeInTicks, stayTicks, fadeOutTicks);
    }

    /**
     * Big "map name" style title card: slow fade in, ~3.5 s on screen, slow fade out (about 1 s in admin fast-test mode), plus a soft
     * amethyst chime. Example: {@code titleCard(ctx.participants(), "§b§lFrozen Harbour", "§7An icy dockyard")}.
     * If the title has no colour code it is shown gold and bold.
     */
    public static void titleCard(Collection<? extends Player> players, String title, String subtitle) {
        String t = title == null ? "" : title;
        if (!t.startsWith(String.valueOf(ChatColor.COLOR_CHAR))) t = ChatColor.GOLD + "" + ChatColor.BOLD + t;
        String s = subtitle == null ? "" : subtitle;
        if (!s.isEmpty() && !s.startsWith(String.valueOf(ChatColor.COLOR_CHAR))) s = ChatColor.GRAY + s;
        if (Waits.fast()) title(players, t, s, 4, 12, 4); // fast-test mode: ~1 s
        else title(players, t, s, 12, 70, 20);
        sound(players, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.8f);
        sound(players, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.6f, 1.2f);
    }

    /**
     * Shows an Adventure title to one player in MCC's HUD font (games that build {@link Title}s themselves route them
     * through here so every title is in the same font; HUD audit #2). @since 3.7.0
     */
    public static void title(Player p, Title t) {
        if (p == null || !p.isOnline() || t == null) return;
        p.showTitle(Title.title(hudFont(p, t.title()), hudFont(p, t.subtitle()), t.times()));
    }

    /** Adventure action bar in MCC's HUD font (see {@link #title(Player, Title)}). @since 3.7.0 */
    public static void actionBar(Player p, Component message) {
        if (p == null || !p.isOnline() || message == null) return;
        p.sendActionBar(hudFont(p, message));
    }

    /**
     * One frame of MCC's countdown [frames PT1810, AR-clouds2 01]: the label as the big title in aqua
     * ({@code Starting in}, {@code Chaos begins in}, ...) and the number small underneath as {@code > 3 <}.
     * No colours per number. For games that run their own countdown loop; {@link #countdown} uses it too. @since 3.7.0
     */
    public static void countdownTitle(Collection<? extends Player> players, String label, int n) {
        title(players, ChatColor.AQUA + countdownLabel(label), ChatColor.YELLOW + "> " + ChatColor.WHITE + n + ChatColor.YELLOW + " <", 0, 22, 2);
    }

    /** "Starting in" unless the game's text is itself a countdown label ("Chaos begins in..."). */
    static String countdownLabel(String text) {
        String plain = text == null ? "" : ChatColor.stripColor(text).trim();
        while (plain.endsWith(".")) plain = plain.substring(0, plain.length() - 1).trim();
        return plain.toLowerCase(java.util.Locale.ROOT).endsWith(" in") ? plain : "Starting in";
    }

    /**
     * MCC "Round Over!" banner (red title, seen in Rocket Spleef Rush, Dodgebolt, HITW: ANIMATIONS.md G2/G4/G8) for
     * everyone in {@code players}; MCC puts "NEXT ROUND IN" on the HUD, so the optional subtitle stays small.
     * @since 2026-12-15
     */
    public static void roundOver(Collection<? extends Player> players, String subtitleOrNull) {
        title(players, ChatColor.RED + "" + ChatColor.BOLD + "Round Over!", subtitleOrNull == null ? "" : subtitleOrNull, 2, 40, 10);
        if (players != null) packSound(players, "mcc.music.round_end", 0.6f, 1f);   // owner 2026-12-15: MCC round end music (pack only)
    }

    /** Sends an action-bar message to one player. */
    public static void actionBar(Player p, String message) {
        if (p == null || !p.isOnline()) return;
        p.sendActionBar(hudFont(p, text(message)));
    }

    /** Sends an action-bar message to every player in the collection. */
    public static void actionBar(Collection<? extends Player> players, String message) {
        if (players == null) return;
        for (Player p : new ArrayList<>(players)) actionBar(p, message);
    }

    /** Plays a sound to each player at their own position (only they hear it). */
    public static void sound(Collection<? extends Player> players, Sound sound, float volume, float pitch) {
        if (players == null || sound == null) return;
        for (Player p : new ArrayList<>(players)) sound(p, sound, volume, pitch);
    }

    /** Plays a sound to one player at their own position (only they hear it). */
    // ---- server resource pack sounds (keys "mcc.*" from the Block Showdown pack) ----
    private static final java.util.Set<java.util.UUID> PACK = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Core only: records whether this player's client has the server pack loaded. */
    public static void packLoaded(java.util.UUID id, boolean loaded) { if (loaded) PACK.add(id); else PACK.remove(id); }

    /** True when the player's client has the server resource pack (so "mcc.*" sounds are audible). */
    public static boolean hasPack(Player p) { return p != null && PACK.contains(p.getUniqueId()); }

    private static volatile java.util.function.BiFunction<Player, Boolean, Component> heads;

    /** Core only (owner 2026-12-16): draws player heads for {@link #head}. */
    public static void headRenderer(java.util.function.BiFunction<Player, Boolean, Component> r) { heads = r; }

    /**
     * owner 2026-12-16: an 8 x 8 player head for HUD lines (boss bars, sidebar): the player's real skin face (pack font
     * mcc:pos, 64 coloured 1 px glyphs, the same on every client 1.21.1 .. 26.3), a dull skull when {@code dead}, a person
     * in the team colour while the skin is still loading. Net advance 9 GUI px, sits like an 8 px icon on the text line.
     * Null when it cannot be drawn (no core, an older pack): use your own glyph then. Pack players only.
     */
    public static Component head(Player p, boolean dead) {
        java.util.function.BiFunction<Player, Boolean, Component> r = heads;
        if (r == null || p == null) return null;
        try { return r.apply(p, dead); } catch (RuntimeException e) { return null; }
    }

    /** Plays a pack sound (e.g. "mcc.go") to one player if they have the pack. Returns false if they do not. */
    public static boolean packSound(Player p, String key, float volume, float pitch) {
        // The kill sound is now built by the core (CoinFeedback: award ding + orb) when addKillCoins runs. Games still call
        // packSound("mcc.kill") + a vanilla fallback; swallow both so the old custom kill sample no longer muddies it.
        if ("mcc.kill".equals(key)) return true;
        if (!hasPack(p) || !p.isOnline()) return false;
        p.playSound(p.getLocation(), "minecraft:" + key, org.bukkit.SoundCategory.MASTER, volume, pitch);
        return true;
    }

    /** Pack sound for those who have the pack; everyone else is returned so the caller can play a vanilla fallback. */
    public static List<Player> packSound(Collection<? extends Player> players, String key, float volume, float pitch) {
        List<Player> without = new ArrayList<>();
        if (players == null) return without;
        for (Player p : players) if (!packSound(p, key, volume, pitch)) without.add(p);
        return without;
    }

    public static void sound(Player p, Sound sound, float volume, float pitch) {
        if (p == null || sound == null || !p.isOnline()) return;
        p.playSound(p.getLocation(), sound, volume, pitch);
    }

    /** Plays a sound in the world at a location (everyone nearby hears it). */
    public static void soundAt(Location loc, Sound sound, float volume, float pitch) {
        if (loc == null || loc.getWorld() == null || sound == null) return;
        loc.getWorld().playSound(loc, sound, volume, pitch);
    }

    // =====================================================================================
    // Countdown
    // =====================================================================================

    /**
     * MCC countdown: shows {@code seconds}, {@code seconds-1} ... {@code 1} one second apart as an aqua
     * {@code Starting in} title over a small {@code > n <} (see {@link #countdownTitle}; a subtitle that is itself a
     * label such as "Chaos begins in..." replaces "Starting in", any other subtitle is not shown) with a rising tick,
     * then clears the title (MCC shows no "GO!", ANIMATIONS C5) with the release sound, then runs {@code onGo}
     * (on the main thread, exceptions are caught and logged).
     *
     * <p>The first number is shown immediately; {@code onGo} runs {@code seconds * 20} ticks after the call
     * (next tick if {@code seconds <= 0}). Cancelling the returned task stops the countdown and {@code onGo}
     * is then never run - cancel it from your game's {@code stop()}.
     * In admin fast-test mode ({@link McmApi#isFastTest()}) the countdown runs for at most 1 second.
     *
     * @param plugin   your plugin (owner of the scheduled task)
     * @param players  who sees and hears the countdown (copied; offline players skipped)
     * @param seconds  number of seconds to count down from (typically 3 to 10)
     * @param subtitle subtitle under each number (may be null), e.g. "§7Get ready!"
     * @param onGo     run when "GO!" shows; may be null
     * @return the running task (cancellable)
     */
    public static BukkitTask countdown(Plugin plugin, Collection<? extends Player> players, int seconds, String subtitle, Runnable onGo) {
        final List<Player> audience = players == null ? new ArrayList<>() : new ArrayList<>(players);
        final String sub = subtitle == null ? "" : subtitle;
        // fast-test mode (admin): at most 1 second
        final int total = Waits.seconds(Math.max(0, seconds));
        RUNNING.removeIf(Countdown::cancelledOutside);
        Countdown cd = new Countdown(plugin, audience, sub, total, onGo);
        return cd.runTaskTimer(plugin, 0L, 20L);
    }

    /** Countdowns that are running right now (for the admin's /mcm skipwait). */
    private static final java.util.Set<Countdown> RUNNING = new java.util.LinkedHashSet<>();

    /**
     * Internal (core, /mcm skipwait): finish every running {@link #countdown} now - shows "GO!" and runs its
     * onGo immediately. Returns how many were finished.
     */
    public static int finishRunningCountdowns() {
        List<Countdown> list = new ArrayList<>(RUNNING);
        int n = 0;
        for (Countdown c : list) { if (c.finishNow()) n++; }
        return n;
    }

    private static final class Countdown extends BukkitRunnable {
        private final Plugin plugin;
        private final List<Player> audience;
        private final String sub;
        private final Runnable onGo;
        private int n;
        private boolean done;

        Countdown(Plugin plugin, List<Player> audience, String sub, int total, Runnable onGo) {
            this.plugin = plugin; this.audience = audience; this.sub = sub; this.n = total; this.onGo = onGo;
            RUNNING.add(this);
        }

        private List<Player> online() {
            List<Player> online = new ArrayList<>();
            for (Player p : audience) if (p.isOnline()) online.add(p);
            return online;
        }

        @Override public void run() {
            if (done) { try { cancel(); } catch (IllegalStateException ignored) {} return; }
            List<Player> online = online();
            if (n > 0) {
                countdownTitle(online, sub, n);
                float pitch = (float) Math.max(0.5, Math.min(2.0, 1.4 - 0.2 * (n - 1)));
                List<Player> plain = n <= 3 ? packSound(online, "mcc.countdown", 1f, 1f) : online;
                sound(plain, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, pitch);
                sound(plain, Sound.BLOCK_NOTE_BLOCK_HAT, 0.6f, pitch);
                n--;
                return;
            }
            go();
        }

        boolean cancelledOutside() {
            if (done) return true;
            try { if (isCancelled()) { done = true; return true; } } catch (IllegalStateException ignored) {}
            return false;
        }

        boolean finishNow() {
            if (cancelledOutside()) { RUNNING.remove(this); return false; }
            go();
            return true;
        }

        private void go() {
            if (done) return;
            done = true;
            RUNNING.remove(this);
            try { cancel(); } catch (IllegalStateException ignored) {}
            List<Player> online = online();
            for (Player p : online) p.clearTitle();   // MCC: no GO! title, the gates just open
            List<Player> plain = packSound(online, "mcc.go", 1f, 1f);
            sound(plain, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 2f);
            sound(plain, Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
            sound(plain, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 0.8f, 1f);
            safeRun(plugin, onGo, "countdown onGo");
        }
    }

    // =====================================================================================
    // Fireworks & particles
    // =====================================================================================

    /** Instant team-coloured firework burst at a location (no damage). {@code big} = large ball with trail and flicker. */
    public static Firework teamFirework(Location loc, ChatColor color, boolean big) {
        return teamFirework(loc, colorOf(color), big);
    }

    /**
     * Instant firework burst at a location in the given colour (white fade), tagged {@link #FX_TAG} so it
     * never damages anyone. {@code big} = large ball with trail and flicker, otherwise a small ball/burst.
     * Returns the firework entity (already detonating) or null if the location has no world.
     */
    public static Firework teamFirework(Location loc, Color color, boolean big) {
        if (loc == null || loc.getWorld() == null) return null;
        Color c = color == null ? Color.WHITE : color;
        FireworkEffect.Type type = big ? FireworkEffect.Type.BALL_LARGE
                : (ThreadLocalRandom.current().nextBoolean() ? FireworkEffect.Type.BALL : FireworkEffect.Type.BURST);
        return spawnFirework(loc, FireworkEffect.builder().withColor(c).withFade(Color.WHITE)
                .with(type).trail(big).flicker(big).build());
    }

    /** Spawns an instantly-detonating, damage-free, {@link #FX_TAG}-tagged firework with one effect. */
    public static Firework spawnFirework(Location loc, FireworkEffect effect) {
        if (loc == null || loc.getWorld() == null || effect == null) return null;
        Firework fw = loc.getWorld().spawn(loc, Firework.class, f -> {
            f.addScoreboardTag(FX_TAG);
            FireworkMeta fm = f.getFireworkMeta();
            fm.clearEffects();
            fm.addEffect(effect);
            fm.setPower(0);
            f.setFireworkMeta(fm);
            f.setSilent(false);
        });
        fw.detonate();
        return fw;
    }

    /** True if the entity is a firework spawned by McmFx (used by the core to cancel its damage). */
    public static boolean isFxFirework(Entity e) {
        return e instanceof Firework && e.getScoreboardTags().contains(FX_TAG);
    }

    /**
     * Firework show around a centre point: 1-2 bursts every 10 ticks for {@code seconds} seconds (was 2-3 every
     * 5 ticks; cut after playtest feedback "too many fireworks"), random
     * offsets within ~7 blocks horizontally and 3-12 blocks above the centre, in {@code color} mixed with
     * white/gold. Cancel the returned task to stop early.
     */
    public static BukkitTask fireworkShow(Plugin plugin, Location center, Color color, int seconds) {
        final Location c = center == null ? null : center.clone();
        final Color main = color == null ? Color.YELLOW : color;
        final int ticks = Waits.ticks(Math.max(1, seconds) * 20);
        return new BukkitRunnable() {
            int t = 0;
            @Override public void run() {
                if (c == null || c.getWorld() == null || t >= ticks) { cancel(); return; }
                ThreadLocalRandom r = ThreadLocalRandom.current();
                int n = 1 + r.nextInt(2);
                for (int i = 0; i < n; i++) {
                    Location l = c.clone().add(r.nextDouble(-7, 7), r.nextDouble(3, 12), r.nextDouble(-7, 7));
                    FireworkEffect.Type[] types = FireworkEffect.Type.values();
                    FireworkEffect.Type type = types[r.nextInt(types.length)];
                    if (type == FireworkEffect.Type.CREEPER) type = FireworkEffect.Type.STAR;
                    Color second = r.nextBoolean() ? Color.WHITE : Color.fromRGB(0xFFD24A);
                    spawnFirework(l, FireworkEffect.builder().withColor(main, second).withFade(main)
                            .with(type).trail(r.nextBoolean()).flicker(r.nextBoolean()).build());
                }
                t += 10;
            }
        }.runTaskTimer(plugin, 0L, 10L);
    }

    /** {@link #celebrate(Plugin, Collection, Color)} with a gold/random-colour mix. */
    public static BukkitTask celebrate(Plugin plugin, Collection<? extends Player> winners) {
        return celebrate(plugin, winners, null);
    }

    /**
     * Fireworks around each winner for ~5 seconds, 1 s in admin fast-test mode (one burst per winner every 16 ticks, 1-3 blocks away,
     * 2-5 blocks up) plus a victory sound for them. A winner who goes offline or changes world stops getting
     * fireworks. {@code color} null = gold mixed with random bright colours.
     */
    public static BukkitTask celebrate(Plugin plugin, Collection<? extends Player> winners, Color color) {
        final List<Player> list = winners == null ? new ArrayList<>() : new ArrayList<>(winners);
        final Map<UUID, World> startWorld = new java.util.HashMap<>();
        for (Player p : list) startWorld.put(p.getUniqueId(), p.getWorld());
        sound(packSound(list, "mcc.victory.win", 0.5f, 1f), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.4f, 1f);   // owner: end sound too loud
        final int celebrateTicks = Waits.ticks(100);
        final Color[] bright = {Color.fromRGB(0xFFD24A), Color.fromRGB(0xFF3B3B), Color.fromRGB(0x5FD8FF),
                Color.fromRGB(0x7CFF3B), Color.fromRGB(0xFF6FD8), Color.fromRGB(0xB86BFF)};
        return new BukkitRunnable() {
            int t = 0;
            @Override public void run() {
                if (t >= celebrateTicks) { cancel(); return; }
                ThreadLocalRandom r = ThreadLocalRandom.current();
                for (Player p : list) {
                    if (!p.isOnline() || p.getWorld() != startWorld.get(p.getUniqueId())) continue;
                    double ang = r.nextDouble(Math.PI * 2);
                    double dist = r.nextDouble(1.5, 3.2);
                    Location l = p.getLocation().add(Math.cos(ang) * dist, r.nextDouble(2, 5), Math.sin(ang) * dist);
                    Color c = color != null ? color : bright[r.nextInt(bright.length)];
                    teamFirework(l, c, r.nextInt(3) == 0);
                }
                t += 16;
            }
        }.runTaskTimer(plugin, 0L, 16L);
    }

    /** Puff of coloured dust plus cloud particles at a location (e.g. pickups, eliminations). */
    public static void burst(Location loc, Color color, int count) {
        if (loc == null || loc.getWorld() == null) return;
        Color c = color == null ? Color.WHITE : color;
        int n = Math.max(1, count);
        loc.getWorld().spawnParticle(Particle.DUST, loc, n, 0.4, 0.7, 0.4, 0, new Particle.DustOptions(c, 1.6f));
        loc.getWorld().spawnParticle(Particle.CLOUD, loc, Math.max(1, n / 2), 0.3, 0.5, 0.3, 0.05);
    }

    // =====================================================================================
    // Team colours
    // =====================================================================================

    private static final Map<ChatColor, DyeColor> DYES = new EnumMap<>(ChatColor.class);
    private static final Map<ChatColor, Color> COLORS = new EnumMap<>(ChatColor.class);
    static {
        dye(ChatColor.RED, DyeColor.RED, 0xFF3B3B);
        dye(ChatColor.DARK_RED, DyeColor.RED, 0xAA1E1E);
        dye(ChatColor.GOLD, DyeColor.ORANGE, 0xFF9A1F);
        dye(ChatColor.YELLOW, DyeColor.YELLOW, 0xFFE53B);
        dye(ChatColor.GREEN, DyeColor.LIME, 0x7CFF3B);
        dye(ChatColor.DARK_GREEN, DyeColor.GREEN, 0x2E8B2E);
        dye(ChatColor.DARK_AQUA, DyeColor.CYAN, 0x16A3A3);
        dye(ChatColor.AQUA, DyeColor.LIGHT_BLUE, 0x5FD8FF);
        dye(ChatColor.BLUE, DyeColor.BLUE, 0x3B5BFF);
        dye(ChatColor.DARK_BLUE, DyeColor.BLUE, 0x1E2A8C);
        dye(ChatColor.DARK_PURPLE, DyeColor.PURPLE, 0x8B2BE2);
        dye(ChatColor.LIGHT_PURPLE, DyeColor.PINK, 0xFF6FD8);
        dye(ChatColor.WHITE, DyeColor.WHITE, 0xFFFFFF);
        dye(ChatColor.GRAY, DyeColor.LIGHT_GRAY, 0xAAAAAA);
        dye(ChatColor.DARK_GRAY, DyeColor.GRAY, 0x555555);
        dye(ChatColor.BLACK, DyeColor.BLACK, 0x222222);
    }
    private static void dye(ChatColor c, DyeColor d, int rgb) { DYES.put(c, d); COLORS.put(c, Color.fromRGB(rgb)); }

    /**
     * Firework/leather/particle colour for a chat colour (bright, saturated). Formatting codes and null give white.
     * Team mapping: Red=RED, Orange=GOLD, Yellow=YELLOW, Lime=GREEN, Green=DARK_GREEN, Cyan=DARK_AQUA,
     * Aqua=AQUA, Blue=BLUE, Purple=DARK_PURPLE, Pink=LIGHT_PURPLE.
     */
    public static Color colorOf(ChatColor c) {
        Color col = c == null ? null : COLORS.get(c);
        return col == null ? Color.WHITE : col;
    }

    /**
     * Dye colour for a chat colour: RED/DARK_RED=red, GOLD=orange, YELLOW=yellow, GREEN=lime, DARK_GREEN=green,
     * DARK_AQUA=cyan, AQUA=light blue, BLUE/DARK_BLUE=blue, DARK_PURPLE=purple, LIGHT_PURPLE=pink, WHITE=white,
     * GRAY=light gray, DARK_GRAY=gray, BLACK=black. Null/formatting codes give white.
     */
    public static DyeColor dyeOf(ChatColor c) {
        DyeColor d = c == null ? null : DYES.get(c);
        return d == null ? DyeColor.WHITE : d;
    }

    private static Material dyed(ChatColor c, String suffix) {
        Material m = Material.matchMaterial(dyeOf(c).name() + suffix);
        return m == null ? Material.matchMaterial("WHITE" + suffix) : m;
    }

    /** Team wool, e.g. RED -> RED_WOOL, AQUA -> LIGHT_BLUE_WOOL, LIGHT_PURPLE -> PINK_WOOL. */
    public static Material woolOf(ChatColor c) { return dyed(c, "_WOOL"); }
    /** Team concrete. */
    public static Material concreteOf(ChatColor c) { return dyed(c, "_CONCRETE"); }
    /** Team concrete powder (falls if physics apply - place with physics off). */
    public static Material concretePowderOf(ChatColor c) { return dyed(c, "_CONCRETE_POWDER"); }
    /** Team stained glass (full block). */
    public static Material glassOf(ChatColor c) { return dyed(c, "_STAINED_GLASS"); }
    /** Team stained glass pane. */
    public static Material glassPaneOf(ChatColor c) { return dyed(c, "_STAINED_GLASS_PANE"); }
    /** Team terracotta (dyed, not glazed). */
    public static Material terracottaOf(ChatColor c) { return dyed(c, "_TERRACOTTA"); }
    /** Team glazed terracotta. */
    public static Material glazedTerracottaOf(ChatColor c) { return dyed(c, "_GLAZED_TERRACOTTA"); }
    /** Team carpet. */
    public static Material carpetOf(ChatColor c) { return dyed(c, "_CARPET"); }
    /** Team standing banner (plain, block or item). */
    public static Material bannerOf(ChatColor c) { return dyed(c, "_BANNER"); }
    /** Team wall banner (block only; set its {@code Directional} facing). */
    public static Material wallBannerOf(ChatColor c) { return dyed(c, "_WALL_BANNER"); }
    /** Team candle. */
    public static Material candleOf(ChatColor c) { return dyed(c, "_CANDLE"); }
    /** Team bed (item). */
    public static Material bedOf(ChatColor c) { return dyed(c, "_BED"); }
    /** Team shulker box. */
    public static Material shulkerBoxOf(ChatColor c) { return dyed(c, "_SHULKER_BOX"); }

    // =====================================================================================
    // Sides
    // =====================================================================================

    /** Side key of a player: "TEAM:&lt;team&gt;" or "SOLO:&lt;uuid&gt;" (same format as {@link McmGameContext#sides()}). */
    public static String sideKeyOf(McmGameContext ctx, Player p) {
        if (p == null) return null;
        String team = ctx == null ? null : ctx.teamOf(p.getUniqueId());
        return team != null ? "TEAM:" + team : "SOLO:" + p.getUniqueId();
    }

    /** Chat colour of a side: its team colour for "TEAM:" keys, white for solo players or null keys. */
    public static ChatColor sideColor(McmGameContext ctx, String sideKey) {
        if (sideKey == null || !sideKey.startsWith("TEAM:")) return ChatColor.WHITE;
        String team = sideKey.substring(5);
        if (ctx != null) {
            ChatColor c = ctx.teamColor(team);
            if (c != null) return c;
        }
        return switch (team) {
            case "Red" -> ChatColor.RED;
            case "Orange" -> ChatColor.GOLD;
            case "Yellow" -> ChatColor.YELLOW;
            case "Lime" -> ChatColor.GREEN;
            case "Green" -> ChatColor.DARK_GREEN;
            case "Cyan" -> ChatColor.DARK_AQUA;
            case "Aqua" -> ChatColor.AQUA;
            case "Blue" -> ChatColor.BLUE;
            case "Purple" -> ChatColor.DARK_PURPLE;
            case "Pink" -> ChatColor.LIGHT_PURPLE;
            default -> ChatColor.WHITE;
        };
    }

    /** Coloured display label of a side (uses ctx.sideLabel; falls back to the raw key without ctx). */
    public static String sideLabel(McmGameContext ctx, String sideKey) {
        if (sideKey == null) return "?";
        if (ctx != null) return ctx.sideLabel(sideKey);
        if (sideKey.startsWith("TEAM:")) return sideColor(null, sideKey) + sideKey.substring(5) + " Team";
        return sideKey;
    }

    /**
     * Online players belonging to a side key, regardless of whether they are still participants
     * ("TEAM:x" = online players whose ctx.teamOf is x; "SOLO:uuid" = that player if online).
     */
    public static List<Player> playersOfSide(McmGameContext ctx, String sideKey) {
        List<Player> out = new ArrayList<>();
        if (sideKey == null) return out;
        if (sideKey.startsWith("SOLO:")) {
            try {
                Player p = Bukkit.getPlayer(UUID.fromString(sideKey.substring(5)));
                if (p != null && p.isOnline()) out.add(p);
            } catch (IllegalArgumentException ignored) {}
            return out;
        }
        if (sideKey.startsWith("TEAM:") && ctx != null) {
            String team = sideKey.substring(5);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (team.equals(ctx.teamOf(p.getUniqueId()))) out.add(p);
            }
        }
        return out;
    }

    private static String coloredName(McmGameContext ctx, Player p) {
        return sideColor(ctx, sideKeyOf(ctx, p)) + p.getName();
    }

    // =====================================================================================
    // Eliminations
    // =====================================================================================

    /**
     * Standard elimination feedback: chat broadcast ("☠ Victim was eliminated by Killer", names in team colours),
     * a red "ELIMINATED" title + break sound for the victim and a team-coloured particle burst at the victim.
     * Nothing is shown to the killer any more: the core's ELIMINATION banner and award ding come with
     * {@code ctx.addKillCoins}. Does NOT change game modes or award points.
     *
     * @param victim       the eliminated player (null = no-op)
     * @param killerOrNull the killer, or null for void/hazard deaths
     * @param ctx          the game context (used for team colours and the broadcast); may be null
     */
    public static void eliminated(Player victim, Player killerOrNull, McmGameContext ctx) {
        if (victim == null) return;
        String v = coloredName(ctx, victim);
        String msg = killerOrNull != null && !killerOrNull.equals(victim)
                ? ChatColor.RED + "☠ " + v + ChatColor.GRAY + " was eliminated by " + coloredName(ctx, killerOrNull)
                : ChatColor.RED + "☠ " + v + ChatColor.GRAY + " was eliminated";
        if (ctx != null) ctx.broadcast(msg); else Bukkit.broadcastMessage(msg);

        title(victim, ChatColor.RED + "" + ChatColor.BOLD + "ELIMINATED",
                killerOrNull != null && !killerOrNull.equals(victim) ? ChatColor.GRAY + "by " + coloredName(ctx, killerOrNull) : "",
                0, 40, 15);
        if (!packSound(victim, "mcc.death", 1f, 1f)) {
            sound(victim, Sound.ENTITY_ITEM_BREAK, 1f, 0.6f);
            sound(victim, Sound.ENTITY_PLAYER_HURT, 0.8f, 0.8f);
        }
        // killer side: the core's ELIMINATION banner + award ding (addKillCoins) replace the old action bar and sounds
        burst(victim.getLocation().add(0, 1, 0), colorOf(sideColor(ctx, sideKeyOf(ctx, victim))), 40);
    }

    /**
     * Standard "team eliminated" feedback: chat broadcast, a subtitle for every online player, a thunder
     * sting, and a red "TEAM ELIMINATED" title for that side's own members.
     */
    public static void teamEliminated(String sideKey, McmGameContext ctx) {
        if (sideKey == null) return;
        // owner 2026-12-15: the team row at the top left crosses this team out until the next round
        if (ctx != null) {
            try { ctx.hudTeamEliminated(sideKey); } catch (NoSuchMethodError | AbstractMethodError ignored) { }
        }
        String label = sideLabel(ctx, sideKey);
        String msg = ChatColor.DARK_RED + "✖ " + label + ChatColor.GRAY + " was eliminated!";
        if (ctx != null) ctx.broadcast(msg); else Bukkit.broadcastMessage(msg);
        List<Player> own = playersOfSide(ctx, sideKey);
        List<Player> others = new ArrayList<>(Bukkit.getOnlinePlayers());
        others.removeAll(own);
        title(others, "", label + ChatColor.GRAY + " eliminated!", 5, 40, 10);
        title(own, ChatColor.RED + "" + ChatColor.BOLD + "TEAM ELIMINATED", label, 5, 50, 15);
        // owner 2026-12-15: MCC's team eliminated sound; the thunder and bass only for players without the pack
        List<Player> plain = packSound(Bukkit.getOnlinePlayers(), "mcc.team_eliminated", 0.8f, 1f);
        sound(plain, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.5f, 1.3f);
        sound(plain, Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.5f);
    }

    // =====================================================================================
    // Placements
    // =====================================================================================

    /** {@link #placementReveal(Plugin, McmGameContext, List, List, Runnable)} without detail lines. */
    public static BukkitTask placementReveal(Plugin plugin, McmGameContext ctx, List<String> sideKeysInOrder, Runnable after) {
        return placementReveal(plugin, ctx, sideKeysInOrder, null, after);
    }

    /**
     * End-of-game / end-of-race banner shown to every online player. MCC has no 3rd/2nd/1st title reveal: it shows a
     * red "Game Over!" title with the results sting while the recap prints in chat, so that is all this does now
     * (2026-12-15, owner: the old reveal "looks like shit"). The winning side (first key) still gets fireworks and
     * {@link #celebrate}. The signature is kept so the Race/TGTTOS plugins keep compiling.
     * {@code after} runs ~3 s later (main thread; exceptions logged). It is never run synchronously inside this
     * call (with no keys it runs on the next tick), and never if the returned task is cancelled first.
     *
     * @param sideKeysInOrder side keys, best first ("TEAM:Red", "SOLO:&lt;uuid&gt;"); only the first is used (celebration)
     * @param details         unused (kept for API compatibility)
     */
    public static BukkitTask placementReveal(Plugin plugin, McmGameContext ctx, List<String> sideKeysInOrder, List<String> details, Runnable after) {
        return placementReveal(plugin, ctx, sideKeysInOrder, details, true, after);
    }

    /** Same as above; the {@code chat} switch is ignored (MCC prints no "#1 Team" chat line). */
    public static BukkitTask placementReveal(Plugin plugin, McmGameContext ctx, List<String> sideKeysInOrder, List<String> details, boolean chat, Runnable after) {
        final String winner = (sideKeysInOrder != null && !sideKeysInOrder.isEmpty()) ? sideKeysInOrder.get(0) : null;
        final boolean fast = Waits.fast();
        final int endTick = winner == null ? 0 : (fast ? 8 : 60);
        return new BukkitRunnable() {
            int t = 0;
            @Override public void run() {
                if (winner != null && t == 0) gameOver(plugin, ctx, winner, fast);
                if (t >= endTick) {
                    cancel();
                    safeRun(plugin, after, "placementReveal after");
                    return;
                }
                t++;
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private static void gameOver(Plugin plugin, McmGameContext ctx, String winnerKey, boolean fast) {
        Collection<? extends Player> all = Bukkit.getOnlinePlayers();
        title(all, ChatColor.RED + "" + ChatColor.BOLD + "Game Over!", "", fast ? 2 : 5, fast ? 12 : 50, fast ? 2 : 10);
        List<Player> plainAll = packSound(all, "mcc.victory.end", 0.5f, 1f);   // owner 2026-12-15: MCC's game over sting (was big_success); owner: end sound too loud
        sound(plainAll, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.4f, 1f);
        List<Player> winners = playersOfSide(ctx, winnerKey);
        Color c = colorOf(sideColor(ctx, winnerKey));
        for (Player w : winners) teamFirework(w.getLocation().add(0, 2.5, 0), c, true);
        if (!winners.isEmpty()) celebrate(plugin, winners, c);
    }

    private static void safeRun(Plugin plugin, Runnable r, String what) {
        if (r == null) return;
        try { r.run(); } catch (Throwable t) {
            if (plugin != null) plugin.getLogger().log(Level.SEVERE, "McmFx " + what + " threw", t);
            else Bukkit.getLogger().log(Level.SEVERE, "McmFx " + what + " threw", t);
        }
    }
}
