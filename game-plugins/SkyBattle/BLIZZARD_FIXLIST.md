# Blizzard fix list (audit pass 1)

> ## :white_check_mark: PERMISSION - every MCC Sky Battle map by Noxcrew
>
> **Noxcrew (the Minecraft Championship) publicly allows recreations of EVERY Sky Battle map they built.**
> This is not limited to one map: it covers **all** MCC Sky Battle maps Noxcrew designed, including
> **Blizzard, Candy Land, Classic, Coral, Forest Hill, Medieval, Mesa Madness, Mesa-tanic, Mesnow, Metro,
> Sandyland and Supercompressor.**
>
> This project is exactly such an existing recreation, built from the reference material in this research pack and
> shipped as `game-plugins/SkyBattleMcc` (tonight's mccskybattle) and `game-plugins/SkyBattle`.
>
> **What that means for this folder:**
> - These files, images, frames and notes may be used to rebuild any of Noxcrew's MCC Sky Battle maps.
> - Recreating them is permitted; just **credit Noxcrew / Minecraft Championship** wherever the map is shown,
>   named or shipped, and keep this permission notice with the files.
> - The reference images and frames themselves stay third-party MCC material (broadcasts and the MCC wiki).
>
> *Permission note for the Block Showdown project, by the owner of this repository.*

File to edit: `game-plugins/SkyBattle/src/main/java/com/mcm/games/skybattle/map/BlizzardMap.java` (570 lines at audit time; line numbers are approximate — find the code by method name).
Re-render: `cd game-plugins/SkyBattle && python tools/blizzard_previews.py` → rewrites `previews/blizzard_*.png` and `previews/blizzard_cmp_*.jpg` (reference left, ours right).

## 1. Cables: straight and taut, one block thick (MOST VISIBLE)
Reference: `wiki_SB-Blizzard_render.png`, `001250_blizzard_mid_overview.jpg` — thin straight black lines mast-top to mast-top.
Replace the whole `cable(...)` method with:
```java
/** Straight taut cable: one block per step along the dominant axis (render: thin stepped black lines). */
private void cable(int x0, int y0, int z0, int x1, int y1, int z1) {
    int dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
    int n = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
    for (int i = 0; i <= n; i++) {
        double t = n == 0 ? 0 : i / (double) n;
        setIfAir((int) Math.round(x0 + dx * t), (int) Math.round(y0 + dy * t), (int) Math.round(z0 + dz * t), CABLE);
    }
}
```
Callers (remove the sag argument):
- in `cablesAlongCrest()`: `cable(px(a0, MAST_R), t + 1, pz(a0, MAST_R), px(a1, MAST_R), t + 1, pz(a1, MAST_R));`
- in `gondola()`: `cable(px(a, MAST_R), t + 1, pz(a, MAST_R), cx, top + 7, cz);`
Keep 10 mast-to-mast chords + 10 radial gondola cables.
Check: `blizzard_cmp_aerial.jpg` shows a clean decagon of straight lines; `blizzard_cmp_castle_out.jpg` has no black U-shapes.

## 2. Masts: 2x2, taller
- `mastTop(double a)` → `return Y_PARAPET + 16;`
- mast loops → `for (int x = x0; x <= x0 + 1; x++) for (int z = z0; z <= z0 + 1; z++)`
- `MAST = "black_concrete"` (CABLE may also be black_concrete).
Check: aerial — distinct black posts ~6 blocks above the ice peaks.

## 3. Bright orange pods / pads, yellow gondola cabin
Reference: `purpled_VS5q4L_t0047s.jpg`, `t0057s`, `t0076s`, `t0090s`.
- `ORANGE = "orange_concrete"`. Delete `ORANGE_ST` and `ORANGE_SL` and every use of them.
- `pod()`: delete the stair branch; every basket cell is `set(x, y, z, ORANGE)` (the `half[]` taper still makes the cone). The tip `set(cx, -7, cz, ORANGE)`.
- `gondola()`: `set(cx, top - 5, cz, ORANGE)`.
- `orangePad()`: interior cells ORANGE at `y` with GREY at `y - 1`; edge cells ORANGE at `y - 1` (no stairs, nothing at `y`) with GREY at `y - 2`.
- `BAMBOO = "yellow_concrete"` (keep MOSAIC for the slot).
- `gondola()` widen: grey/orange basket rows `-3..3`, the next row `-2..2`; hanger `u, v in -2..2` with MOSAIC at face centres; slot at `cx ± 2*sx`, `cz ± 2*sz`; barrel at `cx + (sx == 1 ? 0 : 3), cz + (sx == 1 ? 3 : 0)`.
- `clearForFloe`: gondola clearance radius 6.
Check: `blizzard_cmp_pod_above.jpg` bright orange rim; `pod_under` grey band over orange stepped cone; `pod_eye` bright yellow cabin over orange basket.

## 4. Crest: clean terraces at masts, flat walkable saddles between
Replace the body of `crestTop(...)` with:
```java
double cxx = Math.floorDiv(x, 3) * 3 + 1.0, czz = Math.floorDiv(z, 3) * 3 + 1.0;   // 3x3 cells
double a = angleOf(cxx, czz), r = Math.sqrt(cxx * cxx + czz * czz);
double d = Math.abs(((a % 36) + 36) % 36); d = Math.min(d, 36 - d);
double t = Math.abs(r - R_CREST) / 4.6;
if (t >= 1) return Integer.MIN_VALUE;
if (d >= 11) return Y_PARAPET;                                   // flat walkable saddle
int level = (int) Math.round((1 - d / 11.0) * 5 * (1 - t * t));  // 0..5 terraces
return Y_PARAPET + 2 * level;                                    // 2-block risers, peak Y_PARAPET+10
```
(No Noise call any more.) If masts are not at angle multiples of 36°, adjust the `a % 36` phase so peaks sit on the masts.
Check: aerial — peaks only at the 10 masts, flat ice between, no speckle.

## 5. Outer wall: crisp brick band, white to the bottom
Reference: `wiki_SB-Blizzard_render.png`, `001010_blizzard_starting_in.jpg`.
- Ledge: `double edge = R_EDGE + (y == Y_WALK - 1 ? 1.0 : 0);` (no noise).
- Brick band 4 courses: `bottom = Y_WALK - 3`, and the band test `y >= Y_WALK - 3`.
- Remove the solid blue band at the bottom: white goes down to the skirt bottom; only the very lowest course (`y == bottom`) stays ICE.
- Drips short: `int drip = (int) (hd * 3);`
- `WHITE = "white_concrete"`, alternate with `"snow_block"` (not quartz) — also on the inner band.
Check: `blizzard_cmp_castle_out.jpg`, `pod_eye`, `courtyard` — white (not beige) wall under a crisp blue band.

## 6. Courtyard decks: thin, flat, big, close to the wall
Reference: `wiki_SB-Blizzard_render.png`, `purpled_VS5q4L_t0210s.jpg`.
- `deck()`: 2x2 cells — `double qx = Math.floorDiv(x - cx, 2) * 2 + 1, qz = Math.floorDiv(z - cz, 2) * 2 + 1; dx = qx / rx; dz = qz / rz;`; edge noise stays 0.2; `depth = thick + (d < 0.5 * edge ? 1 : 0)` (no noise); icicles only when `d > 0.7 * edge && h(x, 3, z, 47) < 0.5`, length `1 + (int)(h(x, 4, z, 47) * 3)`.
- Central decks: `deck(-9, 3, 9.0, 7.5, Y_PARAPET - 5, 2, true);` and `deck(9, -2, 9.5, 8.0, Y_PARAPET - 4, 2, true);`. Gold/barrel chunk at `gy = Y_PARAPET - 8`.
- Wall decks: centre `px(a, 24.5)` / `pz(a, 24.5)`, `top = Y_PARAPET - 2`, `deck(cx, cz, 6.5, 6.5, top, 2, false)`. Gold at `px(a + 7, 24)`.
- `centre.y` note → `Y_PARAPET - 4`.
Check: `blizzard_cmp_courtyard.jpg` — standing on a broad wall shelf looking down ~2 blocks onto two large flat slabs.

## 7. Ice floes: chunky clumps, fewer
Reference: `purpled_VS5q4L_t0047s.jpg`, `allelim_bOJYE8BivUY_t1216s_r3_floes.jpg`.
In `floes()`: `want = 160`; each floe = `w x w` square (`w = 2 + rnd.nextInt(2)`) of ICE at `y` plus a `(w-1) x (w-1)` layer at `y - 1`; top block SNOW with probability 0.3; one icicle under it with probability 0.3; spacing check `< 5`.
Check: `pod_above` floes look like the reference clumps.

## 8. Lighthouse — DO NOT CHANGE (known simplification).

## Leave alone
Pod layout (pad, grey stair lip, rim, corners), inner-face band order, alcoves with barrels, ring layout, station roof/pillars/curtain (only the orange fix applies).
