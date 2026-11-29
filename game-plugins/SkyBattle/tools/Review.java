import com.mcm.games.skybattle.SkyModel;
import com.mcm.games.skybattle.loot.Loot;
import com.mcm.games.skybattle.map.Islands;
import com.mcm.games.skybattle.map.SkyBattleMap;
import com.mcm.games.skybattle.map.Tpl;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.zip.GZIPOutputStream;

/**
 * Offline Sky Battle review tool (no Bukkit). Writes, into outDir:
 *   dumps/<view>.mcmdump.gz  block dumps for tools/render_preview.py (one or more views per island, sample maps)
 *   review.json              island stats, every loot table with odds, sample rolls, mid-deal statistics, map notes
 * Usage: java Review outDir [seed]
 */
public final class Review {
    interface Keep { boolean keep(int x, int y, int z, String b); }

    static final StringBuilder J = new StringBuilder();
    static final int MID_CHESTS = Islands.byId("mid", 1).chests.size();

    public static void main(String[] args) throws Exception {
        File out = new File(args.length > 0 ? args[0] : "tools/out");
        File dumps = new File(out, "dumps");
        dumps.mkdirs();
        long seed = args.length > 1 ? Long.parseLong(args[1]) : 20261125L;
        List<String> views = new ArrayList<>();

        J.append("{\"islands\":[");
        boolean first = true;
        for (String id : Islands.ALL) {
            Tpl t = Islands.byId(id, seed);
            views.add(dumpTpl(t, dumps, id + "_a", (x, y, z, b) -> true, false));
            if (id.startsWith("cave") || id.equals("enchanting")) {
                // x-ray: plain rock removed, ores drawn as their storage blocks (the renderer shows ores as stone)
                views.add(dumpTpl(t, dumps, id + "_xray", (x, y, z, b) -> isOre(b) || b.contains("chest") || b.contains("torch"), true));
                views.add(dumpTpl(t, dumps, id + "_cut", (x, y, z, b) -> x <= 0, true));
            }
            if (id.equals("mid")) {
                views.add(dumpTpl(t, dumps, "mid_vault", (x, y, z, b) -> y <= -6 && y >= -11 && Math.abs(x) <= 13 && Math.abs(z) <= 13, false));
                views.add(dumpTpl(t, dumps, "mid_keep", (x, y, z, b) -> Math.abs(x) <= 7 && Math.abs(z) <= 7 && z >= 0 && y >= -11, false));
            }
            if (id.equals("dungeon_crypt")) views.add(dumpTpl(t, dumps, id + "_cut", (x, y, z, b) -> x <= 0, false));
            if (id.equals("dungeon_pit") || id.equals("treasure_geode") || id.equals("mid") || id.equals("wizard_tower")
                    || id.equals("spawn"))
                views.add(dumpTpl(t, dumps, id + "_cut", (x, y, z, b) -> z <= 0, false));
            if (!first) J.append(',');
            first = false;
            islandJson(t, id);
            if (id.equals("mid")) { J.setLength(J.length() - 1); J.append(",\"walk\":").append(q(midWalk(t))).append('}'); }
            if (id.startsWith("cave_crag")) J.setLength(J.length() - 1);
            if (id.startsWith("cave_crag")) J.append(",\"walk\":").append(q(crawWalk(t))).append('}');
        }
        J.append("],");

        // loot tables
        J.append("\"tables\":[");
        first = true;
        Random r = new Random(seed);
        for (Loot.Table t : Loot.TABLES.values()) {
            if (!first) J.append(',');
            first = false;
            J.append("{\"id\":").append(q(t.id())).append(",\"title\":").append(q(t.title())).append(",\"fixed\":[");
            for (int i = 0; i < t.fixed().size(); i++) {
                Loot.Spec s = t.fixed().get(i);
                if (i > 0) J.append(',');
                J.append(q(specLabel(s)));
            }
            J.append("],\"categories\":[");
            for (int i = 0; i < t.categories().size(); i++) { if (i > 0) J.append(','); categoryJson(t.categories().get(i)); }
            J.append("],\"samples\":[");
            int n = t.categories().isEmpty() ? 1 : 3;
            for (int i = 0; i < n; i++) { if (i > 0) J.append(','); stacksJson(Loot.roll(t, r)); }
            J.append("]}");
        }
        J.append("],");

        // mid: per-chest categories, bag sizes, sample deals and statistics
        J.append("\"mid\":{\"perChest\":[");
        for (int i = 0; i < Loot.MID_PER_CHEST.size(); i++) { if (i > 0) J.append(','); categoryJson(Loot.MID_PER_CHEST.get(i)); }
        J.append("],\"deals\":[");
        int[] teamCounts = {4, 8};
        for (int ti = 0; ti < teamCounts.length; ti++) {
            int teams = teamCounts[ti];
            if (ti > 0) J.append(',');
            J.append("{\"teams\":").append(teams).append(",\"bag\":");
            Map<String, Integer> bag = new TreeMap<>();
            for (Loot.Stack s : Loot.midBag(teams, new Random(1))) bag.merge(s.id(), s.amount(), Integer::sum);
            mapJson(bag);
            J.append(",\"chests\":[");
            List<List<Loot.Stack>> deal = Loot.dealMid(MID_CHESTS, teams, new Random(seed + teams));
            for (int c = 0; c < deal.size(); c++) { if (c > 0) J.append(','); stacksJson(deal.get(c)); }
            J.append("]");
            // statistics over many simulated games
            int games = 5000, maxD = 0, boots = 0, chestsWithDia = 0;
            long diaSum = 0;
            int[] hist = new int[9];
            for (int g = 0; g < games; g++) {
                boolean bootsGame = false;
                for (List<Loot.Stack> ch : Loot.dealMid(MID_CHESTS, teams, new Random(g * 7919L + teams))) {
                    int d = 0;
                    for (Loot.Stack s : ch) { d += s.diamondValue(); if (s.id().equals("diamond_boots")) bootsGame = true; }
                    diaSum += d;
                    maxD = Math.max(maxD, d);
                    hist[Math.min(8, d)]++;
                    if (d > 0) chestsWithDia++;
                }
                if (bootsGame) boots++;
            }
            J.append(",\"stats\":{\"games\":").append(games)
                    .append(",\"avgDiamondsPerChest\":").append(String.format("%.2f", diaSum / (games * (double) MID_CHESTS)))
                    .append(",\"avgDiamondsPerGame\":").append(String.format("%.1f", diaSum / (double) games))
                    .append(",\"maxDiamondsInOneChest\":").append(maxD)
                    .append(",\"chestsWithDiamondsPct\":").append(String.format("%.1f", 100.0 * chestsWithDia / (games * (double) MID_CHESTS)))
                    .append(",\"gamesWithDiamondBootsPct\":").append(String.format("%.1f", 100.0 * boots / games))
                    .append(",\"hist\":[");
            for (int i = 0; i < hist.length; i++) { if (i > 0) J.append(','); J.append(String.format("%.2f", 100.0 * hist[i] / (games * (double) MID_CHESTS))); }
            J.append("]}}");
        }
        J.append("]},");

        J.append("\"sacrifice\":");
        categoryJson(Loot.SACRIFICE_REWARD);
        J.append(",\"trades\":[");
        for (int i = 0; i < Loot.TRADES.size(); i++) {
            String[] tr = Loot.TRADES.get(i);
            if (i > 0) J.append(',');
            J.append(q(tr[1] + "x " + tr[0] + " -> " + tr[3] + "x " + tr[2]));
        }
        J.append("],\"spells\":{");
        first = true;
        for (Map.Entry<String, String[]> e : Loot.SPELLS.entrySet()) {
            if (!first) J.append(',');
            first = false;
            J.append(q(e.getKey())).append(':').append(q(e.getValue()[1] + " (looks like " + e.getValue()[0] + ")"));
        }
        J.append("},\"rosters\":{");
        first = true;
        for (Map.Entry<String, List<String>> e : Loot.ROSTERS.entrySet()) {
            if (!first) J.append(',');
            first = false;
            J.append(q(e.getKey())).append(":[");
            for (int i = 0; i < e.getValue().size(); i++) { if (i > 0) J.append(','); J.append(q(e.getValue().get(i))); }
            J.append(']');
        }
        J.append("},");

        // sample maps
        J.append("\"maps\":[");
        int[] mapTeams = {2, 4, 8, 10};
        for (int i = 0; i < mapTeams.length; i++) {
            int teams = mapTeams[i];
            SkyModel m = SkyBattleMap.generate(teams, seed + teams);
            views.add(dumpModel(m, dumps, "map" + teams + "_full"));
            if (i > 0) J.append(',');
            J.append("{\"teams\":").append(teams).append(",\"seed\":").append(seed + teams)
                    .append(",\"spawnRadius\":").append(m.spawnRadius).append(",\"mapRadius\":").append(m.mapRadius)
                    .append(",\"minY\":").append(m.minY).append(",\"maxY\":").append(m.maxY)
                    .append(",\"chests\":").append(m.chests.size()).append(",\"notes\":");
            mapJson(m.notes);
            J.append(",\"islands\":[");
            for (int k = 0; k < m.islands.size(); k++) {
                SkyModel.Island is = m.islands.get(k);
                if (k > 0) J.append(',');
                J.append("{\"id\":").append(q(is.id())).append(",\"theme\":").append(q(is.theme().name()))
                        .append(",\"x\":").append(is.x()).append(",\"y\":").append(is.y()).append(",\"z\":").append(is.z())
                        .append(",\"r\":").append(is.radius()).append('}');
            }
            J.append("]}");
            System.out.println("map " + teams + " teams: " + m.notes);
        }
        J.append("]}");
        Files.write(new File(out, "review.json").toPath(), J.toString().getBytes(StandardCharsets.UTF_8));
        Files.write(new File(out, "views.txt").toPath(), String.join("\n", views).getBytes(StandardCharsets.UTF_8));
        System.out.println("review.json + " + views.size() + " dumps written to " + out);
    }

    // ------------------------------------------------------------------ helpers

    /** Mid walk test: from outside the south gate, every chest reachable, plus wall-walk, tower tops and vault. */
    static String midWalk(Tpl t) {
        StringBuilder sb = new StringBuilder();
        int bad = com.mcm.games.skybattle.map.Walk.badLadders(t, sb);
        java.util.Set<Long> r = com.mcm.games.skybattle.map.Walk.reach(t, new int[]{0, 1, -21}, 30, -15, 30);
        int ok = 0;
        StringBuilder miss = new StringBuilder();
        for (Object[] c : t.chests) {
            int x = (int) c[0], y = (int) c[1], z = (int) c[2];
            boolean hit = false;
            int[][] n = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] d : n) for (int dy = -1; dy <= 0; dy++) if (r.contains(com.mcm.games.skybattle.map.Tpl.key2(x + d[0], y + dy, z + d[1]))) hit = true;
            if (hit) ok++; else miss.append(' ').append(x).append(',').append(y).append(',').append(z);
        }
        boolean wallWalk = false, towerTop = false, vault = false;
        for (long k : r) {
            int y = Tpl.ky(k), x = Tpl.kx(k), z = Tpl.kz(k);
            double d = Math.hypot(x, z);
            if (y == 7 && d >= 15.5 && d < 17.5) wallWalk = true;
            if (y == 13 && d > 14) towerTop = true;
            if (y == -9 && Math.abs(x) <= 7 && Math.abs(z) <= 7) vault = true;
        }
        String res = ok + "/" + t.chests.size() + " chests reachable" + (miss.length() > 0 ? " (missing:" + miss + ")" : "")
                + "; wall-walk " + (wallWalk ? "yes" : "NO") + ", tower tops " + (towerTop ? "yes" : "NO") + ", vault " + (vault ? "yes" : "NO")
                + "; " + (bad == 0 ? "all ladders supported" : bad + " unsupported ladders");
        System.out.println("mid: " + res);
        if (bad > 0) System.out.print(sb);
        return res;
    }

    /** Ore Crag walk test: chamber <-> top, chamber -> balcony, ladders supported. */
    static String crawWalk(Tpl t) {
        StringBuilder sb = new StringBuilder();
        int bad = com.mcm.games.skybattle.map.Walk.badLadders(t, sb);
        int[] chamber = {2, -11, 0};
        java.util.Set<Long> fromChamber = com.mcm.games.skybattle.map.Walk.reach(t, chamber, 16, -30, 20);
        int maxY = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE;
        for (long k : fromChamber) { maxY = Math.max(maxY, Tpl.ky(k)); minZ = Math.min(minZ, Tpl.kz(k)); }
        // a top start: highest walkable cell near the middle
        // top start: the deck (variants 1, 2) or the quarry's upper terrace (variant 3)
        int[] top = t.name.endsWith("3") ? new int[]{5, 1, 0} : new int[]{-2, 3, 0};
        if (com.mcm.games.skybattle.map.Walk.reach(t, top, 0, top[1], top[1]).isEmpty()) top = null;
        boolean back = false;
        if (top != null) {
            java.util.Set<Long> fromTop = com.mcm.games.skybattle.map.Walk.reach(t, top, 16, -30, 20);
            for (long k : fromTop) if (Tpl.ky(k) == -11 && Math.abs(Tpl.kx(k)) <= 3 && Math.abs(Tpl.kz(k)) <= 3) back = true;
        }
        String res = (bad == 0 ? "all ladders supported" : bad + " unsupported ladders") + "; from the chamber a player reaches y "
                + maxY + " (top) and z " + minZ + " (balcony side); top start "
                + (top == null ? "none" : top[0] + "," + top[1] + "," + top[2]) + " -> chamber: " + (back ? "yes" : "NO");
        System.out.println(t.name + ": " + res);
        if (bad > 0) System.out.print(sb);
        return res;
    }

    static boolean isOre(String b) { return b.contains("_ore"); }

    static String oreStandIn(String b) {
        if (b.contains("coal_ore")) return "minecraft:coal_block";
        if (b.contains("copper_ore")) return "minecraft:raw_copper_block";
        if (b.contains("iron_ore")) return "minecraft:raw_iron_block";
        if (b.contains("diamond_ore")) return "minecraft:diamond_block";
        if (b.contains("lapis_ore")) return "minecraft:lapis_block";
        return b;
    }

    static void islandJson(Tpl t, String id) {
        int[] mn = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, mx = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        Map<String, Integer> ores = new TreeMap<>();
        for (Map.Entry<Long, String> e : t.blocks.entrySet()) {
            long k = e.getKey();
            int x = Tpl.kx(k), y = Tpl.ky(k), z = Tpl.kz(k);
            mn[0] = Math.min(mn[0], x); mn[1] = Math.min(mn[1], y); mn[2] = Math.min(mn[2], z);
            mx[0] = Math.max(mx[0], x); mx[1] = Math.max(mx[1], y); mx[2] = Math.max(mx[2], z);
            if (isOre(e.getValue())) ores.merge(e.getValue().replace("minecraft:", ""), 1, Integer::sum);
        }
        J.append("{\"id\":").append(q(id)).append(",\"blocks\":").append(t.blocks.size())
                .append(",\"size\":").append(q((mx[0] - mn[0] + 1) + " x " + (mx[2] - mn[2] + 1) + " wide, " + (mx[1] - mn[1] + 1) + " tall"))
                .append(",\"chests\":[");
        for (int i = 0; i < t.chests.size(); i++) { if (i > 0) J.append(','); J.append(q((String) t.chests.get(i)[3])); }
        J.append("],\"ores\":");
        mapJson(ores);
        J.append(",\"spawns\":").append(t.spawns.size()).append(",\"villagers\":").append(t.villagers.size())
                .append(",\"shrines\":").append(t.shrines.size()).append(",\"mobSpots\":").append(t.mobSpots.size())
                .append(",\"teamMarkers\":").append(t.markers.size()).append('}');
    }

    static void categoryJson(Loot.Category c) {
        String picks = c.chance() < 1
                ? (c.maxPicks() > 1 ? Math.round(c.chance() * 100) + "% chance, up to " + c.maxPicks() : Math.round(c.chance() * 100) + "% chance")
                : c.minPicks() == c.maxPicks() ? "" + c.minPicks() : c.minPicks() + "-" + c.maxPicks();
        J.append("{\"name\":").append(q(c.name())).append(",\"picks\":").append(q(picks))
                .append(",\"entries\":[");
        int total = 0;
        for (Loot.Entry e : c.entries()) total += e.weight();
        for (int i = 0; i < c.entries().size(); i++) {
            Loot.Entry e = c.entries().get(i);
            if (i > 0) J.append(',');
            StringBuilder items = new StringBuilder();
            for (Loot.Spec s : e.specs()) { if (items.length() > 0) items.append(" + "); items.append(specLabel(s)); }
            if (items.length() == 0) items.append("(nothing)");
            J.append("{\"name\":").append(q(e.name())).append(",\"items\":").append(q(items.toString()))
                    .append(",\"weight\":").append(e.weight())
                    .append(",\"pct\":").append(String.format("%.1f", 100.0 * e.weight() / total)).append('}');
        }
        J.append("]}");
    }

    static String specLabel(Loot.Spec s) {
        String amt = s.min() == s.max() ? "" + s.min() : s.min() + "-" + s.max();
        StringBuilder sb = new StringBuilder(amt).append("x ").append(s.id());
        if (s.potion() != null) sb.append(" (").append(s.potion()).append(")");
        if (!s.enchants().isEmpty()) sb.append(" ").append(s.enchants().toString().replace("=", " "));
        return sb.toString();
    }

    static void stacksJson(List<Loot.Stack> st) {
        J.append('[');
        for (int i = 0; i < st.size(); i++) { if (i > 0) J.append(','); J.append(q(st.get(i).label().replace("=", " "))); }
        J.append(']');
    }

    static void mapJson(Map<String, ?> m) {
        J.append('{');
        boolean f = true;
        for (Map.Entry<String, ?> e : m.entrySet()) {
            if (!f) J.append(',');
            f = false;
            J.append(q(e.getKey())).append(':');
            if (e.getValue() instanceof Number) J.append(e.getValue()); else J.append(q(String.valueOf(e.getValue())));
        }
        J.append('}');
    }

    static String q(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }

    static String dumpTpl(Tpl t, File dir, String name, Keep k, boolean ores) throws IOException {
        List<int[]> pos = new ArrayList<>();
        List<String> st = new ArrayList<>();
        for (Map.Entry<Long, String> e : t.blocks.entrySet()) {
            long key = e.getKey();
            int x = Tpl.kx(key), y = Tpl.ky(key), z = Tpl.kz(key);
            if (!k.keep(x, y, z, e.getValue())) continue;
            pos.add(new int[]{x, y, z});
            st.add(ores ? oreStandIn(e.getValue()) : e.getValue());
        }
        // villager stand-in: a 2-tall emerald/green column so the trader's spot is visible
        for (int[] v : t.villagers) if (k.keep(v[0], v[1], v[2], "villager")) {
            pos.add(new int[]{v[0], v[1], v[2]}); st.add("minecraft:green_wool");
            pos.add(new int[]{v[0], v[1] + 1, v[2]}); st.add("minecraft:emerald_block");
        }
        write(new File(dir, name + ".mcmdump.gz"), pos, st);
        return name;
    }

    static String dumpModel(SkyModel m, File dir, String name) throws IOException {
        List<int[]> pos = new ArrayList<>();
        List<String> st = new ArrayList<>();
        m.blocks.forEach((x, y, z, s) -> { pos.add(new int[]{x, y, z}); st.add(s); });
        write(new File(dir, name + ".mcmdump.gz"), pos, st);
        return name;
    }

    static void write(File f, List<int[]> pos, List<String> st) throws IOException {
        int[] mn = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, mx = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (int[] p : pos) for (int i = 0; i < 3; i++) { mn[i] = Math.min(mn[i], p[i]); mx[i] = Math.max(mx[i], p[i]); }
        try (BufferedWriter w = new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(new FileOutputStream(f)), StandardCharsets.UTF_8))) {
            w.write("MCMDUMP 1 " + (mx[0] - mn[0] + 1) + " " + (mx[1] - mn[1] + 1) + " " + (mx[2] - mn[2] + 1) + "\n");
            for (int i = 0; i < pos.size(); i++) {
                int[] p = pos.get(i);
                w.write((p[0] - mn[0]) + " " + (p[1] - mn[1]) + " " + (p[2] - mn[2]) + " " + st.get(i) + "\n");
            }
        }
    }
}
