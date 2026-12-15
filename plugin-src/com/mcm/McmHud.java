package com.mcm;

import com.mcm.api.McmFx;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * MCC-style HUD: the sidebar ("MCC: EVENT [n/8]: GAME", MAP, ROUNDS, game lines, GAME COINS with team icons, dot
 * leaders and coin glyphs), the timer-only boss bar, the tab list header/footer and team icons for chat and tab.
 *
 * <p>Players with the server pack get MCC's own HUD font ({@code mcc:hud}) and icon glyphs ({@code mcc:icon},
 * codepoints set in {@code _candidates/pack/build_pack.py}); players without it get the same layout in the vanilla
 * font with coloured squares in place of icons.
 */
final class McmHud {
    static final Key HUD = Key.key("mcc", "hud");
    static final Key ICON = Key.key("mcc", "icon");
    static final char COIN = '', CROWN = '', TROPHY = '', SKULL = '', TICK = '',
            CROSS = '', STAR = '', PLAYER = '', TEAM_BASE = '', SPECTATOR = '';
    /** MCC team names, in {@link TeamScoring#TEAM_NAMES} order; the icons in the pack are these animals. */
    private static final String[] ANIMALS = {"Rabbits", "Ocelots", "Yaks", "Llamas", "Geckos", "Coyotes", "Axolotls", "Bats", "Pandas", "Parrots"};
    private static final TextColor LABEL = NamedTextColor.AQUA, VALUE = NamedTextColor.WHITE, HEAD = NamedTextColor.YELLOW;
    private static final String[] ENTRIES = new String[15];
    static {
        for (int i = 0; i < ENTRIES.length; i++) ENTRIES[i] = ChatColor.values()[i].toString() + ChatColor.RESET;
    }

    /** Everything the sidebar needs for one update, gathered by the plugin. */
    record State(String event, String game, int gameNo, int gameTotal, String map, int round, int rounds,
                 List<String> gameLines, Map<String, Integer> sideCoins, boolean gameCoins, int online,
                 double multiplier, java.util.function.Function<UUID, List<String>> footer,
                 // owner 2026-12-04: new MCC rows API. eventShort = "MCC" / "MCC: FS" for the "MCC: FS [n/8]: GAME" title;
                 // rows = per-viewer rows between the game lines and the coin block; coinMode = 0 game coins, 1 hidden,
                 // 2 event totals (Dodgebolt: finalists only, see finalists); eventTotals = ranked event totals
                 String eventShort, java.util.function.Function<UUID, List<String>> rows, int coinMode,
                 List<String> finalists, Map<String, Integer> eventTotals) {
        /** Old-shape state (no rows, game coins). */
        State(String event, String game, int gameNo, int gameTotal, String map, int round, int rounds,
              List<String> gameLines, Map<String, Integer> sideCoins, boolean gameCoins, int online,
              double multiplier, java.util.function.Function<UUID, List<String>> footer) {
            this(event, game, gameNo, gameTotal, map, round, rounds, gameLines, sideCoins, gameCoins, online, multiplier, footer,
                    "MCC", null, 0, null, null);
        }
    }

    private final TeamScoring scoring;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    /** owner 2026-12-15: one top bar per player (was one shared bar), see {@link #bossBar(Player, boolean, String, int, float, TextColor, Component)}. */
    private final Map<UUID, BossBar> bars = new HashMap<>();

    McmHud(TeamScoring scoring) { this.scoring = scoring; }

    // ------------------------------------------------------------------ text helpers

    static Component hud(String text, TextColor color, boolean pack) {
        // owner: the sidebar uses the default Minecraft font in normal case, like old MCC (was mcc:hud, upper-cased)
        return Component.text(text, color);
    }

    static Component icon(char glyph, boolean pack, String fallback, TextColor fallbackColor) {
        // Wrapped in an empty parent: text appended after the icon must NOT inherit the icon font (it has no letters,
        // so names / chat messages appended to a team icon rendered as boxes).
        return pack ? Component.empty().append(Component.text(String.valueOf(glyph), NamedTextColor.WHITE).font(ICON))
                : Component.empty().append(Component.text(fallback, fallbackColor));
    }

    static int teamIndex(String team) {
        if (team == null) return -1;
        for (int i = 0; i < TeamScoring.TEAM_NAMES.length; i++) if (TeamScoring.TEAM_NAMES[i].equals(team)) return i;
        return -1;
    }

    static String teamDisplay(String team) {
        int i = teamIndex(team);
        return i < 0 ? (team == null ? "Solo" : team) : team + " " + ANIMALS[i];
    }

    Component teamIcon(String team, boolean pack) {
        int i = teamIndex(team);
        TextColor col = color(scoring.teamColor(team));
        return i < 0 ? icon(PLAYER, pack, "■", col) : icon((char) (TEAM_BASE + i), pack, "■", col);
    }

    static TextColor color(ChatColor c) {
        if (c == null) return NamedTextColor.WHITE;
        java.awt.Color a = c.asBungee().getColor();
        return a == null ? NamedTextColor.WHITE : TextColor.color(a.getRGB() & 0xFFFFFF);
    }

    /** Vanilla font advance in GUI pixels, used to line up the dot leaders. */
    static int width(String s) {
        int w = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            w += switch (c) {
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

    /** Rendered width of a component in GUI pixels, following fonts down the tree. */
    static int measure(Component c) { return measure(c, null); }

    private static int measure(Component c, Key font) {
        Key f = c.font() != null ? c.font() : font;
        int w = c instanceof TextComponent t ? textWidth(t.content(), f) : 0;
        for (Component child : c.children()) w += measure(child, f);
        return w;
    }

    /** Width in GUI pixels of text in the mcc:hud font (also what mcc:callout_t1/t2 draw, they are the same face at half size x2). */
    static int hudWidth(String s) { return textWidth(s, HUD); }

    private static int textWidth(String s, Key font) {
        if (ICON.equals(font)) {
            int w = 0;
            for (int i = 0; i < s.length(); i++) w += s.charAt(i) == ' ' ? 4 : 9;
            return w;
        }
        if (!HUD.equals(font)) return width(s);
        return McmFx.hudWidth(s);
    }

    // ------------------------------------------------------------------ sidebar

    void sidebar(Player p, State s) {
        boolean pack = McmFx.hasPack(p);
        Scoreboard sb = boards.get(p.getUniqueId());
        if (sb == null || p.getScoreboard() != sb) {
            sb = Bukkit.getScoreboardManager().getNewScoreboard();
            boards.put(p.getUniqueId(), sb);
        }
        Objective obj = sb.getObjective("mcmhud");
        if (obj == null) {
            obj = sb.registerNewObjective("mcmhud", Criteria.DUMMY, Component.text("MCM"));
            obj.setDisplaySlot(DisplaySlot.SIDEBAR);
            obj.numberFormat(NumberFormat.blank());
        }
        // owner 2026-12-04: new-era header "MCC: FS [6/8]: ACE RACE" (event, game number and game in the title line, so
        // there is no separate game row); lobby/hub/dome: the event name
        Component title = s.game() == null ? hud(s.event(), HEAD, pack) : gameTitle(s, pack);
        obj.displayName(title);

        List<Component> left = new ArrayList<>();
        List<Component> right = new ArrayList<>();
        Map<Integer, TextColor> leaders = new HashMap<>();   // row index -> dot-leader colour (right-aligned value with dots)
        List<String> footer = null;
        if (s.footer() != null) {
            try { footer = s.footer().apply(p.getUniqueId()); } catch (RuntimeException ignored) { }
        }
        boolean hasFooter = footer != null && !footer.isEmpty();
        if (s.game() == null) {
            // owner 2026-12-04: MCC hub / Decision Dome: event name, then the top 5 team standings, nothing else
            // owner 2026-12-15: plus which game of how many comes next (Dodgebolt not counted: "Next Game: Finale")
            if (s.gameTotal() > 0) {
                add(left, right, labelled("Next Game", s.gameNo() > 0 ? s.gameNo() + "/" + s.gameTotal() : "Finale", LABEL, pack), null);
                add(left, right, Component.empty(), null);
            }
            coinRows(p, s, pack, left, right, leaders, false, 5, s.sideCoins(), null);
        } else {
            if (s.map() != null && !s.map().isBlank()) add(left, right, labelled("Map", s.map(), LABEL, pack), null);
            if (s.rounds() > 1) add(left, right, rounds(s.round(), s.rounds(), pack), null);
            // old games keep 3-4 own lines; a game using rows / its own standings may fill the 15 lines
            boolean uncapped = s.rows() != null || s.coinMode() != 0;
            for (String line : s.gameLines()) {
                Component c = gameLine(line, s, pack);
                if (c != null && (uncapped || left.size() < 5)) add(left, right, c, null);
            }
            if (s.rows() != null) {
                List<String> rows = null;
                try { rows = s.rows().apply(p.getUniqueId()); } catch (RuntimeException ignored) { }
                if (rows != null) for (String row : rows) addRich(left, right, leaders, row, p, pack);
            }
            if (s.coinMode() == 2) {
                // owner 2026-12-04: MCC Dodgebolt: the finalists' event totals, no "Game Coins", no "Your Coins"
                Map<String, Integer> tot = s.eventTotals() == null ? s.sideCoins() : s.eventTotals();
                if (!left.isEmpty()) add(left, right, Component.empty(), null);
                coinRows(p, s, pack, left, right, leaders, false, 5, tot, s.finalists());
                if (hasFooter) {
                    add(left, right, Component.empty(), null);
                    for (String line : footer) if (left.size() < ENTRIES.length) addRich(left, right, leaders, line, p, pack);
                }
            } else if (s.coinMode() == 1) {
                // owner 2026-12-04: the game shows its own standings instead of the coin block (Grid Runners)
                if (hasFooter) {
                    add(left, right, Component.empty(), null);
                    for (String line : footer) if (left.size() < ENTRIES.length) addRich(left, right, leaders, line, p, pack);
                }
            } else {
                add(left, right, Component.empty(), null);
                // MCC: "Game Coins: (x2.5)" - the event multiplier of this game slot, in yellow parentheses
                Component coinHead = hud(s.gameCoins() ? "Game Coins:" : "Event Coins:", HEAD, pack);
                if (s.gameCoins()) coinHead = coinHead.append(hud(" (" + com.mcm.api.McmCoins.formatMultiplier(s.multiplier()) + ")", NamedTextColor.YELLOW, pack));
                add(left, right, coinHead, null);
                coinRows(p, s, pack, left, right, leaders, hasFooter, 0, s.sideCoins(), null);
                // short team (3 of 4 players): the team bonus takes the blank line, so the sidebar stays within 15 lines
                double bonus = s.gameCoins() ? scoring.teamCoinFactor(p.getUniqueId()) : 1.0;
                if (Math.abs(bonus - 1.0) > 1e-9) add(left, right, labelled("Team Bonus", TeamScoring.formatFactor(bonus), NamedTextColor.YELLOW, pack), null);
                else add(left, right, Component.empty(), null);
                if (hasFooter) {
                    // MCC Build Mart (bm-2 ui/02): "BUILD SLOTS:" and the team's plots sit under the coins, no "Your Coins" line
                    for (String line : footer) {
                        if (left.size() >= ENTRIES.length) break;
                        if (line == null || ChatColor.stripColor(line).isBlank()) add(left, right, Component.empty(), null);
                        else addRich(left, right, leaders, line, p, pack);
                    }
                } else {
                    add(left, right, hud("Your Coins: ", HEAD, pack).append(hud(String.valueOf(scoring.getRawPoints(p.getUniqueId())), VALUE, pack))
                            .append(Component.space()).append(icon(COIN, pack, "⛃", NamedTextColor.GOLD)), null);
                }
            }
        }

        // The sidebar is as wide as its widest line (name + ": " + score); dot leaders run each coin row out to it.
        final int spacer = 4, minDots = 2 * 2;
        int wide = measure(title);
        for (int i = 0; i < left.size(); i++) {
            boolean dots = leaders.containsKey(i) && right.get(i) != null;
            int w = measure(left.get(i)) + (dots ? minDots : 0) + (right.get(i) == null ? 0 : spacer + measure(right.get(i)));
            wide = Math.max(wide, w);
        }
        wide = Math.max(wide, 96);
        for (Map.Entry<Integer, TextColor> e : leaders.entrySet()) {
            int i = e.getKey();
            if (i >= left.size() || right.get(i) == null) continue;
            int room = wide - spacer - measure(right.get(i)) - measure(left.get(i));
            left.set(i, left.get(i).append(Component.text(".".repeat(Math.max(1, room / 2 - 3)), e.getValue())));
        }

        int n = Math.min(ENTRIES.length, left.size());
        for (int i = 0; i < ENTRIES.length; i++) {
            if (i >= n) { sb.resetScores(ENTRIES[i]); continue; }
            Score sc = obj.getScore(ENTRIES[i]);
            sc.setScore(n - i);
            sc.customName(left.get(i));
            sc.numberFormat(right.get(i) == null ? NumberFormat.blank() : NumberFormat.fixed(right.get(i)));
        }
        if (p.getScoreboard() != sb) p.setScoreboard(sb);
    }

    private static void add(List<Component> l, List<Component> r, Component left, Component right) {
        l.add(left);
        r.add(right);
    }

    private static Component labelled(String label, String value, TextColor labelColor, boolean pack) {
        return hud(label + ": ", labelColor, pack).append(hud(value, VALUE, pack));
    }

    private static Component rounds(int round, int rounds, boolean pack) {
        return labelled("Round", Math.max(1, round) + "/" + rounds, NamedTextColor.GREEN, pack);
    }

    private static final Pattern ROUND = Pattern.compile("(?i)^\\s*rounds?\\s*:?\\s*(\\d+)\\s*/\\s*(\\d+)\\s*$");
    private static final Pattern SEG = Pattern.compile("§([0-9a-fk-or])");

    private static final Pattern RANK_ROW = Pattern.compile("^\\s*#?\\d+[.)]?\\s+\\S.*");

    /**
     * Turns a game's "§7Label: §fvalue" line into "Label: value" in the MCC colours; null drops it. Lines that are
     * not "label + value" (ranked rows "1. Alice L1 20%", team rows, column lines with '|') keep the game's own
     * colours instead of being split at the first colour code (HUD audit #3). A label the game coloured itself
     * (red "Time left", pink "Next Shrink", ...) keeps that colour (HUD audit #9).
     */
    private Component gameLine(String legacy, State s, boolean pack) {
        if (legacy == null) return null;
        String plain = ChatColor.stripColor(legacy).trim();
        if (plain.isEmpty()) return null;
        if (plain.equalsIgnoreCase(s.game())) return null;
        Matcher r = ROUND.matcher(plain);
        if (r.matches()) return rounds(Integer.parseInt(r.group(1)), Integer.parseInt(r.group(2)), pack);
        if (plain.contains("|") || RANK_ROW.matcher(plain).matches()) return segments(legacy, pack);
        String label = null, value;
        ChatColor own = firstColor(legacy);
        // "Label: value" needs ": " - a colon inside a value ("Hud1 ⌛1:57 0c", "Gold in 2:30") is not a label
        int colon = plain.indexOf(": ");
        if (colon > 0 && colon < plain.length() - 2) {
            label = plain.substring(0, colon).trim();
            value = plain.substring(colon + 1).trim();
        } else {
            List<String> parts = new ArrayList<>();
            for (String part : SEG.split(legacy)) if (!part.isBlank()) parts.add(part.trim());
            if (parts.size() == 2 && Character.isLetter(parts.get(0).charAt(parts.get(0).length() - 1))) {
                label = parts.get(0);
                value = parts.get(1).replace(" / ", "/").replace("/ ", "/");
            } else if (parts.size() > 2) {
                return segments(legacy, pack);
            } else {
                value = plain;
            }
        }
        if (label != null) {
            String l = label.toUpperCase(Locale.ROOT);
            if (l.equals("MAP") || l.equals("TIME") || l.equals("TIME LEFT")) return null;
            boolean people = l.contains("PLAYER") || l.contains("ALIVE") || l.contains("REMAINING") || l.contains("FINISHED")
                    || l.contains("RACING");
            TextColor lc = own != ChatColor.WHITE && own != ChatColor.GRAY && own != ChatColor.DARK_GRAY ? color(own)
                    : people ? NamedTextColor.GREEN : LABEL;
            return labelled(label, value, lc, pack);
        }
        return hud(value, color(own), pack);
    }

    /** Column-style lines ("Items | Lines", "Name 3 | 1") keep the game's own colours, in the HUD font. */
    private static Component segments(String legacy, boolean pack) {
        Component out = Component.empty();
        ChatColor cur = ChatColor.WHITE;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < legacy.length(); i++) {
            char ch = legacy.charAt(i);
            if (ch == '§' && i + 1 < legacy.length()) {
                if (sb.length() > 0) { out = out.append(hud(sb.toString(), color(cur), pack)); sb.setLength(0); }
                ChatColor cc = ChatColor.getByChar(legacy.charAt(++i));
                if (cc != null && cc.isColor()) cur = cc;
            } else sb.append(ch);
        }
        if (sb.length() > 0) out = out.append(hud(sb.toString(), color(cur), pack));
        return out;
    }

    private static ChatColor firstColor(String legacy) {
        Matcher m = SEG.matcher(legacy);
        while (m.find()) {
            ChatColor c = ChatColor.getByChar(m.group(1).charAt(0));
            if (c != null && c.isColor()) return c;
        }
        return ChatColor.WHITE;
    }

    /**
     * Leader, then the viewer's side with its neighbours (all sides when there are five or fewer), MCC style.
     * {@code topN > 0}: just the first topN rows (hub / dome / Dodgebolt); {@code only}: restrict to these side keys.
     */
    private void coinRows(Player p, State s, boolean pack, List<Component> left, List<Component> right, Map<Integer, TextColor> leaders,
                          boolean ownOnly, int topN, Map<String, Integer> data, List<String> only) {
        List<Map.Entry<String, Integer>> ranked = new ArrayList<>();
        for (Map.Entry<String, Integer> e : data.entrySet()) if (only == null || only.contains(e.getKey())) ranked.add(e);
        ranked.sort((x, y) -> Integer.compare(y.getValue(), x.getValue()));
        if (ranked.isEmpty()) {
            add(left, right, Component.text("-", NamedTextColor.GRAY), null);
            return;
        }
        int[] rank = new int[ranked.size()];
        for (int i = 0; i < ranked.size(); i++) {
            rank[i] = i > 0 && ranked.get(i).getValue().equals(ranked.get(i - 1).getValue()) ? rank[i - 1] : i + 1;
        }
        String mine = scoring.getSideKey(p.getUniqueId());
        int me = -1;
        for (int i = 0; i < ranked.size(); i++) if (ranked.get(i).getKey().equals(mine)) me = i;
        List<Integer> show = new ArrayList<>();
        if (topN > 0) {
            for (int i = 0; i < ranked.size() && i < topN; i++) show.add(i);
        } else if (ownOnly && me >= 0) {
            show.add(me);   // MCC Build Mart: only your own team's row above BUILD SLOTS (bm-2 ui/02)
        } else if (ranked.size() <= 5) {
            for (int i = 0; i < ranked.size(); i++) show.add(i);
        } else {
            show.add(0);
            int from = me < 0 ? 1 : Math.max(1, me - 1);
            for (int i = from; i < ranked.size() && show.size() < 4; i++) show.add(i);
        }
        int prev = -1;
        for (int i : show) {
            if (prev >= 0 && i != prev + 1) add(left, right, Component.empty(), null);
            prev = i;
            String key = ranked.get(i).getKey();
            String team = key.startsWith("TEAM:") ? key.substring(5) : null;
            String name = name(key);
            TextColor col = team == null ? NamedTextColor.WHITE : color(scoring.teamColor(team));
            Component l = Component.text(rank[i] + ". ", VALUE).append(teamIcon(team, pack)).append(Component.space())
                    .append(Component.text(name, col));
            leaders.put(left.size(), col);
            Component r = Component.text(String.format(Locale.ROOT, "%,d", ranked.get(i).getValue()), VALUE).append(icon(COIN, pack, " ⛃", NamedTextColor.GOLD));
            add(left, right, l, r);
        }
    }

    /**
     * owner 2026-12-04: title line of a game, MCC new era: {@code MCC: FS [6/8]: ACE RACE} (event short in yellow, the
     * game in white, upper case). Outside a championship ({@code gameTotal == 0}) it is {@code MCC: ACE RACE}.
     */
    private static Component gameTitle(State s, boolean pack) {
        String head = (s.eventShort() == null || s.eventShort().isBlank() ? "MCC" : s.eventShort())
                + (s.gameTotal() > 0 && s.gameNo() > 0 ? " [" + s.gameNo() + "/" + s.gameTotal() + "]" : "") + ": ";   // owner 2026-12-15: the finale has no number
        return hud(head, HEAD, pack).append(hud(s.game().toUpperCase(Locale.ROOT), VALUE, pack));
    }

    /**
     * owner 2026-12-04: one row of the rows/footer API. Legacy colour codes plus tokens {@code {teamicon:Red}} (the team's
     * icon: pack glyph, coloured square without the pack), {@code {icon:<uuid>}} (the icon of that player's team, the
     * player glyph when solo), and the separators {@code \t} (value right-aligned in the number column) and {@code \f}
     * (the same with dot leaders in the left part's last colour, like the coin rows). No separator: a plain row.
     */
    private void addRich(List<Component> left, List<Component> right, Map<Integer, TextColor> leaders, String line, Player viewer, boolean pack) {
        if (line == null || ChatColor.stripColor(line).isBlank()) { add(left, right, Component.empty(), null); return; }
        int sep = -1;
        boolean dots = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\t' || c == '\f') { sep = i; dots = c == '\f'; break; }
        }
        if (sep < 0) { add(left, right, rich(line, pack), null); return; }
        if (dots) leaders.put(left.size(), lastColor(line.substring(0, sep)));
        add(left, right, rich(line.substring(0, sep), pack), rich(line.substring(sep + 1), pack));
    }

    private static TextColor lastColor(String legacy) {
        ChatColor cur = ChatColor.WHITE;
        for (int i = 0; i + 1 < legacy.length(); i++) {
            if (legacy.charAt(i) == '§') {
                ChatColor cc = ChatColor.getByChar(legacy.charAt(i + 1));
                if (cc != null && cc.isColor()) cur = cc;
            }
        }
        return color(cur);
    }

    /** {@link #segments} plus the {@code {teamicon:..}} / {@code {icon:uuid}} tokens. */
    private Component rich(String legacy, boolean pack) {
        Component out = Component.empty();
        ChatColor cur = ChatColor.WHITE;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < legacy.length(); i++) {
            char ch = legacy.charAt(i);
            if (ch == '§' && i + 1 < legacy.length()) {
                if (sb.length() > 0) { out = out.append(hud(sb.toString(), color(cur), pack)); sb.setLength(0); }
                ChatColor cc = ChatColor.getByChar(legacy.charAt(++i));
                if (cc != null && cc.isColor()) cur = cc;
            } else if (ch == '{') {
                int close = legacy.indexOf('}', i);
                String tok = close > i ? legacy.substring(i + 1, close) : "";
                Component ic = null;
                if (tok.startsWith("teamicon:")) {
                    String t = tok.substring(9);
                    ic = teamIcon(teamIndex(t) < 0 ? null : t, pack);
                } else if (tok.startsWith("icon:")) {
                    try { ic = teamIcon(scoring.getTeam(UUID.fromString(tok.substring(5))), pack); }
                    catch (IllegalArgumentException ignored) { ic = teamIcon(null, pack); }
                }
                if (ic == null) { sb.append(ch); continue; }
                if (sb.length() > 0) { out = out.append(hud(sb.toString(), color(cur), pack)); sb.setLength(0); }
                out = out.append(ic);
                i = close;
            } else sb.append(ch);
        }
        if (sb.length() > 0) out = out.append(hud(sb.toString(), color(cur), pack));
        return out;
    }

    private String name(String key) {
        if (key.startsWith("TEAM:")) return teamDisplay(key.substring(5));
        if (key.startsWith("SOLO:")) {
            try { return scoring.playerName(UUID.fromString(key.substring(5))); } catch (IllegalArgumentException ignored) { }
        }
        return key;
    }

    // ------------------------------------------------------------------ boss bar, tab, chat

    /**
     * MCC's top timer [frames BB21519, BB22106, SoTbar]: a dark translucent plate behind {@code LABEL: 00:20} (label
     * white, time yellow, MCC pixel font) with a thin coloured fill line along the plate's bottom edge that drains
     * with the time. The pack hides the vanilla bar sprites; plate and line are glyphs of the {@code mcc:bar} font
     * (resourcepack/src/overlay_pvp.py) drawn inside the bar's name. Pack players only.
     *
     * @param progress fill of the line 0..1, or negative for no line (lobby)
     * @param fill     line colour: yellow before a game/round, green while it runs, red for the last seconds
     */
    void bossBar(Player p, boolean show, String label, int seconds, float progress, TextColor fill) {
        bossBar(p, show, label, seconds, progress, fill, null);
    }

    /**
     * owner 2026-12-15: the bar is now per player, so its name can also carry the player's own screen-anchored overlay
     * ({@link McmTopHud}: team row, kill counter, team logo; net advance 0, drawn from the screen centre). The overlay
     * starts at the exact screen centre: the name is {@code +half, overlay, -half, timer plate} (half = plate width / 2,
     * the client centres the whole name, whose width stays the plate's). With no timer the bar shows the overlay alone
     * (invisible bar, the pack hides the bar sprites).
     */
    void bossBar(Player p, boolean show, String label, int seconds, float progress, TextColor fill, Component overlay) {
        bossBar(p, show, label, seconds, progress, fill, overlay, null);
    }

    /**
     * owner 2026-12-15: {@code inline} = the same information for a client without the HUD shader
     * ({@link McmTopHud#inline}): its left part before the timer plate, its right part after it, the shorter side padded
     * (mcc:pos spaces) so both are equally wide and the client's centring keeps the timer in the middle.
     */
    void bossBar(Player p, boolean show, String label, int seconds, float progress, TextColor fill, Component overlay, McmTopHud.Inline inline) {
        lastBar.put(p.getUniqueId(), new BarArgs(show, label, seconds, progress, fill, overlay, inline));
        BossBar b = bars.get(p.getUniqueId());
        if (!McmTopHud.packReady) { overlay = null; inline = null; }   // owner 2026-12-15: an older pack has no mcc:pos glyphs
        // owner 2026-12-16: MCC event banner (McmBanner), drawn in this bar's name under the timer
        McmBanner.Built banner = McmBanner.packReady && McmTopHud.packReady ? banners.current(p) : null;
        if (!McmFx.hasPack(p) || (!show && overlay == null && inline == null && banner == null)) { if (b != null) p.hideBossBar(b); return; }
        if (b == null) { b = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS); bars.put(p.getUniqueId(), b); }
        Component timer = show ? McmFx.topBar(label, seconds, progress, fill) : Component.empty();
        Component name = timer;
        int nameW = measureBar(label, seconds, show);
        if (overlay != null) {
            int half = nameW / 2;
            name = Component.text(McmTopHud.space(half)).font(McmTopHud.POS).append(overlay)
                    .append(Component.text(McmTopHud.space(-half)).font(McmTopHud.POS)).append(timer);
        } else if (inline != null) {
            int side = Math.max(inline.leftW(), inline.rightW()), gap = 8;
            name = Component.empty()
                    .append(Component.text(McmTopHud.space(side - inline.leftW())).font(McmTopHud.POS)).append(inline.left())
                    .append(Component.text(McmTopHud.space(gap)).font(McmTopHud.POS)).append(timer)
                    .append(Component.text(McmTopHud.space(gap)).font(McmTopHud.POS)).append(inline.right())
                    .append(Component.text(McmTopHud.space(side - inline.rightW())).font(McmTopHud.POS));
            nameW += 2 * side + 2 * gap;
        }
        if (banner != null) name = Component.empty().append(McmBanner.inName(banner, nameW)).append(name);
        if (!name.equals(b.name())) b.name(name);
        b.progress(show ? Math.max(0f, Math.min(1f, progress)) : 0f);
        p.showBossBar(b);
    }

    /** owner 2026-12-16: event banners (McmGameContext.banner), drawn in the top bar's name. */
    final McmBanner banners = new McmBanner();
    private record BarArgs(boolean show, String label, int seconds, float progress, TextColor fill, Component overlay, McmTopHud.Inline inline) { }
    private final Map<UUID, BarArgs> lastBar = new HashMap<>();

    /** owner 2026-12-16: redraws the player's top bar now with its last state (a banner appears / goes at once). */
    void redrawBar(Player p) {
        BarArgs a = lastBar.get(p.getUniqueId());
        if (a == null) bossBar(p, false, "", 0, 0f, null, null, null);
        else bossBar(p, a.show(), a.label(), a.seconds(), a.progress(), a.fill(), a.overlay(), a.inline());
    }

    /** owner 2026-12-15: second per-player bar for a game's hotbar status (McmGameContext.setHotbarStatus). */
    private final Map<UUID, BossBar> statusBars = new HashMap<>();

    /**
     * owner 2026-12-15: draws a game's status (Sky Battle: gold / diamonds) on the row of the team logo, starting 10 px
     * right of the screen centre, like MCC. The name is an invisible copy of the status followed by the status itself:
     * the client centres the pair, so the visible copy starts exactly at the centre whatever its width; the shader
     * hides the copy (marker #FE0194) and moves the status (marker #FE0188) above the hunger bar. Null hides the bar.
     */
    void statusBar(Player p, Component status) {
        BossBar b = statusBars.get(p.getUniqueId());
        if (status == null || !McmTopHud.packReady || !McmFx.hasPack(p)) { if (b != null) p.hideBossBar(b); return; }
        if (b == null) { b = BossBar.bossBar(Component.empty(), 0f, BossBar.Color.WHITE, BossBar.Overlay.PROGRESS); statusBars.put(p.getUniqueId(), b); }
        Component name = Component.empty().append(McmTopHud.marked(status, McmTopHud.HIDDEN)).append(McmTopHud.marked(status, McmTopHud.STATUS));
        if (!name.equals(b.name())) b.name(name);
        p.showBossBar(b);
    }

    /** Advance of {@link McmFx#topBar} (its plate: text width + 2 x 6 px padding, capped like McmFx.plate). */
    private static int measureBar(String label, int seconds, boolean show) {
        if (!show) return 0;
        String time = seconds < 0 ? "" : String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
        int tw = McmFx.hudWidth(seconds < 0 ? label : label + ": " + time);
        return Math.max(1, Math.min(511, tw + 12));
    }

    /** owner 2026-12-15: one team block of the MCC tab list (ranked by boosted event total). */
    record TabTeam(String team, int rank, int coins, List<TabMember> members, boolean out) { }
    record TabMember(String name, boolean dim) { }

    private static final TextColor TAB_RULE = TextColor.color(0xC8202C);
    /** Content width of the MCC tab list in GUI px (MCC ~207 px in its narrow font; ours uses the vanilla font). */
    private static final int TAB_MIN_W = 250;

    /**
     * owner 2026-12-15: MCC's TAB list (ref meltdown_refs/tab_menu): "MCC: CODE" in yellow, a red rule, "Game - GAME
     * COINS:" (lobby: "TOTAL COINS:" with the event totals), then every team ranked
     * {@code 1. icon Team Name ... 305 coin} in the team colour with its members on the line under it (offline /
     * knocked-out members dimmed, a crossed-out team all dimmed), and a red rule at the bottom. No "Presented by" line.
     * Every line is padded to the same width so the client's per-line centring keeps the columns aligned (exact pixel
     * spaces with the pack, plain spaces without). The player entries themselves are unlisted by the plugin.
     *
     * <p>owner 2026-12-15 (audit game-plugins/research/TABLIST_AUDIT.md): "it's supposed to take up the whole screen, the
     * line spacing is way too small". MCC's list (GUI scale 4 at 1080p) puts a team block every 76 screen px with the
     * members 26 px under the team and fills ~90 % of the screen height. Our text is the vanilla font, which at the
     * owner's GUI scale 3 is the same on-screen size as MCC's tab font, so each block is {@code blockLines} 9-px lines
     * (default 3: team row, members, blank = 81 screen px; members 27 px under the team, not raised any more). 2 is the
     * old compact layout (for GUI scale 4, where 3 makes 9-10 teams taller than the screen).
     *
     * <p>owner 2026-12-15 ("make it so its the same for all gui scales"): with the pack on a 1.21 / 1.21.1 client the
     * core shaders (resourcepack/src/overlay_hud.py TAB_GLSL, overlay mcm_hud_1211) scale the whole tab list about its
     * top centre so one GUI px of this layout is screen height / 360 px at every GUI scale: the list looks as it does
     * at GUI scale 3 on 1080p everywhere (10 teams, 3 lines: 88 % of the screen). The client marks it by its HUD layer
     * (z 2800), so nothing here changes for it; players without the pack keep the vanilla size.
     */
    void tab(Player p, String title, String game, List<TabTeam> teams, int blockLines) {
        boolean pack = McmFx.hasPack(p);
        boolean posFont = pack && McmTopHud.packReady;   // exact pixel spaces need the new pack font
        int gapLines = Math.max(0, Math.min(3, blockLines - 2));
        // widest content decides the width (every line padded to it)
        int w = TAB_MIN_W;
        List<Component[]> teamRows = new ArrayList<>();
        for (TabTeam t : teams) {
            TextColor col = color(scoring.teamColor(t.team()));
            TextColor dimCol = dim(col);
            TextColor nameCol = t.out() ? dimCol : col;
            Component left = Component.text(t.rank() + ". ", t.out() ? NamedTextColor.GRAY : VALUE).append(teamIcon(t.team(), pack))
                    .append(Component.text(" " + teamDisplay(t.team()), nameCol));
            Component right = Component.text(String.format(Locale.ROOT, "%,d", t.coins()), t.out() ? NamedTextColor.GRAY : VALUE)
                    .append(icon(COIN, pack, "⛃", NamedTextColor.GOLD));
            teamRows.add(new Component[]{left, right});
            w = Math.max(w, measure(left) + 12 + measure(right));
            int names = 0;
            for (TabMember m : t.members()) names += width(m.name());
            w = Math.max(w, names + 8 * Math.max(0, t.members().size() - 1) + 16);
        }
        Component header = Component.text(title == null || title.isBlank() ? "MCC" : title, NamedTextColor.YELLOW).append(Component.newline())
                .append(rule(w, posFont)).append(Component.newline())
                .append(Component.text(game == null ? "TOTAL COINS:" : game + " - GAME COINS:", VALUE)).append(Component.newline());
        for (int i = 0; i < teams.size(); i++) {
            TabTeam t = teams.get(i);
            Component[] row = teamRows.get(i);
            int gap = w - measure(row[0]) - measure(row[1]);
            // first team: one blank line under "GAME COINS:"; the others: end the members line + gapLines blank lines
            for (int g = 0; g < (i == 0 ? 1 : 1 + gapLines); g++) header = header.append(Component.newline());
            header = header.append(row[0]).append(pad(gap, posFont)).append(row[1]);
            header = header.append(Component.newline()).append(memberLine(t, w, posFont));
        }
        // the client always leaves one (empty) 9-px entry row between header and footer: rule ~24 px under the last members
        Component footer = rule(w, posFont);
        p.sendPlayerListHeaderAndFooter(header, footer);
    }

    /** Members spread over the width with equal gaps (MCC), first name flush left; vanilla font, a full line under the team. */
    private Component memberLine(TabTeam t, int w, boolean posFont) {
        TextColor col = color(scoring.teamColor(t.team()));
        List<TabMember> ms = t.members();
        if (ms.isEmpty()) return pad(w, posFont);
        int names = 0;
        for (TabMember m : ms) names += width(m.name());
        int usable = w - 16;   // MCC: the last name ends short of the coin column
        int gaps = ms.size() - 1;
        int gap = gaps == 0 ? 0 : Math.max(8, (usable - names) / gaps);
        Component out = Component.empty();
        int used = 0;
        for (int i = 0; i < ms.size(); i++) {
            TabMember m = ms.get(i);
            if (i > 0) { out = out.append(pad(gap, posFont)); used += gap; }
            out = out.append(Component.text(m.name(), m.dim() || t.out() ? dim(col) : col));
            used += width(m.name());
        }
        return out.append(pad(w - used, posFont));
    }

    /** Raised (1 px) copy of the vanilla ASCII font (pack font mcc:tabname, overlay_hud.py): the members sit close under their team, as in MCC. */
    static final Key TAB_NAME = Key.key("mcc", "tabname");

    /** Exact blank of {@code px} GUI px (pack: mcc:pos spaces; without: spaces of 4 px, rounded). */
    private static Component pad(int px, boolean pack) {
        if (px <= 0) return Component.empty();
        if (pack) return Component.text(McmTopHud.space(px)).font(McmTopHud.POS);
        return Component.text(" ".repeat(Math.max(1, Math.round(px / 4f))));
    }

    /** MCC's thin red rule across the tab list: struck-through blank of the full width. */
    private static Component rule(int w, boolean pack) {
        Component blank = pack ? Component.text(McmTopHud.space(w)).font(McmTopHud.POS) : Component.text(" ".repeat(Math.max(1, Math.round(w / 4f))));
        return blank.color(TAB_RULE).decorate(net.kyori.adventure.text.format.TextDecoration.STRIKETHROUGH);
    }

    /** Team colour darkened for offline / knocked-out players (MCC dims them). */
    static TextColor dim(TextColor c) {
        return TextColor.color((int) (c.red() * 0.5), (int) (c.green() * 0.5), (int) (c.blue() * 0.5));
    }

    /** Tab list name: team icon + name in the team colour (everyone has the pack, it is required). */
    void tabName(Player p) {
        String t = scoring.getTeam(p.getUniqueId());
        p.playerListName(teamIcon(t, true).append(Component.space()).append(Component.text(p.getName(), color(scoring.teamColor(t)))));
    }

    /**
     * Name tags above heads: on this viewer's current board (the core's, or a game's own board), a scoreboard team per
     * MCC team with the team colour and the team icon in front of the name. owner 2026-12-01: in every game mode.
     * A game team that only exists for no-collision (Race/TGTTOS) is taken over (ours never collide either); a game
     * team that holds one MCC team only gets our colour + icon; a mixed game team (ghost/karma) is left alone. Never throws.
     */
    /**
     * owner 2026-12-04 / 2026-12-07: health under every name in PvP games, as health points ("20 ❤" full, "19 ❤" after
     * one half heart, "0 ❤" dead; owner 2026-12-07, was the heart count), on this viewer's current board (same board choice as {@link #nametags}), so it follows
     * whichever board the viewer is really looking at. The score is the raw HP (0-20); each score carries a fixed number
     * format with the heart count, and the objective's display name is the red heart. {@code on=false} removes it.
     * Scores are pushed by {@link #health} on damage / heal / respawn / death and refreshed here every HUD pass.
     */
    void healthBelowName(Player viewer, boolean on) {
        try {
            Scoreboard sb = boardOf(viewer);
            if (sb == null) return;
            Objective o = sb.getObjective("mcmhp");
            if (!on) { if (o != null) o.unregister(); return; }
            if (o == null) {
                o = sb.registerNewObjective("mcmhp", Criteria.DUMMY, Component.text("❤", NamedTextColor.RED));
                o.setDisplaySlot(DisplaySlot.BELOW_NAME);
            } else if (o.getDisplaySlot() != DisplaySlot.BELOW_NAME) o.setDisplaySlot(DisplaySlot.BELOW_NAME);
            for (Player t : Bukkit.getOnlinePlayers()) setHp(o, t, hp(t));
        } catch (RuntimeException ignored) { }
    }

    /** Pushes one player's health to every board that shows it. */
    void health(Player target) {
        int v = hp(target);
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            try {
                Scoreboard sb = boardOf(viewer);
                Objective o = sb == null ? null : sb.getObjective("mcmhp");
                if (o != null) setHp(o, target, v);
            } catch (RuntimeException ignored) { }
        }
    }

    /** Score = HP; shown as the heart count ("10", "9.5") in white, followed by the objective's red heart. */
    private static void setHp(Objective o, Player t, int hp) {
        Score sc = o.getScore(t.getName());
        if (!sc.isScoreSet() || sc.getScore() != hp || sc.numberFormat() == null) {
            sc.setScore(hp);
            // owner 2026-12-07: show the raw health out of 20 ("20 ❤" full), not the heart count (was "10 ❤")
            sc.numberFormat(NumberFormat.fixed(Component.text(String.valueOf(hp), NamedTextColor.WHITE)));
        }
    }

    private static int hp(Player t) {
        return t.isDead() ? 0 : (int) Math.ceil(Math.max(0.0, t.getHealth()));
    }

    private Scoreboard boardOf(Player viewer) {
        Scoreboard sb = viewer.getScoreboard();
        if (sb == null || sb == Bukkit.getScoreboardManager().getMainScoreboard()) sb = boards.get(viewer.getUniqueId());
        return sb;
    }

    /** owner 2026-12-15: players an admin moved mid-game with "now": their name tag follows the new team even while the game's own team still lists them. */
    private final java.util.Set<String> movedMidGame = new java.util.HashSet<>();
    void markMovedMidGame(String name) { if (name != null) movedMidGame.add(name); }
    void clearMovedMidGame() { movedMidGame.clear(); }

    void nametags(Player viewer) {
        try {
            Scoreboard sb = viewer.getScoreboard();
            if (sb == null || sb == Bukkit.getScoreboardManager().getMainScoreboard()) sb = boards.get(viewer.getUniqueId());
            if (sb == null) return;
            for (Player o : Bukkit.getOnlinePlayers()) {
                String t = scoring.getTeam(o.getUniqueId());
                String tn = "mcmn_" + (teamIndex(t) < 0 ? "none" : String.valueOf(teamIndex(t)));
                org.bukkit.scoreboard.Team team = sb.getTeam(tn);
                if (team == null) {
                    team = sb.registerNewTeam(tn);
                    team.prefix(teamIcon(t, true).append(Component.space()));
                    team.color(NamedTextColor.nearestTo(color(scoring.teamColor(t))));
                    team.setOption(org.bukkit.scoreboard.Team.Option.COLLISION_RULE, org.bukkit.scoreboard.Team.OptionStatus.NEVER);
                    team.setAllowFriendlyFire(false);
                }
                org.bukkit.scoreboard.Team owner = sb.getEntryTeam(o.getName());
                if (owner != null && !owner.getName().startsWith("mcmn_")) {
                    boolean collisionOnly = owner.getName().equals("tg_nc")   // Race / TGTTOS no-collision team
                            || movedMidGame.contains(o.getName());              // moved mid-game: show the team the server has
                    if (!collisionOnly) {
                        if (sameMccTeam(owner)) {
                            owner.prefix(teamIcon(t, true).append(Component.space()));
                            if (!owner.hasColor()) owner.color(NamedTextColor.nearestTo(color(scoring.teamColor(t))));
                        }
                        continue;
                    }
                    owner.removeEntry(o.getName());
                }
                if (!team.hasEntry(o.getName())) {
                    for (org.bukkit.scoreboard.Team other : sb.getTeams()) if (other != team && other.getName().startsWith("mcmn_")) other.removeEntry(o.getName());
                    team.addEntry(o.getName());
                }
            }
        } catch (RuntimeException ignored) { }
    }

    /** True when every online entry of this team is on the same MCC team. */
    private boolean sameMccTeam(org.bukkit.scoreboard.Team team) {
        String first = null;
        for (String e : team.getEntries()) {
            Player p = Bukkit.getPlayerExact(e);
            if (p == null) continue;
            String t = scoring.getTeam(p.getUniqueId());
            if (t == null) return false;
            if (first == null) first = t; else if (!first.equals(t)) return false;
        }
        return first != null;
    }

    /**
     * owner 2026-12-07: join / leave line in place of the vanilla "joined the game": team icon + name in the team colour
     * + " joined" / " left" in grey. No team (spectator, staff, unassigned): the whole line in grey, no icon.
     */
    Component presence(String name, String team, boolean joined, boolean viewerPack) {
        Component verb = Component.text(joined ? " joined" : " left", NamedTextColor.GRAY);
        if (team == null) return Component.text(name, NamedTextColor.GRAY).append(verb);
        return teamIcon(team, viewerPack).append(Component.space())
                .append(Component.text(name, color(scoring.teamColor(team)))).append(verb);
    }

    Component chat(Player source, Component message, boolean viewerPack) {
        String t = scoring.getTeam(source.getUniqueId());
        return teamIcon(t, viewerPack).append(Component.space())
                .append(Component.text(source.getName(), color(scoring.teamColor(t))))
                .append(Component.text(": ", NamedTextColor.WHITE)).append(message.colorIfAbsent(NamedTextColor.WHITE));
    }

    void forget(Player p) {
        boards.remove(p.getUniqueId());
        lastBar.remove(p.getUniqueId());
        banners.forget(p);
        BossBar b = bars.remove(p.getUniqueId());
        if (b != null) p.hideBossBar(b);
        BossBar st = statusBars.remove(p.getUniqueId());
        if (st != null) p.hideBossBar(st);
    }
}
