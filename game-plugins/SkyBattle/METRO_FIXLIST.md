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

# Metro (Revised): fix list (audit 2026-12-01)

This audit compares `MetroMap.java` (532 lines) and the previews in `previews/` with the master render
`research/mcc_archive/sky_battle/sb-2/frames/render_metro_revised_1920x1080.png` (the same image as
`source_hunt/src-4/images/wiki/sky_battle/SBA-Metro-Revised.png`; called **MASTER** below) and the in-game frames in
`map_refs/metro/` and `sb-2/frames/`. Line numbers refer to the current `MetroMap.java`.

## How to work through this list

- Make the fixes in order. After each item, compile, re-render and look at the preview named in the item.
- Edit only `src/main/java/com/mcm/games/skybattle/map/MetroMap.java`. Item 1 also edits `tools/metro_previews.py`.
  At the end, update `METRO_BUILD.md` (the layout table and "Known differences").
- Do **not** wire Metro into `SbMap` / `MapWorld` / `config.yml`, and do not touch any world or server.
- Keep the map deterministic. Use only `h(...)`, `Noise.*` and `SEED`, never `Math.random`.
- Keep the chest counts at `spawn` 10, `outer` 10 and `mid` 7, and keep the four spawn spots per drum.

**Compile** (PowerShell, from `game-plugins/SkyBattle`):
```
$env:JAVA_HOME = 'C:\Users\LeonS\Desktop\java'
& 'C:\Users\LeonS\Desktop\java-tools\maven\bin\mvn.cmd' -o -q package
```
**Re-render** (top of `tools/metro_previews.py`; it needs `javac` on PATH, numpy and Pillow):
```
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
python tools/metro_previews.py              # all views
python tools/metro_previews.py aerial        # one view (names: aerial drum_inside cage_ring white_plat towers_ring skyline)
```
This writes `previews/metro_*.png` and `previews/metro_cmp_*.jpg` (reference on the left, ours on the right).
`metro_top.png` and `metro_iso.png` are the overview renders.

---

## 1. Preview haze makes everything look pale (fix this first, or you will chase the wrong colours)

**Wrong:** `tools/render_persp.py` line 162 blends up to 45 % sky into anything more than 40 blocks away:
`fog = np.clip((tdist - 40) / 260.0, 0, 0.45)`. The aerial camera is about 130 blocks out, so `metro_aerial.png`
gets about 35 % haze, and the dirt shows as pale salmon. `metro_top.png` shows the same dirt as a proper brown.
MASTER has no haze. Part of the "too pale" look is this haze, not the blocks.

**Fix:** in `tools/metro_previews.py`, directly after the existing `_src = _src.replace("sky = np.stack(...` call
(about line 33), add:
```python
_fog_old = "np.clip((tdist - 40) / 260.0, 0, 0.45)"
assert _fog_old in _src, "render_persp fog line changed"
_src = _src.replace(_fog_old, "np.clip((tdist - 40) / 900.0, 0, 0.10)")
```
Do not edit the shared `render_persp.py`.

**Check:** in `metro_cmp_aerial.jpg`, the trough and the drum undersides now read as brown, like the left side.

## 2. The centre is too sparse, too pale and too regular (largest visible difference)

**Wrong (MASTER, centre crop):** the middle is a dense cluster. Towers stand in two loose rings: some hug the
amphitheatre and others stand further out between the balloons. Brown dirt lumps of about 4-7 blocks sit **on top
of the concourse** at the tower feet and hang below it. Small dark-grey blocks are scattered on the concourse.
Ours (`metro_top.png`, `metro_cmp_aerial.jpg`) has 12 identical 7x7 towers on a single circle at r 26, an empty grey
disc between them, and dirt only under the tower bottoms, where it is hidden.

**Fix A: tower layout.** In `tower(int i)` (lines 178-209), replace the first three lines:
```java
double a = 15 + 30.0 * i;
boolean inner = (i % 2 == 0);
int rr = inner ? 21 : 31;                                   // two rings (MASTER: towers hug the bowl + stand further out)
int cx = px(a, rr), cz = pz(a, rr);
int top = (inner ? 31 : 28) + (int) Math.floor(h(i, 1, 0, 11) * 4) * 3;   // 28..40
int bottom = 4 - (int) Math.floor(h(i, 2, 0, 11) * 6);
int hw = (i % 3 == 1) ? 2 : 3;                              // a few 5x5 towers among the 7x7 ones
```
Leave `TOWERS = 12`. The `TOWER_R` constant becomes unused; delete it or leave it with a comment.

**Fix B: planter rim.** MASTER shows a 1-block grey rim standing **above** sunk dirt, with tall grass. The current
code clears the inside for `y >= top - 1` and fills dirt at `top - 1`, which is correct. Change the plant line
(line 199) so the planters are greener: `g < 0.35` gives `short_grass`, `g < 0.55` gives `fern`, and
`g < 0.62` gives `tall_grass[half=lower]` with `tall_grass[half=upper]` one block above.

**Fix C: dirt lumps on and around the concourse.** Add a method and call it in `build()` right after the
`tower(i)` loop (line 104):
```java
/** Brown dirt masses at the tower feet and between towers, poking above the concourse and hanging below it
 *  (MASTER centre crop: brown cubes next to every tower base). */
private void dirtLumps() {
    for (int i = 0; i < 16; i++) {
        double a = 7 + 22.5 * i + h(i, 0, 0, 81) * 8;
        double r = 17 + h(i, 1, 0, 81) * 17;                 // r 17..34
        int cx = px(a, r), cz = pz(a, r);
        int cy = Y_CONC - 1 + (int) Math.round(h(i, 2, 0, 81) * 4);   // centre y 17..21
        double rad = 2.3 + h(i, 3, 0, 81) * 1.7;              // 2.3..4.0
        int R = (int) Math.ceil(rad) + 1;
        for (int u = -R; u <= R; u++) for (int v = -R; v <= R; v++) for (int w = -R - 3; w <= R; w++) {
            // squashed on top, stretched downwards (hanging lump); value noise for a ragged surface
            double dy = w > 0 ? w / 0.8 : w / 1.6;
            double d = Math.sqrt(u * u + v * v + dy * dy) / rad + (Noise.value2((cx + u) * 0.5, (cz + v + w) * 0.5, SEED + 83) - 0.5) * 0.35;
            if (d > 1) continue;
            int x = cx + u, y = cy + w, z = cz + v;
            if (!air(x, y, z) && !m.blocks.get(x, y, z).startsWith("andesite") && !m.blocks.get(x, y, z).equals(PLAZA2)) continue; // never eat towers
            double t = h(x, y, z, 85);
            set(x, y, z, t < 0.55 ? DIRT : t < 0.85 ? DIRT_DARK : "rooted_dirt");
        }
        // grass skin on the top of the lump
        for (int u = -R; u <= R; u++) for (int v = -R; v <= R; v++) {
            int x = cx + u, z = cz + v;
            for (int y = cy + R; y >= cy; y--) {
                String b = m.blocks.get(x, y, z);
                if (b == null) continue;
                if (b.equals(DIRT) || b.equals(DIRT_DARK) || b.equals("rooted_dirt")) {
                    if (h(x, y, z, 87) < 0.45) set(x, y, z, "grass_block");
                    if (h(x, y, z, 89) < 0.30 && air(x, y + 1, z)) set(x, y + 1, z, "short_grass");
                }
                break;
            }
        }
    }
}
```
Lumps must not cut into the amphitheatre bowl (r < 14.5). If one does, raise the minimum `r` to 18.

**Fix D: dark-grey accents on the concourse.** In `plazaSurface` (line 170), replace the last line with:
```java
double q = h(x, top, z, 7);
if (r >= PLAZA_R && Noise.value2(x * 0.25, z * 0.25, SEED + 9) > 0.78) return "polished_deepslate";  // MASTER: dark grey blocks on the deck
return q < 0.35 ? PLAZA2 : q < 0.55 ? WALL : PLAZA;
```
After that, add a few 2x2x2 cubes of `polished_deepslate` / `gray_concrete` sitting on the concourse (5 of them at
angle `40 + 72*j`, r 16.5, y `Y_CONC+1..+2`). MASTER has several of these round the bowl rim.

**Check:** in `metro_cmp_aerial.jpg` the centre is a dense, lumpy cluster with brown between the towers, and
`metro_top.png` shows no empty grey disc between the towers.

## 3. Graffiti is generic colour blocks; the reference shows pictures with heavy black outlines

**Wrong:** `graffiti()` (lines 220-261) paints 2-3 soft colour blobs per face, covering about 30 % of the face. The
references show bold pixel pictures: a green face with big eyes (`map_refs/metro/000042`), a white/blue robot face
(MASTER, upper left), a purple spiral (MASTER, centre left), a green/lime L arrow (MASTER, front), a red/yellow/black
pinwheel and checker (`sb-2/frames/000016_metro_graffiti-towers.jpg`), blue letters (MASTER, back) and an
orange/yellow tiger pattern. Black takes up a large part of each picture. The window slots are **tall** light-blue
slits (1 wide, 3-4 high) in rows (`000016`).

**Fix:** replace the whole body of `graffiti(...)` with a stencil painter. Keep the same signature.
```java
// 7 wide, top row first. '.' = leave the wall. Pictures approximate the reference towers (see METRO_FIXLIST.md item 3).
static final String[][] STENCILS = {
    {"KKKKKKK","KLLLLLK","KWWLWWK","KWKLWKK","KLLLLLK","KLKKKLK","KLLLLLK","KKKKKKK"},          // green face (000042)
    {"KKKKKKK","KWWWWWK","KBKWKBK","KWWWWWK","KKWWWKK","bWKKKWb","bbWWWbb","bbbbbbb"},          // robot face (MASTER)
    {"YYKKRRK","YYYKRRK","KYYKKRR","KKKKKKK","RRKKYYK","KRRKYYY","KKRRKYY","KKKKKKK"},          // pinwheel (000016)
    {"KKKKKKK","KPPPPPK","KPKKKPK","KPKPPPK","KPKPKKK","KPKPPPK","KPKKKPK","KPPPPPK","KKKKKKK"},// purple spiral
    {"KKK....","KLK....","KLK....","KLKKKKK","KLLLLLK","KGGGGLK","KKKKKKK"},                    // L arrow (MASTER front)
    {"KKKKKKK","KBBKBBK","KBKKBKK","KBBKBBK","KBKKBKK","KBKKBBK","KKKKKKK"},                    // blue letters
    {"KOOKOOK","OOYYYOO","OKYKYKO","OYYYYYO","KOYKYOK","KOOOOOK","KKOOOKK"},                    // orange tiger
};
static String stencilBlock(char c) {
    switch (c) {
        case 'K': return "black_concrete";  case 'W': return "white_concrete"; case 'R': return "red_concrete";
        case 'Y': return "yellow_concrete"; case 'O': return "orange_concrete"; case 'L': return "lime_concrete";
        case 'G': return "green_concrete";  case 'B': return "blue_concrete";  case 'b': return "light_blue_concrete";
        case 'P': return "purple_concrete"; case 'M': return "magenta_concrete"; default: return null;
    }
}

private void graffiti(int i, int cx, int cz, int hw, int y0, int y1) {
    for (int f = 0; f < 4; f++) {
        int fx = f == 0 ? 1 : f == 1 ? -1 : 0, fz = f == 2 ? 1 : f == 3 ? -1 : 0;
        String[] up = STENCILS[(i * 3 + f) % STENCILS.length];
        String[] lo = STENCILS[(i * 5 + f + 3) % STENCILS.length];
        int upTop = y1 - 1;                                   // upper picture starts 1 below the brick course
        int loTop = y0 + (y1 - y0) / 2;                       // lower picture at about mid height
        paint(up, upTop, cx, cz, fx, fz, hw);
        if (loTop - lo.length > y0 + 1) paint(lo, loTop, cx, cz, fx, fz, hw);
        // tall light-blue window slits between the pictures (000016): 1 wide x 3 high at u = -2, 0, 2
        int wy = upTop - up.length - 4;
        if (wy - 2 > loTop) for (int u = -2; u <= 2; u += 2) for (int y = wy - 2; y <= wy; y++) {
            if (Math.abs(u) > hw - 1) continue;
            int x = fx != 0 ? cx + fx * hw : cx + u, z = fz != 0 ? cz + fz * hw : cz + u;
            set(x, y, z, "light_blue_stained_glass");
        }
    }
}

private void paint(String[] st, int yTop, int cx, int cz, int fx, int fz, int hw) {
    int w = 2 * hw + 1, off = (7 - w) / 2;                    // 5-wide faces use stencil columns 1..5
    for (int row = 0; row < st.length; row++) for (int col = 0; col < w; col++) {
        String b = stencilBlock(st[row].charAt(col + off));
        if (b == null) continue;
        int u = col - hw;
        int x = fx != 0 ? cx + fx * hw : cx + u, z = fz != 0 ? cz + fz * hw : cz + u;
        set(x, yTop - row, z, b);
    }
}
```
Delete the old `GRAF` array (lines 211-213) once it is unused. A face then shows a picture under the rim, a row of
slits, and a second picture at mid height. The bottom third stays plain smooth stone, as in MASTER.

**Check:** `metro_cmp_towers_ring.jpg` and `metro_cmp_aerial.jpg` show dark, outlined pictures and no pastel
blobs.

## 4. The ring trough reads as grey stone; the reference reads as a brown dirt bowl with green

**Wrong (MASTER front crop, `map_refs/metro/000512`, `000903`):**
- each ring segment **sags** between two white platforms. The floor and both walls step down 1 block at a time
  towards the middle of the segment (about 4 blocks lower there), which gives the staircase wall profile;
- the floor is brown dirt with large lighter (terracotta-like) patches and **green tufts and grass all over**;
- a thick, ragged dirt mass hangs **under** the ring;
- the inner kerb has grass/moss on its top in places.

Ours (`metro_cmp_aerial.jpg`, `metro_cmp_skyline.jpg`) is a flat trough with a 1-2 block grey wall on both sides
and only 2-block-deep dirt under it.

**Fix:** in `ring()` (lines 330-357):
1. At the top of the loop body (after `double a = angleOf(x, z);`) add the sag:
   ```java
   double t = Math.max(0, angDiff(a, Math.round(a / 36.0) * 36.0) * Math.PI / 180 * CAGE_R - 9) / (18 * Math.PI / 180 * CAGE_R - 9);
   int sag = (int) Math.round(4 * Math.sin(Math.min(1, t) * Math.PI / 2));   // 0 at the platforms, 4 mid-segment
   int fl = Y_RING_FLOOR - sag;
   ```
   Then use `fl` in place of `Y_RING_FLOOR` in this method, `fl + 3` in place of `Y_RING_WALL`, and `fl + 1` in
   place of `Y_KERB`.
2. Outer wall: make it exactly 1 thick (`r > RING_OUT - 1.0`). Make it grey only from `fl` to `fl + 3`, and dirt
   below, down to `fl - 6 - rag*4`.
3. Inner kerb: grey (`WALL`) only at the top block. If `h(x, 0, z, 91) < 0.4`, the top block becomes `moss_block`
   (or `grass_block`) and gets `short_grass` above it. Use dirt below the top, down to `fl - 6 - rag*4`.
4. Bed: `bottom = fl - 5 - (int) Math.round(rag * 6)` (thicker, ragged underside). Top layer: keep the
   `DIRT_LIGHT` patches (`p > 0.74`) and `DIRT_DARK` (`p < 0.38`), and add green patches with
   `double g = Noise.value2(x * 0.45, z * 0.45, SEED + 57); if (g > 0.72) b = "grass_block";` and place
   `short_grass` (60 %) or `fern` on top of those cells. MASTER has green on the bed in every segment.
5. Hanging lumps under the ring: for each segment k, add 2 dirt blobs (radius 3-4, using the same blob code as item
   2C) centred at `r = 60`, angle `36k + 12` and `36k + 24`, centre y `fl - 7`.
6. `ringProps()` (lines 360-387): every prop's `y` must sit on the sagged floor. Compute the same `sag` for the
   prop's angle and use `y = Y_RING_FLOOR - sag + 1`. The moss patch sets `Y_RING_FLOOR - sag`. Also change the
   mossy stub: use `mossy_cobblestone` / `mossy_stone_bricks`, give it moss on all its top cells, and add a `fern`
   on top (MASTER shows green-topped stubs).
7. The cage chest at the pillar foot (line 432) is at sag 0, so it does not change. The pillar and ladder start at
   `Y_RING_FLOOR + 1`. That stays correct because the floor at the platforms is not sagged.

**Check:** `metro_cmp_aerial.jpg` (front segments are a brown bowl with stepped grey edges and green flecks) and
`metro_cmp_skyline.jpg`.

## 5. Balloons sit in a perfect ring at one radius, and the "Y" is in the wrong place

**Wrong:** `balloon(int k)` (lines 300-326) places all 10 at r 37, at angles `18 + 36k`, with 4 height steps.
`metro_top.png` shows a perfect decagon. In MASTER they are irregular: some are close in among the towers, some
further out, with mixed heights. The white "Y" in MASTER (zoomed balloons) sits **on one vertical face**: the
junction is a little above and left of the face centre, with one arm going to the upper-left corner, one arm
running right to the edge and one arm running down. It stands 1 block proud of the face. Ours draws an "L" along
the top edges (`metro_cmp_aerial.jpg`, right).

**Fix:** replace the position lines with a fixed table. Angles are at least 10 degrees away from every tower
(towers stand at `15 + 30i`).
```java
// {angle, radius, underside y}: irregular like MASTER
static final int[][] BALLOONS = {
    {0, 36, 33}, {33, 29, 38}, {62, 40, 31}, {92, 33, 36}, {152, 38, 34},
    {178, 30, 39}, {212, 41, 32}, {240, 34, 37}, {270, 39, 30}, {330, 31, 35}};
...
double a = BALLOONS[k][0];
int ax = px(a, BALLOONS[k][1]), az = pz(a, BALLOONS[k][1]);
int bottom = BALLOONS[k][2];
```
Change every `set` of a balloon cube block to `setIfAir`, so a balloon never overwrites a tower. Then check the
overlaps: add a temporary counter and print it (or check `metro_top.png`). If a balloon touches a tower, move its
radius by +-2.

Anchor pad: keep the 3x3 pad, but put a dirt blob of radius 2 under it (MASTER: every pad has a brown lump
beneath).

Highlight: replace lines 317-325 with a "Y" on the face that points towards +Z (the MASTER camera side), 1 block
proud:
```java
int fz = az + s + 1;                       // one block in front of the +Z face
int jx = ax - 1, jy = bottom + s + 1;      // junction: a little left of and above the face centre
set(jx, jy, fz, HIGHLIGHT);
for (int i = 1; i <= 3; i++) {
    set(jx - i, jy + i, fz, HIGHLIGHT);    // arm to the upper-left corner (diagonal staircase)
    set(jx + i, jy, fz, HIGHLIGHT);        // arm to the right
    set(jx + i + 1, jy, fz, HIGHLIGHT);    //   (reaches the edge)
    set(jx, jy - i, fz, HIGHLIGHT);        // arm down
}
```
**Check:** `metro_top.png` (no regular ring), `metro_cmp_aerial.jpg` (balloons mixed in among the towers, clear Y
on the camera-facing face).

## 6. The white platforms are too simple: a grey axis-aligned cross instead of a white octagon along the ring

**Wrong:** `cageTower()` lines 395-405 build an axis-aligned square with 4 arms in `polished_diorite` (which renders
mid-grey). In MASTER (front crop) and `000512`, each platform is a **bright white elongated octagon that follows the
ring**. It spans the full trough width, runs about 9 blocks either way along the ring with cut corners, and has a
1-block lower grey step all round its edge (stepped skirt). Under it is a thick stone slab with the blue pillar
running down through it.

**Fix:** replace lines 395-405 with a ring-aligned shape:
```java
for (int u = -12; u <= 12; u++) for (int v = -12; v <= 12; v++) {
    int x = cx + u, z = cz + v;
    double r = Math.sqrt(x * x + z * z);
    double across = r - CAGE_R;                                        // radial offset
    double along = Math.toRadians(angDiff(angleOf(x, z), a)) * CAGE_R; // distance along the ring
    if (r < RING_IN - 0.5 || r > RING_OUT + 0.5) continue;
    double o = Math.abs(along) + Math.abs(across) * 0.8;               // octagon metric
    if (along > 9.5 || o > 12) continue;
    boolean edge = along > 8.5 || o > 11 || r < RING_IN + 0.5 || r > RING_OUT - 0.5;
    if (edge) { set(x, Y_WHITE - 1, z, BRICK); set(x, Y_WHITE - 2, z, BRICK); }
    else {
        set(x, Y_WHITE, z, h(x, 0, z, 93) < 0.8 ? "white_concrete" : "calcite");   // MASTER: near-white top
        set(x, Y_WHITE - 1, z, BRICK); set(x, Y_WHITE - 2, z, "stone");
    }
}
```
Also change the cage deck interior (line 423) from `WHITE` to `"white_concrete"` so the deck matches the platform.
In `000034` / MASTER the deck interior is the same bright white as the platform, with a grey stone-brick rim. Keep
`WHITE` (polished_diorite) for the remaining uses.

The trough under the platform must stay open (players drop into it, `000855`). Do not fill below `Y_WHITE - 2`.

**Check:** `metro_cmp_white_plat.jpg` (bright white slab with a grey stepped edge) and `metro_cmp_aerial.jpg` (white
octagons at the 10 pillars, no grey crosses).

## 7. The ribbed walls are too few, too big, too grey and in the wrong place

**Wrong:** `build()` line 105 makes 5 arcs (`ribbedArc(i * 72.0)`) at r 39, 20 degrees long, mostly smooth stone
with 22 % blue. In MASTER (front crop) there is one short ribbed fence per ring segment: about 10, at r 44-47
between the towers and the ring, each standing on a dirt lump. They are whiter, with many full-height blue ribs and
green moss low down. `sb-2/frames/000016` shows white slats alternating with blue concrete posts.

**Fix:**
- `build()` line 105 becomes `for (int i = 0; i < 10; i++) ribbedArc(18 + 36.0 * i, i % 2 == 0);`
- `ribbedArc(double a0, boolean chest)`: `R = 45`, arc `a0 - 6 .. a0 + 6`,
  `top = 6 + (int) (h((int) a0, 9, 0, 37) * 4)`.
  Rib colour: if `col % 3 == 0`, the whole column is `BLUE`; otherwise use `"smooth_quartz"` (or `"calcite"`) with
  the moss band. Keep the walkway (stone bricks) on top.
- Place the chest only if `chest` is true. That gives 5 fin chests plus the 2 pit chests, so `mid` stays at 7.
- Add a dirt blob (radius 3, item 2C code) under the middle of each arc, centred at `bottom - 2`.

**Check:** `metro_cmp_aerial.jpg` (a ring of small blue/white fences just inside the trough) and
`metro_cmp_skyline.jpg`.

## 8. The drum roof centre reads beige; the reference shows a white grid

**Wrong:** in `metro_top.png` the drum roof centre is beige. That is white stained glass over the spruce planks at
y 7. MASTER (every drum top) and `map_refs/metro/000068` show a crisp **white lattice with dark cells** round the
water.

**Fix:** in `drum()` line 461 (`else if (d < 3.4) roof = GLASS;`) use
`roof = (Math.floorMod(u, 2) == 0 || Math.floorMod(v, 2) == 0) ? "white_concrete" : "gray_stained_glass";`
On line 457, use `PLANK` only for `d >= 3.4`. Below the lattice, use `"glass"` so it stays see-through.

**Check:** `metro_top.png`, `metro_cmp_aerial.jpg` (the drums in the front corners).

## 9. The drum underside and posts are paler and thinner than in the reference

**Wrong:** MASTER shows a thick dark-brown spruce band under every drum with a row of white window grids round the
rim, and dark posts. Ours has one plank layer at y -1 and a partial one at y -2.

**Fix:** in `drum()` lines 452-455, make the rim 2 deep: set y -1 and y -2 for `d > DRUM_RAD - 1.2`. On the rim,
every third 12-degree sector gets `"white_stained_glass"` at y -1 and `PLANK` at y -2. Change the inner fill at
y -2 to `"dark_oak_planks"` for `d < DRUM_RAD - 2`. Change `POST` to `"stripped_dark_oak_log[axis=y]"` if the posts
still read too light next to `000020` (the reference posts are mid-brown spruce; check first).

**Check:** `metro_cmp_drum_inside.jpg`, `metro_cmp_aerial.jpg`.

## 10. Cage pillar details

**Wrong:** in `000034`, `000038` and `sb-2/000016`, the blue pillar has lighter vertical stripes, and the cage sits on
a small dark-grey plinth above the deck. Ours is plain `blue_concrete`.

**Fix (low priority):** in `cageTower()` line 409, use `light_blue_concrete` on the pillar's 3 middle columns of
each face for every second y (`(y & 1) == 0 && (u == 0 || v == 0)`). Put a 3x3 `polished_andesite` ring at
`Y_CAGE_DECK + 1` round the pillar, under the bars.

**Check:** `metro_cmp_cage_ring.jpg`.

---

## Not to change (verified as matching or deliberate)

- 10 drums, 10 cage towers, the amphitheatre with gold, the chest tags and the counts. They match MASTER.
- The coloured zigzag lines and bars (pink, yellow, blue, purple, green) in MASTER and the frames are **player-placed
  team blocks**. Do not build them (METRO_BUILD.md note 7).
- The balloons in MASTER are smooth custom models. Red concrete is the vanilla stand-in; keep it.

## When done

Update `METRO_BUILD.md`: the layout table (towers at r 21/31 with mixed sizes, the balloon table, 10 ribbed fences at
r 45, the ring sag, the octagon platforms) and "Known differences" items 1, 2, 4 and 5. Re-run all views and make
sure `metro_cmp_*.jpg` and `metro_top.png` / `metro_iso.png` are refreshed. Do not commit unless the owner asks.
