package com.mcm.games.sandsoftime;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Chest;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * The hub's MCC props on a run copy, all display + interaction entities (no template edits):
 * the Sphinx bank (sot-2 04/05, sot-1 sot_hub_sphinx_timer_1966: dark stone head and body, white eyes, sandstone
 * headdress with dark stripes, blue cushions at its sides, green "Bank Coins" over red "20% Fee"), the tomb niches
 * below it (sot-2 10: an orange glyph panel the entombed player peeks over), the two sand-sacrifice chests beside it
 * (sot-2 09, mcc_audit 000036: chest, green down arrow, floating sand block with "2"), the EXIT label over the portal
 * and the click boxes for the hourglass.
 */
final class HubProps {
    private HubProps() {}

    /** Spawns everything for one instance. Points are block coordinates (same in every copy). */
    static void spawn(PyramidInstance inst, NamespacedKey tag, double[] hourglass, double[] sphinx, List<double[]> tombs,
                      List<double[]> altars, double[] exitLabel, double fee, int sacrificeCost) {
        World w = inst.world;
        // ---- hourglass click box: the pedestal from the sunken floor (y 47) up to the ceiling over the tubes
        inst.points.add(interaction(w, hourglass[0], hourglass[1] - 2.5, hourglass[2], 5.0f, 10.0f, tag, "hourglass"));
        // ---- Sphinx (faces south, +z). Scaled to fit the north platform between the pillar at x 2170 and the doorway.
        sphinx(inst, w, sphinx[0], sphinx[1], sphinx[2]);
        inst.decor.add(text(w, sphinx[0], sphinx[1] + 4.3, sphinx[2] + 0.6,
                "§a§lBank Coins\n§c" + Math.round(fee * 100) + "% Fee", 1.0f, Display.Billboard.CENTER));
        inst.points.add(interaction(w, sphinx[0], sphinx[1], sphinx[2] + 0.3, 2.6f, 3.6f, tag, "sphinx"));
        // ---- tombs
        for (int i = 0; i < tombs.size(); i++) {
            double[] t = tombs.get(i);
            tomb(inst, w, t[0], t[1], t[2]);
            TextDisplay label = text(w, t[0], t[1] + 2.55, t[2], "§7Tomb", 0.7f, Display.Billboard.CENTER);
            inst.decor.add(label);
            inst.tombLabels.add(label);
            inst.points.add(interaction(w, t[0], t[1], t[2], 1.0f, 2.0f, tag, "tomb:" + i));
        }
        // ---- sand sacrifice altars
        for (int i = 0; i < altars.size(); i++) {
            double[] a = altars.get(i);
            Chest cd = (Chest) Material.CHEST.createBlockData();
            cd.setFacing(BlockFace.SOUTH);
            inst.decor.add(w.spawn(new Location(w, a[0], a[1], a[2]), BlockDisplay.class, d -> {
                d.setBlock(cd);
                d.setTransformation(new Transformation(new Vector3f(-0.45f, 0f, -0.45f), new AxisAngle4f(),
                        new Vector3f(0.9f, 0.9f, 0.9f), new AxisAngle4f()));
                d.setPersistent(false);
            }));
            inst.decor.add(text(w, a[0], a[1] + 1.0, a[2], "§a§l⬇", 1.4f, Display.Billboard.CENTER));
            ItemDisplay sand = w.spawn(new Location(w, a[0], a[1] + 1.75, a[2]), ItemDisplay.class, d -> {
                d.setItemStack(new ItemStack(Material.SAND));
                d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.45f, 0.45f, 0.45f), new AxisAngle4f()));
                d.setBillboard(Display.Billboard.FIXED);
                d.setPersistent(false);
            });
            inst.decor.add(sand);
            inst.altarSand.add(sand);
            inst.decor.add(text(w, a[0], a[1] + 1.62, a[2] + 0.24, "§6§l" + sacrificeCost, 1.0f, Display.Billboard.CENTER));
            inst.points.add(interaction(w, a[0], a[1], a[2], 1.0f, 2.1f, tag, "sacrifice:" + i));
        }
        // ---- EXIT over the portal (sot-1 sot_hub_timer_exit_1920: big white EXIT)
        inst.decor.add(text(w, exitLabel[0], exitLabel[1], exitLabel[2], "§f§lEXIT", 3.0f, Display.Billboard.VERTICAL));
        // ---- hub label (party map, mcc_audit 000000): over the start, since the ceiling is right above the gauge
        inst.decor.add(text(w, 2160.0, 55.2, 76.5, "§6⌛ §fSands of Time §6⌛", 1.6f, Display.Billboard.VERTICAL));
    }

    private static void sphinx(PyramidInstance inst, World w, double x, double y, double z) {
        Material dark = Material.POLISHED_BLACKSTONE, sand = Material.CUT_SANDSTONE, stripe = Material.MUD_BRICKS;
        // plinth
        part(inst, w, x, y, z, -1.3f, 0f, -1.7f, 2.6f, 0.4f, 3.4f, sand);
        // blue cushions at both sides of the plinth (the blue blocks beside the Sphinx in sot-2 05)
        part(inst, w, x, y, z, -1.3f, 0.4f, 0.4f, 0.4f, 0.55f, 0.7f, Material.BLUE_CONCRETE);
        part(inst, w, x, y, z, 0.9f, 0.4f, 0.4f, 0.4f, 0.55f, 0.7f, Material.BLUE_CONCRETE);
        // lying body and haunches
        part(inst, w, x, y, z, -0.85f, 0.4f, -1.6f, 1.7f, 1.1f, 2.0f, dark);
        // front paws (sandstone, as in the picture)
        part(inst, w, x, y, z, -0.8f, 0.4f, 0.4f, 0.5f, 0.35f, 1.2f, Material.CHISELED_SANDSTONE);
        part(inst, w, x, y, z, 0.3f, 0.4f, 0.4f, 0.5f, 0.35f, 1.2f, Material.CHISELED_SANDSTONE);
        // chest / neck
        part(inst, w, x, y, z, -0.65f, 1.5f, -0.3f, 1.3f, 1.0f, 0.9f, dark);
        // headdress (nemes): sandstone with dark stripes, lappets down both sides of the face
        part(inst, w, x, y, z, -0.85f, 2.0f, -0.45f, 0.25f, 1.6f, 1.0f, sand);
        part(inst, w, x, y, z, 0.6f, 2.0f, -0.45f, 0.25f, 1.6f, 1.0f, sand);
        for (int s = 0; s < 3; s++) {
            float sy = 2.2f + s * 0.5f;
            part(inst, w, x, y, z, -0.87f, sy, -0.47f, 0.29f, 0.12f, 1.04f, stripe);
            part(inst, w, x, y, z, 0.58f, sy, -0.47f, 0.29f, 0.12f, 1.04f, stripe);
        }
        part(inst, w, x, y, z, -0.85f, 3.55f, -0.45f, 1.7f, 0.3f, 1.0f, sand);
        part(inst, w, x, y, z, -0.85f, 3.62f, -0.47f, 1.7f, 0.1f, 1.04f, stripe);
        // head (dark face)
        part(inst, w, x, y, z, -0.6f, 2.5f, -0.35f, 1.2f, 1.1f, 0.9f, dark);
        // nose / mouth ridge
        part(inst, w, x, y, z, -0.1f, 2.75f, 0.55f, 0.2f, 0.35f, 0.08f, dark);
        // eyes: white with a light-blue pupil
        part(inst, w, x, y, z, -0.42f, 3.15f, 0.55f, 0.3f, 0.13f, 0.03f, Material.WHITE_CONCRETE);
        part(inst, w, x, y, z, 0.12f, 3.15f, 0.55f, 0.3f, 0.13f, 0.03f, Material.WHITE_CONCRETE);
        part(inst, w, x, y, z, -0.32f, 3.16f, 0.57f, 0.1f, 0.11f, 0.02f, Material.LIGHT_BLUE_CONCRETE);
        part(inst, w, x, y, z, 0.22f, 3.16f, 0.57f, 0.1f, 0.11f, 0.02f, Material.LIGHT_BLUE_CONCRETE);
        // offering slot at the base (the ender chest under the Sphinx, sot-2 STATUS #10)
        part(inst, w, x, y, z, -0.3f, 0.4f, 1.0f, 0.6f, 0.6f, 0.6f, Material.ENDER_CHEST);
    }

    private static void tomb(PyramidInstance inst, World w, double x, double y, double z) {
        // orange glyph panel in front (south) the entombed player peeks over; sandstone posts and lintel
        part(inst, w, x, y, z, -0.5f, 0f, 0.42f, 1.0f, 1.3f, 0.16f, Material.ORANGE_GLAZED_TERRACOTTA);
        part(inst, w, x, y, z, -0.6f, 0f, 0.38f, 0.12f, 2.3f, 0.24f, Material.CUT_SANDSTONE);
        part(inst, w, x, y, z, 0.48f, 0f, 0.38f, 0.12f, 2.3f, 0.24f, Material.CUT_SANDSTONE);
        part(inst, w, x, y, z, -0.6f, 2.05f, -0.5f, 1.2f, 0.25f, 1.12f, Material.CHISELED_SANDSTONE);
    }

    private static void part(PyramidInstance inst, World w, double x, double y, double z,
                             float ox, float oy, float oz, float sx, float sy, float sz, Material m) {
        inst.decor.add(w.spawn(new Location(w, x, y, z), BlockDisplay.class, d -> {
            d.setBlock(m.createBlockData());
            d.setTransformation(new Transformation(new Vector3f(ox, oy, oz), new AxisAngle4f(), new Vector3f(sx, sy, sz), new AxisAngle4f()));
            d.setPersistent(false);
        }));
    }

    static TextDisplay text(World w, double x, double y, double z, String s, float scale, Display.Billboard bb) {
        return w.spawn(new Location(w, x, y, z), TextDisplay.class, d -> {
            d.text(Items.legacy(s));
            d.setBillboard(bb);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(scale, scale, scale), new AxisAngle4f()));
            d.setPersistent(false);
        });
    }

    private static Interaction interaction(World w, double x, double y, double z, float width, float height, NamespacedKey tag, String id) {
        return w.spawn(new Location(w, x, y, z), Interaction.class, i -> {
            i.setInteractionWidth(width);
            i.setInteractionHeight(height);
            i.setResponsive(true);
            i.setPersistent(false);
            i.getPersistentDataContainer().set(tag, PersistentDataType.STRING, id);
        });
    }
}
