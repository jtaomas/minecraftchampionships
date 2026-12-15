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
        status.clear();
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

    private final Map<UUID, Component> status = new HashMap<>();

    /** owner 2026-12-15: McmGameContext.setHotbarStatus; null clears. Cleared when a game starts and when it ends. */
    void setStatus(UUID player, Component c) { if (c == null) status.remove(player); else status.put(player, c); }

    Component status(UUID player) { return status.get(player); }

    void clearStatus() { status.clear(); }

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
     * The shader is made for 1.21 / 1.21.1 (protocol 767). With ViaVersion on the server another client version may join;
     * it would see the glyphs unmoved at the top centre, so it gets no overlay. Without ViaVersion everyone is 767.
     */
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
            boolean ok = !(v instanceof Integer i) || i < 0 || i == 767;
            // owner 2026-12-15: say once per player why the top HUD / team logo is or is not drawn
            if (LOGGED.add(p.getUniqueId()))
                org.bukkit.Bukkit.getLogger().info("[hud] " + p.getName() + " client protocol " + v + " (767 = 1.21/1.21.1): top HUD and team logo "
                        + (ok ? "on" : "OFF, the shader only works on 1.21/1.21.1 clients"));
            return ok;
        } catch (Throwable t) {
            return true;
        }
    }
}
