package com.mcm.games.pw28;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Parkour Warrior 28 course as data: the datapack's checkpoint markers (load.mcfunction), challenge names
 * (langpack.mcfunction) and animated sections, read from {@code <world>/pw28/course.yml} (written by
 * tools/pw28_extract.py). Pure data, no Bukkit world access.
 *
 * Checkpoint ids follow the datapack: -1 start, 0/20/40/60/80 the five hubs (intersections), x1..x3 a hub's bonus
 * path (bronze/silver/gold), (x+1)1..(x+1)3 the main challenges of a zone, 100 after M5-3, 101 the ending fork,
 * 111 easy, 121..123 medium, 131..133 hard.
 */
public final class Course {

    /** One checkpoint marker. {@code label} ("§7[M1-2]") and {@code name} ("§aThe Sandy Steps") are empty for hubs/finish markers. */
    public record Cp(int id, String tag, double x, double y, double z, float yaw, boolean phantom, String label, String name) { }

    /** One animated section (see Anims). */
    public record Anim(String type, String tag, int x, int y, int z, double p, int gateFrom, int gateTo,
                       List<String> states, int[] clear, List<int[]> sounds, int clearWithin, int killBeyond, int stepTicks) { }

    public final List<Cp> checkpoints;
    public final Map<Integer, Cp> byId;
    public final Map<String, Cp> byTag;
    public final Map<Integer, String> zones;
    public final Map<String, String> texts;
    public final List<Anim> anims;
    public final double radius;
    public final double fallBelow;
    public final int[] gate;
    public final String credit, title;
    public final File structuresDir;

    private Course(List<Cp> cps, Map<Integer, String> zones, Map<String, String> texts, List<Anim> anims,
                   double radius, double fallBelow, int[] gate, String credit, String title, File structuresDir) {
        this.checkpoints = Collections.unmodifiableList(cps);
        Map<Integer, Cp> id = new HashMap<>();
        Map<String, Cp> tag = new HashMap<>();
        for (Cp c : cps) {
            if (!c.phantom()) id.putIfAbsent(c.id(), c);      // phantom finish markers share the id of their ending's last checkpoint
            tag.put(c.tag(), c);
        }
        this.byId = id;
        this.byTag = tag;
        this.zones = zones;
        this.texts = texts;
        this.anims = anims;
        this.radius = radius;
        this.fallBelow = fallBelow;
        this.gate = gate;
        this.credit = credit;
        this.title = title;
        this.structuresDir = structuresDir;
    }

    /** Loads {@code <worldFolder>/pw28/course.yml}; throws with a readable message when it is missing or broken. */
    public static Course load(File worldFolder) {
        File dir = new File(worldFolder, "pw28");
        File f = new File(dir, "course.yml");
        if (!f.isFile()) throw new IllegalStateException("missing " + f + " (run tools/pw28_extract.py)");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        List<Cp> cps = new ArrayList<>();
        for (Map<?, ?> m : y.getMapList("checkpoints")) {
            cps.add(new Cp(i(m.get("id")), s(m.get("tag")), d(m.get("x")), d(m.get("y")), d(m.get("z")), (float) d(m.get("yaw")),
                    Boolean.TRUE.equals(m.get("phantom")), s(m.get("label")), s(m.get("name"))));
        }
        if (cps.isEmpty()) throw new IllegalStateException(f + " has no checkpoints");
        Map<Integer, String> zones = new LinkedHashMap<>();
        var zs = y.getConfigurationSection("zones");
        if (zs != null) for (String k : zs.getKeys(false)) zones.put(Integer.parseInt(k), zs.getString(k));
        Map<String, String> texts = new HashMap<>();
        var ts = y.getConfigurationSection("texts");
        if (ts != null) for (String k : ts.getKeys(false)) texts.put(k, ts.getString(k));
        List<Anim> anims = new ArrayList<>();
        for (Map<?, ?> m : y.getMapList("anims")) {
            List<?> at = (List<?>) m.get("at");
            List<?> g = m.get("gate") instanceof List<?> l ? l : List.of(-1000, 1000);
            List<String> states = new ArrayList<>();
            if (m.get("states") instanceof List<?> sl) for (Object o : sl) states.add(String.valueOf(o));
            int[] clear = null;
            if (m.get("clear") instanceof List<?> cl) clear = new int[]{i(cl.get(0)), i(cl.get(1)), i(cl.get(2))};
            List<int[]> sounds = new ArrayList<>();
            if (m.get("sounds") instanceof List<?> sl) for (Object o : sl) if (o instanceof List<?> p) sounds.add(new int[]{i(p.get(0)), i(p.get(1)), i(p.get(2))});
            anims.add(new Anim(s(m.get("type")), s(m.get("tag")), i(at.get(0)), i(at.get(1)), i(at.get(2)), d(m.get("p")),
                    i(g.get(0)), i(g.get(1)), states, clear, sounds,
                    m.get("clear-within") == null ? 39 : i(m.get("clear-within")),
                    m.get("kill-beyond") == null ? 44 : i(m.get("kill-beyond")),
                    m.get("step-ticks") == null ? 3 : i(m.get("step-ticks"))));
        }
        List<Integer> gl = y.getIntegerList("gate");
        int[] gate = gl.size() == 6 ? gl.stream().mapToInt(Integer::intValue).toArray() : null;
        return new Course(cps, zones, texts, anims, y.getDouble("radius", 6), y.getDouble("fall-below", 16), gate,
                y.getString("credit", ""), y.getString("title", "Parkour Warrior"), new File(dir, "structures"));
    }

    public Cp start() { return byId.get(-1); }

    /** Hub (intersection) of the stage a bonus checkpoint belongs to: 0..9 -> 0, 20..29 -> 20, ... */
    public static int hubOf(int cp) { return (cp / 20) * 20; }

    /** True for a bonus-path checkpoint (B1-1 .. B5-3 starts): x1..x3 with x even. */
    public static boolean isBonus(int cp) { return cp >= 0 && cp < 100 && cp % 20 >= 1 && cp % 20 <= 9; }

    /** Ending of a checkpoint: 1 easy, 2 medium, 3 hard, 0 none. */
    public static int endingOf(int cp) { return cp >= 110 && cp < 120 ? 1 : cp >= 120 && cp < 130 ? 2 : cp >= 130 && cp < 140 ? 3 : 0; }

    /** Main challenge index 1..15 completed by reaching checkpoint {@code cp} (12 -> M1-1 ... 100 -> M5-3), 0 if none. */
    public static int mainCompletedBy(int cp) {
        if (cp >= 0 && cp <= 100 && cp % 20 == 0 && cp > 0) return (cp / 20) * 3;          // 20 -> 3 (M1-3), 100 -> 15
        if (cp > 0 && cp < 100 && (cp % 20 == 12 || cp % 20 == 13)) return (cp / 20) * 3 + (cp % 20 - 11);   // 12 -> 1, 13 -> 2
        return 0;
    }

    /** Medal tier earned on a bonus path by reaching {@code cp}: 1 bronze (x2), 2 silver (x3), 0 none. Gold = portal. */
    public static int bonusMedalBy(int cp) {
        if (!isBonus(cp)) return 0;
        return cp % 20 == 2 ? 1 : cp % 20 == 3 ? 2 : 0;
    }

    /** "M2-1" / "B3-2" / "E-M2" id of the challenge that starts at checkpoint cp, or null. */
    public static String challengeId(int cp) {
        if (isBonus(cp)) return "B" + (cp / 20 + 1) + "-" + (cp % 20);
        if (cp > 0 && cp < 100 && cp % 20 >= 11 && cp % 20 <= 13) return "M" + (cp / 20 + 1) + "-" + (cp % 20 - 10);
        int e = endingOf(cp);
        if (e > 0) return "E" + "EMH".charAt(e - 1) + "-" + (cp % 10);
        return null;
    }

    /** Nearest non-phantom-or-phantom checkpoint within the radius of (x,y,z), or null. Phantom markers count (datapack). */
    public Cp near(double x, double y, double z) {
        Cp best = null;
        double bd = radius * radius;
        for (Cp c : checkpoints) {
            double dx = c.x() - x, dy = c.y() - y, dz = c.z() - z;
            double d = dx * dx + dy * dy + dz * dz;
            if (d <= bd) { bd = d; best = c; }
        }
        return best;
    }

    /** The checkpoint of a phantom/real marker as a respawn: phantom markers resolve to the real one of the same id. */
    public Cp respawn(int id) {
        Cp c = byId.get(id);
        return c != null ? c : start();
    }

    /** Name of the challenge that starts at checkpoint {@code cp} ("§aThe Sandy Steps"), "" if none. */
    public String nameOf(int cp) {
        Cp c = byId.get(cp);
        return c == null ? "" : c.name();
    }

    public String text(String key, String def) {
        String v = texts.get(key);
        return v == null || v.isEmpty() ? def : v;
    }

    private static String s(Object o) { return o == null ? "" : String.valueOf(o); }
    private static double d(Object o) { return o instanceof Number n ? n.doubleValue() : o == null ? 0 : Double.parseDouble(String.valueOf(o)); }
    private static int i(Object o) { return (int) Math.round(d(o)); }
}
