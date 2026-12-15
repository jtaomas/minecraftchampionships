package com.mcm;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * owner 2026-12-15: MCC's screen-anchored HUD pieces (refs scratchpad meltdown_refs/triple_freeze_teamrow_kills,
 * minimap_starting, freeze_banner_frozen): the team icon row at the top left (eliminated team = grey icon with a big
 * red cross, no "VS" strip), sword + kills (and skull + deaths in Meltdown) at the top right, and the player's own team
 * logo between the hearts and the hunger bar.
 *
 * <p>How it is drawn: glyphs of the pack font {@code mcc:pos} (resourcepack/src/overlay_hud.py) put in the name of the
 * player's own HUD boss bar, coloured with marker colours. The pack's core shader (rendertype_text.vsh, overlay
 * {@code mcm_hud_1211}, 1.21/1.21.1 clients only) recognises the markers and moves those glyphs to the top-left corner,
 * the top-right corner or above the hotbar, and draws them in their own colours. Nothing else in the game uses those
 * colours. A boss bar never flickers and never fights with the action bar / titles the games send. Players without the
 * pack, or on a client the shader is not made for, get nothing.
 *
 * <p>Layout (GUI pixels, measured on the refs at GUI scale ~3.05): team row icons 8x8 on a 10 px pitch, first icon at
 * x 5, plate y 4..17; sword at right-89, kill number right-aligned to right-95, skull at right-61, death number to
 * right-67; logo 16x16 centred, top at gui height - 53 (its bottom overlaps the hearts by 2 px, as in MCC).
 */
final class McmTopHud {
    static final Key POS = Key.key("mcc", "pos");
    /** Marker colours (shader: r 254, g 1, b 100 / 112 / 124; their shadows 63,0,25 / 28 / 31 are hidden). */
    static final TextColor TOP_LEFT = TextColor.color(0xFE0164), TOP_RIGHT = TextColor.color(0xFE0170), HOTBAR = TextColor.color(0xFE017C),
            /** owner 2026-12-15: a game's hotbar status (setHotbarStatus) and its hidden centring copy (shadows 34 / 37). */
            STATUS = TextColor.color(0xFE0188), HIDDEN = TextColor.color(0xFE0194);
    // glyphs of mcc:pos (must match resourcepack/src/overlay_hud.py)
    private static final char ICON0 = '', ICON_OUT0 = '', LOGO0 = '', SWORD = '', SKULL = '',
            DIGIT0 = '', PLATE0 = '', POS_SPACE0 = '', NEG_SPACE0 = '';
    private static final int ICON_ADV = 9, LOGO_ADV = 17, SYMBOL_ADV = 10, DIGIT_ADV = 7;

    /** owner 2026-12-15: set by PackServer: the served pack has the mcc:pos font (else no overlay, plain tab padding). */
    static volatile boolean packReady = false;

    private final TeamScoring scoring;
    /** Teams shown in the row this game (MCC order), set at game start. */
    private final List<String> rowTeams = new ArrayList<>();
    private final Set<String> crossed = new HashSet<>();
    private final Map<UUID, Integer> kills = new HashMap<>(), deaths = new HashMap<>();

    McmTopHud(TeamScoring scoring) { this.scoring = scoring; }

    // ------------------------------------------------------------------ state

    /** A game starts: the row holds every team with a participant; counters and crosses reset. */
    void gameStart(Collection<UUID> participants) {
        clearStatus();
        rowTeams.clear();
        crossed.clear();
        kills.clear();
        deaths.clear();
        boolean[] in = new boolean[TeamScoring.TEAM_NAMES.length];
        for (UUID u : participants) {
            int i = McmHud.teamIndex(scoring.getTeam(u));
            if (i >= 0) in[i] = true;
        }
        for (int i = 0; i < in.length; i++) if (in[i]) rowTeams.add(TeamScoring.TEAM_NAMES[i]);
    }

    void roundStart() {
        crossed.clear();
        kills.clear();
        deaths.clear();
    }

    void teamEliminated(String sideKey) { String t = team(sideKey); if (t != null) crossed.add(t); }

    void teamRevived(String sideKey) { String t = team(sideKey); if (t != null) crossed.remove(t); }

    private final Map<UUID, Component> status = new HashMap<>(), plainStatus = new HashMap<>();

    /**
     * owner 2026-12-15: McmGameContext.setHotbarStatus; null clears. Cleared when a game starts and when it ends.
     * {@code plain}: the one-line version for clients without the HUD shader (null: {@code c} itself).
     */
    void setStatus(UUID player, Component c, Component plain) {
        if (c == null) { status.remove(player); plainStatus.remove(player); return; }
        status.put(player, c);
        plainStatus.put(player, plain != null ? plain : c);
    }

    Component status(UUID player) { return status.get(player); }

    void clearStatus() { status.clear(); plainStatus.clear(); }

    /** The component with every node recoloured to a marker (the shader draws marked text white, icons in their own colours). */
    static Component marked(Component c, TextColor marker) {
        List<Component> kids = new ArrayList<>();
        for (Component k : c.children()) kids.add(marked(k, marker));
        return c.color(marker).children(kids);
    }

    void kill(UUID killer) { if (killer != null) kills.merge(killer, 1, Integer::sum); }

    void death(UUID player) { if (player != null) deaths.merge(player, 1, Integer::sum); }

    private static String team(String sideKey) {
        return sideKey != null && sideKey.startsWith("TEAM:") ? sideKey.substring(5) : null;
    }

    /**
     * Crossed-out teams right now: marked by the game this round, or (owner 2026-12-15) every participant of the team
     * dead / spectating / gone. If that would cross out every team (between rounds, everyone spectating), none is.
     */
    Set<String> eliminated(Collection<Player> participants) {
        Map<String, Boolean> alive = new HashMap<>();
        for (String t : rowTeams) alive.put(t, false);
        for (Player p : participants) {
            String t = scoring.getTeam(p.getUniqueId());
            if (t == null || !alive.containsKey(t)) continue;
            if (p.isOnline() && !p.isDead() && p.getGameMode() != GameMode.SPECTATOR) alive.put(t, true);
        }
        Set<String> out = new HashSet<>(crossed);
        for (Map.Entry<String, Boolean> e : alive.entrySet()) if (!e.getValue()) out.add(e.getKey());
        if (out.size() >= rowTeams.size()) return Set.of();
        return out;
    }

    // ------------------------------------------------------------------ drawing

    /**
     * The overlay for one player (to put at the screen centre of a boss bar name; net advance 0), or null for nothing.
     * @param pvp     draw the team row and the kill counter
     * @param showDeaths also the skull + death counter (Meltdown)
     * @param logo    the player's team logo above the hotbar (a player on a team, not staff)
     */
    Component overlay(Player p, boolean pvp, boolean showDeaths, Collection<Player> participants, boolean logo) {
        Component out = Component.empty();
        boolean any = false;
        String own = scoring.getTeam(p.getUniqueId());
        int ownIdx = McmHud.teamIndex(own);
        if (logo && ownIdx >= 0) {
            // team logo between hearts and hunger: 16x16, centred on the screen centre
            Pen pen = new Pen();
            pen.glyph(LOGO0 + ownIdx, -8, LOGO_ADV);
            out = out.append(pen.done(HOTBAR));
            any = true;
        }
        if (pvp && !rowTeams.isEmpty()) {
            Set<String> out2 = eliminated(participants);
            Pen pen = new Pen();
            int n = rowTeams.size();
            pen.plate(2, 10 * n + 4);
            for (int i = 0; i < n; i++) {
                int idx = McmHud.teamIndex(rowTeams.get(i));
                pen.glyph((out2.contains(rowTeams.get(i)) ? ICON_OUT0 : ICON0) + idx, 5 + 10 * i, ICON_ADV);
            }
            out = out.append(pen.done(TOP_LEFT));
            any = true;
        }
        if (pvp) {
            Pen pen = new Pen();
            String k = String.valueOf(kills.getOrDefault(p.getUniqueId(), 0));
            int kStart = -95 - (6 * k.length() - 1);
            int plateEnd = showDeaths ? -50 : -76;
            pen.plate(kStart - 5, plateEnd - (kStart - 5));
            pen.number(k, kStart);
            pen.glyph(SWORD, -89, SYMBOL_ADV);
            if (showDeaths) {
                String d = String.valueOf(deaths.getOrDefault(p.getUniqueId(), 0));
                pen.number(d, -67 - (6 * d.length() - 1));
                pen.glyph(SKULL, -61, SYMBOL_ADV);
            }
            out = out.append(pen.done(TOP_RIGHT));
            any = true;
        }
        return any ? out : null;
    }

    /**
     * owner 2026-12-15 ("make sure every single hud change is compatible with every version 1.21.1+"): the overlay's
     * information for a client the HUD shader does not support (McmTopHud#shaderClient false: 1.21.2 .. 1.21.10, 26.1,
     * 26.2, 26.4+). It cannot be moved to the screen corners there, so it goes into the top boss bar as plain glyphs:
     * left of the timer the player's own team icon (the logo) and the team row (crossed icon = team out), right of it
     * sword + kills (skull + deaths in Meltdown) and the game's status line (Sky Battle gold / diamonds). Same font
     * (mcc:pos, ordinary white, so the vanilla shader draws the icons in their own colours) and exact advances, so
     * {@link McmHud#bossBar} can pad both sides to the same width and keep the timer centred. Null: nothing to show.
     */
    Inline inline(Player p, boolean pvp, boolean showDeaths, Collection<Player> participants, boolean logo, boolean gameOn) {
        Run left = new Run(), right = new Run();
        int ownIdx = McmHud.teamIndex(scoring.getTeam(p.getUniqueId()));
        if (logo && ownIdx >= 0) left.glyph(ICON0 + ownIdx, ICON_ADV);
        if (pvp && !rowTeams.isEmpty()) {
            if (left.w > 0) left.gap(5);
            Set<String> out = eliminated(participants);
            for (int i = 0; i < rowTeams.size(); i++) {
                int idx = McmHud.teamIndex(rowTeams.get(i));
                if (i > 0) left.gap(1);
                left.glyph((out.contains(rowTeams.get(i)) ? ICON_OUT0 : ICON0) + idx, ICON_ADV);
            }
        }
        if (pvp) {
            right.glyph(SWORD, SYMBOL_ADV);
            right.number(kills.getOrDefault(p.getUniqueId(), 0));
            if (showDeaths) {
                right.gap(5);
                right.glyph(SKULL, SYMBOL_ADV);
                right.number(deaths.getOrDefault(p.getUniqueId(), 0));
            }
        }
        Component c = left.c, r = right.c;
        int rw = right.w;
        Component st = gameOn ? plainStatus.get(p.getUniqueId()) : null;
        if (st != null) {
            if (rw > 0) { r = r.append(Component.text(space(8)).font(POS)); rw += 8; }
            r = r.append(Component.empty().append(st));
            rw += McmHud.measure(st);
        }
        if (left.w == 0 && rw == 0) return null;
        return new Inline(c, left.w, r, rw);
    }

    /** {@link #inline}: the two sides and their advance in GUI pixels. */
    record Inline(Component left, int leftW, Component right, int rightW) { }

    /** A white mcc:pos run with a tracked advance (inline fallback). */
    private static final class Run {
        Component c = Component.empty();
        int w = 0;
        private final StringBuilder sb = new StringBuilder();

        void glyph(int ch, int adv) { flushTo(String.valueOf((char) ch)); w += adv; }

        void gap(int px) { flushTo(space(px)); w += px; }

        /** Baked-shadow digits, 6 px apart like vanilla text (the glyph advances 7: pulled back 1). */
        void number(int n) {
            String d = String.valueOf(Math.max(0, n));
            gap(2);
            for (int i = 0; i < d.length(); i++) {
                glyph(DIGIT0 + (d.charAt(i) - '0'), DIGIT_ADV);
                gap(-1);
            }
        }

        private void flushTo(String s) {
            sb.append(s);
            c = Component.text(sb.toString(), net.kyori.adventure.text.format.NamedTextColor.WHITE).font(POS);
        }
    }

    /** Builds one marker-coloured run of mcc:pos: glyphs at absolute x, the pen always returned to 0 at the end. */
    private static final class Pen {
        private final StringBuilder sb = new StringBuilder();
        private int x = 0;

        void move(int to) { sb.append(space(to - x)); x = to; }

        void glyph(int ch, int at, int adv) { move(at); sb.append((char) ch); x = at + adv; }

        /** The dark translucent plate behind a group, {@code w} px from {@code at}. */
        void plate(int at, int w) {
            move(at);
            for (int k = 8; k >= 0; k--) {
                if ((w & (1 << k)) == 0) continue;
                sb.append((char) (PLATE0 + k));
                x += (1 << k) + 1;
                move(x - 1);   // a bitmap glyph advances its width + 1
            }
        }

        /** White digits with a baked shadow, 6 px apart (vanilla spacing). */
        void number(String digits, int at) {
            for (int i = 0; i < digits.length(); i++) glyph(DIGIT0 + (digits.charAt(i) - '0'), at + 6 * i, DIGIT_ADV);
        }

        Component done(TextColor marker) {
            move(0);
            return Component.text(sb.toString(), marker).font(POS);
        }
    }

    /** Exact horizontal shift from the mcc:pos space glyphs (+/- 2^k). */
    static String space(int px) {
        StringBuilder sb = new StringBuilder();
        char base = px < 0 ? NEG_SPACE0 : POS_SPACE0;
        int n = Math.abs(px);
        while (n >= 512) { sb.append((char) (base + 8)).append((char) (base + 8)); n -= 512; }
        for (int k = 8; k >= 0; k--) if ((n & (1 << k)) != 0) sb.append((char) (base + k));
        return sb.toString();
    }

    // ------------------------------------------------------------------ client check

    private static Object viaApi;
    private static java.lang.reflect.Method viaVersion;
    private static boolean viaLooked;

    /**
     * Client versions with a HUD shader in the pack (resourcepack/src/overlay_hud.py OVERLAYS, one per pack format the
     * shader was compiled and run for by resourcepack/src/hud_versions_check.py): 767 = 1.21 / 1.21.1 (pack format 34),
     * 774 = 1.21.11 (75), 777 = 26.3 (97.1). With ViaVersion any other version may join; it would see the marker glyphs
     * unmoved at the top centre, so it gets {@link #inline} instead (game-plugins/research/HUD_VERSIONS.md). Without
     * ViaVersion everyone is the server's 767.
     */
    static final java.util.Set<Integer> SHADER_PROTOCOLS = java.util.Set.of(767, 774, 777);
    private static final java.util.Set<UUID> LOGGED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    static boolean shaderClient(Player p) {
        try {
            if (!viaLooked) {
                viaLooked = true;
                if (org.bukkit.Bukkit.getPluginManager().getPlugin("ViaVersion") != null) {
                    Class<?> via = Class.forName("com.viaversion.viaversion.api.Via");
                    viaApi = via.getMethod("getAPI").invoke(null);
                    viaVersion = viaApi.getClass().getMethod("getPlayerVersion", UUID.class);
                }
            }
            if (viaApi == null || viaVersion == null) return true;
            Object v = viaVersion.invoke(viaApi, p.getUniqueId());
            boolean ok = !(v instanceof Integer i) || i < 0 || SHADER_PROTOCOLS.contains(i);
            // owner 2026-12-15: say once per player how the top HUD / team logo is drawn for them
            if (LOGGED.add(p.getUniqueId()))
                org.bukkit.Bukkit.getLogger().info("[hud] " + p.getName() + " client protocol " + v + " (shader HUD: 767 = 1.21/1.21.1, 774 = 1.21.11, 777 = 26.3): "
                        + (ok ? "team row, kill counter and team logo at the screen corners / above the hotbar"
                              : "no HUD shader for this version, team row, kill counter, team logo and game status shown in the top boss bar"));
            return ok;
        } catch (Throwable t) {
            return true;
        }
    }
}
