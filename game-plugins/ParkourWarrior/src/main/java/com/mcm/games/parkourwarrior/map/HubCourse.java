package com.mcm.games.parkourwarrior.map;

import com.mcm.games.parkourwarrior.CourseModel;
import com.mcm.games.parkourwarrior.CourseModel.Box;
import com.mcm.games.parkourwarrior.CourseModel.Difficulty;
import com.mcm.games.parkourwarrior.CourseModel.Kind;
import com.mcm.games.parkourwarrior.CourseModel.Pos;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A real MCC-style Parkour Warrior map imported 1:1 (runtime data in {@code maps/<id>/}): the whole block file as it is and
 * the course graph the game already plays (hubs with a main line and a 3-challenge bonus path, a fork, Easy / Medium /
 * Hard endings), with the source's command / datapack logic replaced by plugin code. Written by {@code tools/pw28_import.py}
 * (Parkour Warrior 28). {@code course.txt} (first directive {@code format hub}):
 *
 * <pre>
 * format hub
 * map ID / title TEXT / credit TEXT / blocks FILE.mcmi.gz   (MCMI v1, course coordinates)
 * start X Y Z YAW                         spawn (repeatable)
 * zone S NAME...                          zone name of stage S
 * hub S X Y Z YAW bonus X Y Z YAW         hub of stage S: respawn + start of its bonus path
 * ob ID entry X Y Z YAW pad X0 Y0 Z0 X1 Y1 Z1 kill Y area X0 Z0 X1 Z1 name NAME...
 *                                         obstacle M&lt;s&gt;-&lt;i&gt; / B&lt;s&gt;-&lt;i&gt; / E-EASY|MEDIUM|HARD-&lt;i&gt;: respawn while attempting it,
 *                                         completion box (feet blocks), fall height, x/z extent
 * fork X Y Z YAW                          the fork (respawn after the last main challenge, ending switch)
 * finish EASY|MEDIUM|HARD X0 Y0 Z0 X1 Y1 Z1   finish box of an ending
 * overview NAME... X Y Z PITCH            spectator view
 * sign X Y Z L1|L2|L3|L4                  sign text (front)
 * label X Y Z TEXT...                     floating text ('&amp;' colours)
 * cycle OBSTACLE TAG step N phase N destroy true|false     block animation ({@link CourseModel.Cycle}) up to 'end':
 *   palette STATE...                      block states (index 0..35)
 *   cell X Y Z CHARS                      one char per frame: palette index in base 36
 *   sound X Y Z KEY                       sound played there on every frame change
 * end
 * </pre>
 */
public final class HubCourse {
    private HubCourse() {}

    /** True when {@code dir/course.txt} starts with {@code format hub}. */
    public static boolean isHub(File dir) {
        if (dir == null) return false;
        File f = new File(dir, "course.txt");
        if (!f.isFile()) return false;
        try {
            for (String raw : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
                String l = raw.strip();
                if (!l.isEmpty() && l.charAt(0) == '﻿') l = l.substring(1);
                if (l.isEmpty() || l.startsWith("#")) continue;
                return l.equals("format hub");
            }
        } catch (IOException ignored) { }
        return false;
    }

    private static final Pattern MAIN = Pattern.compile("([MB])(\\d+)-(\\d+)"), END = Pattern.compile("E-(EASY|MEDIUM|HARD)-(\\d+)");

    private static double d(String s) { return Double.parseDouble(s); }
    private static int i(String s) { return Integer.parseInt(s); }
    private static Pos pos(String[] t, int k) { return new Pos(d(t[k]), d(t[k + 1]), d(t[k + 2]), (float) d(t[k + 3])); }
    private static Box box(String[] t, int k) { return new Box(i(t[k]), i(t[k + 1]), i(t[k + 2]), i(t[k + 3]), i(t[k + 4]), i(t[k + 5])); }
    private static String rest(String[] t, int from) { return String.join(" ", Arrays.copyOfRange(t, from, t.length)); }
    private static int at(String[] t, String word) {
        for (int k = 0; k < t.length; k++) if (t[k].equals(word)) return k;
        throw new IllegalArgumentException("missing '" + word + "'");
    }

    /** Cycle under construction. */
    private static final class Cy {
        String ob, tag;
        int step, phase;
        boolean destroy;
        final List<String> palette = new ArrayList<>();
        final List<CourseModel.BlockPos> cells = new ArrayList<>(), sounds = new ArrayList<>();
        final List<String> codes = new ArrayList<>();
        String sound = "";
    }

    public static CourseModel load(long seed, File dir) {
        CourseModel m = new CourseModel(seed);
        List<String> problems = new ArrayList<>();
        String blocksFile = null, title = null;
        Map<Integer, String> zones = new TreeMap<>();
        Map<Integer, Pos[]> hubs = new TreeMap<>();
        Cy cy = null;
        int ln = 0;
        try {
            for (String raw : Files.readAllLines(new File(dir, "course.txt").toPath(), StandardCharsets.UTF_8)) {
                ln++;
                String l = raw.strip();
                if (!l.isEmpty() && l.charAt(0) == '﻿') l = l.substring(1);
                if (l.isEmpty() || l.startsWith("#")) continue;
                String[] t = l.split("\\s+");
                try {
                    if (cy != null) {
                        switch (t[0]) {
                            case "palette" -> cy.palette.addAll(Arrays.asList(t).subList(1, t.length));
                            case "cell" -> { cy.cells.add(new CourseModel.BlockPos(i(t[1]), i(t[2]), i(t[3]))); cy.codes.add(t[4]); }
                            case "sound" -> { cy.sounds.add(new CourseModel.BlockPos(i(t[1]), i(t[2]), i(t[3]))); cy.sound = t[4]; }
                            case "end" -> { addCycle(m, cy, problems); cy = null; }
                            default -> problems.add("line " + ln + ": '" + t[0] + "' inside a cycle");
                        }
                        continue;
                    }
                    switch (t[0]) {
                        case "format" -> { }
                        case "map" -> m.mapId = t[1].toLowerCase(Locale.ROOT);
                        case "title" -> title = rest(t, 1);
                        case "credit" -> m.credit = rest(t, 1);
                        case "blocks" -> blocksFile = t[1];
                        case "start" -> m.spawns.add(pos(t, 1));
                        case "zone" -> zones.put(i(t[1]), rest(t, 2));
                        case "hub" -> hubs.put(i(t[1]), new Pos[]{pos(t, 2), pos(t, at(t, "bonus") + 1)});
                        case "fork" -> m.fork = pos(t, 1);
                        case "finish" -> m.finishes.put(Difficulty.valueOf(t[1].toUpperCase(Locale.ROOT)), box(t, 2));
                        case "ob" -> obstacle(m, t, problems);
                        case "overview" -> {
                            int n = t.length;
                            m.overviews.add(new CourseModel.Overview(String.join(" ", Arrays.copyOfRange(t, 1, n - 4)),
                                    new Pos(d(t[n - 4]), d(t[n - 3]), d(t[n - 2]), 0f), (float) d(t[n - 1])));
                        }
                        case "sign" -> {
                            String text = l.replaceFirst("^sign\\s+\\S+\\s+\\S+\\s+\\S+\\s?", "");
                            String[] lines = text.split("\\|", -1);
                            List<String> ls = new ArrayList<>();
                            for (int k = 0; k < 4; k++) ls.add(k < lines.length ? lines[k] : "");
                            m.signs.add(new CourseModel.SignText(i(t[1]), i(t[2]), i(t[3]), ls));
                        }
                        case "label" -> m.labels.add(new CourseModel.Label(new Pos(d(t[1]), d(t[2]), d(t[3]), 0f), rest(t, 4)));
                        case "cycle" -> {
                            cy = new Cy();
                            cy.ob = t[1];
                            cy.tag = t[2];
                            cy.step = i(t[at(t, "step") + 1]);
                            cy.phase = i(t[at(t, "phase") + 1]);
                            cy.destroy = Boolean.parseBoolean(t[at(t, "destroy") + 1]);
                        }
                        default -> problems.add("line " + ln + ": unknown command '" + t[0] + "'");
                    }
                } catch (RuntimeException e) {
                    problems.add("line " + ln + ": " + e);
                }
            }
        } catch (IOException e) {
            problems.add("could not read course.txt: " + e);
        }
        if (cy != null) problems.add("cycle " + cy.tag + " has no 'end'");
        for (Map.Entry<Integer, Pos[]> h : hubs.entrySet())
            m.hubs.add(new CourseModel.Hub(h.getKey(), h.getValue()[0], h.getValue()[1], zones.getOrDefault(h.getKey(), "Stage " + h.getKey())));
        if (blocksFile == null || m.spawns.isEmpty() || m.obstacles.isEmpty()) {
            problems.add("course.txt is incomplete (blocks/start/ob)");
            m.obstacles.clear();      // -> CourseWorld falls back to the stub course
            m.notes.put("import problems", String.join("; ", problems));
            return m;
        }
        try {
            Object[] pc = ImportedCourse.readMcmi(new File(dir, blocksFile));
            String[] pal = (String[]) pc[0];
            short[] xyz = (short[]) pc[1];
            int[] pi = (int[]) pc[2];
            for (int k = 0; k < pi.length; k++) {
                String s = pal[pi[k]];
                if (s != null) m.blocks.set(xyz[3 * k], xyz[3 * k + 1], xyz[3 * k + 2], s);
            }
        } catch (IOException | RuntimeException e) {
            problems.add("blocks: " + e);
            m.obstacles.clear();
            m.notes.put("import problems", String.join("; ", problems));
            return m;
        }
        // animated cells are placed by the runtime: keep them out of the static store
        for (CourseModel.Cycle c : m.cycles) for (CourseModel.BlockPos p : c.cells()) m.blocks.set(p.x(), p.y(), p.z(), null);
        if (m.overviews.isEmpty()) m.overviews.add(new CourseModel.Overview("Overview", new Pos(0.5, 150, 150, 0f), 90f));
        m.recomputeBounds();
        m.notes.put("format", "hub (1:1 import, the source's datapack logic replaced by plugin code)");
        m.notes.put("title", title == null ? m.mapId : title);
        m.notes.put("imported", m.obstacles.size() + " challenges, " + m.cycles.size() + " animations");
        if (!problems.isEmpty()) m.notes.put("import problems", String.join("; ", problems));
        return m;
    }

    private static void obstacle(CourseModel m, String[] t, List<String> problems) {
        String id = t[1].toUpperCase(Locale.ROOT);
        Pos entry = pos(t, at(t, "entry") + 1);
        Box pad = box(t, at(t, "pad") + 1);
        int killY = i(t[at(t, "kill") + 1]);
        int a = at(t, "area") + 1;
        Box area = new Box(i(t[a]), -64, i(t[a + 1]), i(t[a + 2]), 320, i(t[a + 3]));
        String name = rest(t, at(t, "name") + 1);
        Pos label = new Pos(entry.x(), entry.y() + 2.3, entry.z(), entry.yaw());
        Matcher mm = MAIN.matcher(id), me = END.matcher(id);
        if (mm.matches()) {
            Kind k = mm.group(1).equals("M") ? Kind.MAIN : Kind.BONUS;
            m.obstacles.add(new CourseModel.Obstacle(id, name, k, i(mm.group(2)), i(mm.group(3)), null, entry, pad, killY, label, area));
        } else if (me.matches()) {
            m.obstacles.add(new CourseModel.Obstacle(id, name, Kind.ENDING, 0, i(me.group(2)), Difficulty.valueOf(me.group(1)), entry, pad, killY, label, area));
        } else {
            problems.add("unknown obstacle id " + id);
        }
    }

    private static void addCycle(CourseModel m, Cy cy, List<String> problems) {
        int n = cy.codes.isEmpty() ? 0 : cy.codes.get(0).length();
        if (n == 0 || cy.palette.isEmpty()) { problems.add("cycle " + cy.tag + " is empty"); return; }
        int[][] frames = new int[n][cy.cells.size()];
        for (int k = 0; k < cy.cells.size(); k++) {
            String c = cy.codes.get(k);
            if (c.length() != n) { problems.add("cycle " + cy.tag + ": cell " + k + " has " + c.length() + " frames, not " + n); return; }
            for (int f = 0; f < n; f++) {
                int v = Character.digit(c.charAt(f), 36);
                if (v < 0 || v >= cy.palette.size()) { problems.add("cycle " + cy.tag + ": bad palette index"); return; }
                frames[f][k] = v;
            }
        }
        Set<CourseModel.BlockPos> seen = new HashSet<>();
        for (CourseModel.Cycle c : m.cycles) seen.addAll(c.cells());
        for (CourseModel.BlockPos p : cy.cells) if (seen.contains(p)) problems.add("cycle " + cy.tag + ": cell " + p + " is in two cycles");
        List<String> pal = new ArrayList<>();
        for (String s : cy.palette) pal.add(s.indexOf(':') < 0 ? "minecraft:" + s : s);
        m.cycles.add(new CourseModel.Cycle(cy.ob, cy.tag, cy.cells, pal, frames, cy.step, cy.phase, cy.destroy, cy.sounds, cy.sound));
    }
}
