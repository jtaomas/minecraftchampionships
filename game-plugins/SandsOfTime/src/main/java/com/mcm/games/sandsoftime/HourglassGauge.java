package com.mcm.games.sandsoftime;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * The map's own hourglass, rebuilt from display entities on the hub pedestal (it was a Bedrock entity model,
 * {@code sand_timer}, lost in the conversion; frame mcc_audit/frames/000610_party_hourglass_gauge_two_tubes.jpg):
 * two glass tubes side by side (east-west) with a cream core column between them, each tube banded from the bottom red
 * (0-30 s), orange (30-60), yellow (60-90), green (90-120) with white numerals 30/60/90/120 and white 10 s tick marks,
 * teal trim plates at the base and the top, and the green down arrow deposit marker. The sand level inside the bands
 * is the team's time (MCC: the only way to read the timer). No blocks are changed.
 *
 * Height: the pedestal ring tops out at y 49.5 and the hub ceiling above it is a slab at y 57.5 (read from the
 * template), so the four bands are 1.8 blocks each instead of 2.0 to fit between them.
 */
final class HourglassGauge {
    static final float BAND = 1.8f, PLATE = 0.3f;
    private static final Material[] SAND = {Material.RED_CONCRETE_POWDER, Material.ORANGE_CONCRETE_POWDER,
            Material.YELLOW_CONCRETE_POWDER, Material.LIME_CONCRETE_POWDER};
    private static final float TUBE_W = 1.6f, SAND_W = 1.4f, TUBE_DX = 1.6f;

    final List<Entity> entities = new ArrayList<>();
    private final BlockDisplay[] shells = new BlockDisplay[2];
    private final BlockDisplay[][] bands = new BlockDisplay[2][4];
    private final Location base;
    private int shown = -1;
    private boolean lockedShown;

    /** {@code base}: centre of the pedestal top (block coordinates, e.g. 2160.0 49.5 64.0). */
    HourglassGauge(World w, Location base) {
        this.base = base.clone();
        this.base.setWorld(w);
        double x = base.getX(), y = base.getY(), z = base.getZ();
        float tubeH = 4 * BAND;
        // trim plates (teal) at the base and the top
        box(w, x, y, z, 5.0f, PLATE, 2.4f, Material.CYAN_TERRACOTTA);
        box(w, x, y + PLATE + tubeH, z, 5.0f, PLATE, 2.4f, Material.CYAN_TERRACOTTA);
        // cream core column between the tubes
        box(w, x, y + PLATE, z, 1.2f, tubeH, 1.2f, Material.SMOOTH_SANDSTONE);
        for (int t = 0; t < 2; t++) {
            double tx = x + (t == 0 ? -TUBE_DX : TUBE_DX);
            for (int k = 0; k < 4; k++) {
                bands[t][k] = box(w, tx, y + PLATE + k * BAND, z, SAND_W, 0.001f, SAND_W, SAND[k]);
            }
            shells[t] = box(w, tx, y + PLATE, z, TUBE_W, tubeH, TUBE_W, Material.GLASS);
            // numerals and 10 s ticks on the south and north faces
            for (int face = 0; face < 2; face++) {
                double fz = z + (face == 0 ? 0.85 : -0.85);
                float yaw = face == 0 ? 0f : 180f;
                for (int k = 0; k < 4; k++) {
                    double top = y + PLATE + (k + 1) * BAND;
                    text(w, tx, top - 0.45, fz, "§f§l" + (30 * (k + 1)), 1.3f, yaw);
                    for (int s = 1; s <= 2; s++) text(w, tx + (t == 0 ? -0.45 : 0.45), y + PLATE + k * BAND + s * BAND / 3.0 - 0.15, fz, "§f—", 0.8f, yaw);
                }
            }
        }
        // deposit marker (green down arrow), readable from both platforms
        for (int face = 0; face < 2; face++) {
            double fz = z + (face == 0 ? 1.45 : -1.45);
            TextDisplay d = w.spawn(new Location(w, x, y + 1.1, fz), TextDisplay.class, td -> {
                td.text(Items.legacy("§a§l⬇ §fDeposit Sand"));
                td.setBillboard(Display.Billboard.CENTER);
                td.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(1.2f, 1.2f, 1.2f), new AxisAngle4f()));
                td.setBrightness(new Display.Brightness(15, 15));
                td.setPersistent(false);
            });
            entities.add(d);
        }
    }

    private BlockDisplay box(World w, double cx, double y, double cz, float sx, float sy, float sz, Material m) {
        BlockDisplay d = w.spawn(new Location(w, cx, y, cz), BlockDisplay.class, bd -> {
            bd.setBlock(m.createBlockData());
            bd.setTransformation(new Transformation(new Vector3f(-sx / 2f, 0f, -sz / 2f), new AxisAngle4f(),
                    new Vector3f(sx, sy, sz), new AxisAngle4f()));
            bd.setBrightness(new Display.Brightness(15, 15));
            bd.setPersistent(false);
        });
        entities.add(d);
        return d;
    }

    private void text(World w, double x, double y, double z, String s, float scale, float yaw) {
        TextDisplay d = w.spawn(new Location(w, x, y, z, yaw, 0f), TextDisplay.class, td -> {
            td.text(Items.legacy(s));
            td.setBillboard(Display.Billboard.FIXED);
            td.setBackgroundColor(org.bukkit.Color.fromARGB(0, 0, 0, 0));
            td.setShadowed(true);
            td.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(scale, scale, scale), new AxisAngle4f()));
            td.setBrightness(new Display.Brightness(15, 15));
            td.setPersistent(false);
        });
        entities.add(d);
    }

    /** Shows {@code seconds} of sand (0..120); locked = empty with red-tinted glass. Sends updates only on change. */
    void update(int seconds, boolean locked) {
        int s = locked ? 0 : Math.max(0, Math.min(120, seconds));
        if (s == shown && locked == lockedShown) return;
        if (locked != lockedShown) {
            for (BlockDisplay sh : shells) if (sh != null && sh.isValid())
                sh.setBlock((locked ? Material.RED_STAINED_GLASS : Material.GLASS).createBlockData());
        }
        shown = s;
        lockedShown = locked;
        for (int t = 0; t < 2; t++) {
            for (int k = 0; k < 4; k++) {
                BlockDisplay b = bands[t][k];
                if (b == null || !b.isValid()) continue;
                float h = (float) Math.max(0, Math.min(1, (s - 30.0 * k) / 30.0)) * BAND;
                if (h <= 0) h = 0.001f;
                b.setInterpolationDelay(0);
                b.setInterpolationDuration(20);
                b.setTransformation(new Transformation(new Vector3f(-SAND_W / 2f, 0f, -SAND_W / 2f), new AxisAngle4f(),
                        new Vector3f(SAND_W, h, SAND_W), new AxisAngle4f()));
            }
        }
    }

    Location base() { return base.clone(); }

    void remove() {
        for (Entity e : entities) if (e.isValid()) e.remove();
        entities.clear();
    }
}
