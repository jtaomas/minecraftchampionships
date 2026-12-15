package com.mcm.games.meltdown.mcc15;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * owner 2026-12-15: pack models shown through item displays (resourcepack/src/meltdown_hud.py writes the models; the
 * numbers are custom_model_data on the base item). A player without the pack sees the plain base item, which is chosen to
 * look right on its own: the crate is a raw gold block, the frozen-player block is ice, the siren a red glass cube.
 */
final class Md15Displays {
    /** Coin crate over the raw gold block (image meltdown_refs/coin_crate_1.png, coin_crate_2.png). */
    static final int CRATE = 15601;
    /** Door siren: grey wall bracket, red lamp off / lit (image meltdown_refs/minimap_melting_door_siren.webp). */
    static final int SIREN_BRACKET = 15610, SIREN_OFF = 15611, SIREN_ON = 15612;
    /** Player-sized ice block of a frozen player (image meltdown_refs/frozen_player_ice_block.png). */
    static final int FROZEN_ICE = 15620;

    static final String TAG = Md15Combat.FX_TAG;

    private Md15Displays() {}

    static ItemStack item(Material base, int cmd) {
        ItemStack it = new ItemStack(base);
        ItemMeta m = it.getItemMeta();
        m.setCustomModelData(cmd);
        it.setItemMeta(m);
        return it;
    }

    static ItemDisplay spawn(World w, Location at, ItemStack item, Transformation t, Display.Brightness light) {
        Location l = at.clone();
        l.setYaw(0f);
        l.setPitch(0f);
        return w.spawn(l, ItemDisplay.class, d -> {
            d.setItemStack(item);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setTransformation(t);
            if (light != null) d.setBrightness(light);
            d.setPersistent(false);
            d.addScoreboardTag(TAG);
        });
    }

    static Transformation tf(float tx, float ty, float tz, Quaternionf rot, float sx, float sy, float sz) {
        return new Transformation(new Vector3f(tx, ty, tz), rot, new Vector3f(sx, sy, sz), new Quaternionf());
    }

    /** Brightest light next to a block (a display inside a solid block would otherwise render black). */
    static Display.Brightness lightAround(World w, int x, int y, int z) {
        int bl = 0, sk = 0;
        for (int[] d : new int[][]{{0, 1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, -1, 0}}) {
            org.bukkit.block.Block b = w.getBlockAt(x + d[0], y + d[1], z + d[2]);
            if (b.getType().isOccluding()) continue;
            bl = Math.max(bl, b.getLightFromBlocks());
            sk = Math.max(sk, b.getLightFromSky());
        }
        return new Display.Brightness(Math.max(bl, 6), sk);
    }
}
