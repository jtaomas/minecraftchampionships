import com.mcm.games.skybattle.SkyModel;
import com.mcm.games.skybattle.map.BlizzardMap;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPOutputStream;

/**
 * Offline dump of the Blizzard map (MCC Sky Battle map by Noxcrew / Minecraft Championship, recreated with
 * permission, see BLIZZARD_BUILD.md) for tools/render_preview.py and tools/render_persp.py.
 * Team pads are painted in the 10 MCC team colours (the runtime recolours them per game).
 * Usage: java BlizzardPreview outFile.mcmdump.gz [teams]
 * Header line 2 ("# origin x y z") gives the local coordinate of dump cell (0,0,0).
 */
public final class BlizzardPreview {
    static final String[] COLS = {"red", "orange", "yellow", "lime", "green", "cyan", "light_blue", "blue", "purple", "pink"};

    public static void main(String[] args) throws Exception {
        File out = new File(args.length > 0 ? args[0] : "blizzard.mcmdump.gz");
        int teams = args.length > 1 ? Integer.parseInt(args[1]) : 10;
        SkyModel m = BlizzardMap.generate(teams, 1);
        for (SkyModel.TeamMarker t : m.teamMarkers) m.blocks.set(t.x(), t.y(), t.z(), "minecraft:" + COLS[t.team() % COLS.length] + t.suffix());
        List<int[]> pos = new ArrayList<>();
        List<String> st = new ArrayList<>();
        m.blocks.forEach((x, y, z, s) -> { pos.add(new int[]{x, y, z}); st.add(s); });
        int[] mn = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, mx = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (int[] p : pos) for (int i = 0; i < 3; i++) { mn[i] = Math.min(mn[i], p[i]); mx[i] = Math.max(mx[i], p[i]); }
        try (BufferedWriter w = new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(new FileOutputStream(out)), StandardCharsets.UTF_8))) {
            w.write("MCMDUMP 1 " + (mx[0] - mn[0] + 1) + " " + (mx[1] - mn[1] + 1) + " " + (mx[2] - mn[2] + 1) + "\n");
            for (int i = 0; i < pos.size(); i++) {
                int[] p = pos.get(i);
                w.write((p[0] - mn[0]) + " " + (p[1] - mn[1]) + " " + (p[2] - mn[2]) + " " + st.get(i) + "\n");
            }
        }
        System.out.println("blocks " + m.blocks.size() + " origin " + mn[0] + " " + mn[1] + " " + mn[2]
                + " spawns " + m.spawns.size() + " chests " + m.chests.size() + " markers " + m.teamMarkers.size()
                + " y " + m.minY + ".." + m.maxY + " radius " + m.mapRadius + " notes " + m.notes);
        for (SkyModel.Chest c : m.chests) System.out.println("chest " + c);
        for (SkyModel.Spawn s : m.spawns) if (s.team() < 3) System.out.println("spawn " + s);
    }
}
