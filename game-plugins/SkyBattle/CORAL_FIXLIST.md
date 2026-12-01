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

# Coral fix list (audit 2026-12-01)

Audit of `src/main/java/com/mcm/games/skybattle/map/CoralMap.java` against the references. Work the items **in order**
(1 is the most visible). Line numbers are for the file as audited (737 lines) and will drift as you edit: search for
the quoted code instead of trusting the numbers.

Reference paths used below:
- `RENDER` = `game-plugins/research/mcc_archive/source_hunt/src-4/images/wiki/sky_battle/SBA-Coral.png`
- `refs/` = `game-plugins/research/mcc_archive/sky_battle/map_refs/coral/`
- `sb1/` = `game-plugins/research/mcc_archive/sky_battle/sb-1/frames/`
- previews = `game-plugins/SkyBattle/previews/coral_<view>.png` and `coral_cmp_<view>.jpg` (reference left, ours right)

## Commands

Compile (from `game-plugins/SkyBattle`, PowerShell):

```powershell
$env:JAVA_HOME = "C:\Users\LeonS\Desktop\java"; $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
C:\Users\LeonS\Desktop\java-tools\maven\bin\mvn.cmd -o -q package
```

Re-render the previews (from `game-plugins/SkyBattle`, same shell so `javac` is on PATH; needs numpy + Pillow):

```powershell
python tools/coral_previews.py                 # all views + top + iso
python tools/coral_previews.py render spawn_ship   # only some views
```

Views: `render`, `spawn_ship`, `spawn_vista`, `mid_bowl`, `tower_path`, `pool`, `top`, `iso`. The camera positions are
hard-coded in `tools/coral_previews.py` `VIEWS` (lines 188-195) and **must be updated in item 1** or every view will
point at the wrong place.

Rules: keep the class deterministic, keep `settle()` last-but-one in `build()`, do not wire the map into `SbMap`,
compile after every item, re-render after items 1, 2, 3, 4 and at the end.

---

## 1. Whole layout is too small and too tight (sizes, distances, sky gaps)

**Wrong.** Every island touches its neighbour. Current radii: mid rim 21, ships at 26, tower island spans r 28-54,
spawn island inner edge r ~58. So: tower island to spawn gap ~4 blocks, mid to tower gap ~7, and the ships fill
the mid-tower gap completely (`coral_top.png`: ship bows almost touch the tower islands).
- `refs/000310_coral_spawn_towers_ship_between.jpg` (vs `coral_cmp_spawn_ship.jpg`): from a ship-line spawn the two
  watchtower islands are separate islands with clear sky between them and the mid; ours is one continuous brown band.
- `sb1/000010_coral_spawn_vista.jpg` (vs `coral_cmp_spawn_vista.jpg`): the watchtower is far away and small; ours
  fills the right half of the screen.
- `refs/000222_coral_tower_island_from_spawn.jpg`: tower island clearly detached from the spawn, long thick island.
- `refs/000322_coral_tower_island_path.jpg` (vs `coral_cmp_tower_path.jpg`): a long walk along the path before the
  tower; ours starts at the tower door.

**Fix.** Constants at the top of `CoralMap` (lines 27-39):

```java
static final int SPAWN_R = 96;        // was 70
static final int TOWER_R = 56;        // was 41
static final int SHIP_R = 30;         // was 26  (MID_R + 3: inner third of the hull under the rim)
static final double MID_R = 27.0;     // was 21
static final double BOWL_SAND = 10.0; // was 7.5
static final double BOWL_WATER = 13.0;// was 9.5
static final double BOWL_SLOPE = 17.0;// was 13
static final int SEABED_R = 118;      // was 86 (must stay > SPAWN_R + 20)
```

Then scale the island bodies so the islands are *bigger*, not just further apart:

a) `towerIsland()` (line 312):
- `int R = 16;` -> `int R = 21;`
- ellipse `uu * uu / (13.0 * 13.0) + vv * vv / (13.5 * 13.5)` -> `uu * uu / (17.0 * 17.0) + vv * vv / (16.0 * 16.0)`
- underside depth `2 + (int) Math.round(7 * ...` -> `2 + (int) Math.round(11 * ...` (RENDER and 000222 show a very
  thick dirt underside).
- path loop `for (double u = -13; u <= 0; ...)` -> `for (double u = -17; u <= 0; ...)`
- side spur `f.x(-4, v)` / `f.x(-3, v)` -> `f.x(-6, v)` / `f.x(-5, v)`, `v <= 7` -> `v <= 10`
- tower position `Frame.snapped(a, TOWER_R + 3)` -> `Frame.snapped(a, TOWER_R + 5)`
- trees: `(-4,-7)` -> `(-6,-10)`, `(4,8)` -> `(5,11)`, `(-9,5)` -> `(-12,7)`; campfire `(-7,-3)` -> `(-10,-3)`
- `new SkyModel.Island(..., 11)` -> `..., 15)`

b) `spawnIsland()` (line 484):
- `int R = 14;` -> `int R = 20;`
- `dMain = sqrt(uu*uu/64.0 + vv*vv/100.0)` -> `sqrt(uu*uu/121.0 + vv*vv/196.0)` (11 x 14)
- `dLobe = sqrt((uu-6)^2/36 + (vv+3)^2/64)` -> `sqrt((uu-8)*(uu-8)/49.0 + (vv+4)*(vv+4)/100.0)`
- `dIn = sqrt((uu+8)^2/16 + (vv-2)^2/36)` -> `sqrt((uu+11)*(uu+11)/25.0 + (vv-3)*(vv-3)/49.0)`
- the coral-plant loop `u -8..8, v -9..9` -> `u -12..12, v -15..15`
- `new SkyModel.Island(..., 10)` -> `..., 14)`
- (props are redone in item 3)

c) `mid()`: the hard-coded radii must follow `MID_R`:
- trees `oakTree(px(a, 21), ..., pz(a, 21), 5)` (line 238) -> `px(a, MID_R - 5)`, `pz(a, MID_R - 5)`
- `hut(180 + 28, 20)` -> `hut(180 + 28, MID_R - 5)`; `gazebo(36 + 72 * 3 - 20, 20)` -> `gazebo(..., MID_R - 5)`

d) `ship()`: keep the ship clear of the rim where masts stand. In `mid()` right after `double rim = rimR(a);`
(line 179) add:

```java
// keep the rim inside the ship line so the masts (v = 0, r = SHIP_R) never cut through the mid
double ds = Math.abs(((a - 36) % 72 + 72) % 72 - 36);    // angular distance to the nearest ship line
if (36 - ds < 16) rim = Math.min(rim, SHIP_R - 2.5);
```

(`ds` is the distance to the nearest *tower* line, so `36 - ds` is the distance to the nearest ship line.)

e) `tools/coral_previews.py` `VIEWS` (lines 188-195), replace with:

```python
VIEWS = {
    "render":      ("source_hunt/src-4/images/wiki/sky_battle/SBA-Coral.png", (16, 15, 88), (-5, 10, 0), 85),
    "spawn_ship":  ("sky_battle/map_refs/coral/000310_coral_spawn_towers_ship_between.jpg", (-55, 2.6, 76), (0, 7, 0), 70),
    "spawn_vista": ("sky_battle/sb-1/frames/000010_coral_spawn_vista.jpg", (2, 2.6, 98), (-30, 6, 56), 70),
    "mid_bowl":    ("sky_battle/map_refs/coral/000928_coral_mid_bowl_game_over.jpg", (13, 30, -21), (-6, 0, 8), 70),
    "tower_path":  ("sky_battle/map_refs/coral/000322_coral_tower_island_path.jpg", (1, 5.6, 42), (0, 11, 63), 70),
    "pool":        ("sky_battle/map_refs/coral/000219_coral_spawn_pool_stone.jpg", (-6, 2.6, 102), (-3, -1, 91), 70),
}
```

If a camera ends up inside a block after item 3, raise its y by 1-2 or nudge it 1-2 blocks; keep the look target.

**Check.** `coral_cmp_spawn_ship.jpg`: two separate tower islands left/right with sky under and between them and the
mid; ship between them, lower. `coral_cmp_spawn_vista.jpg`: tower small and distant. `coral_cmp_tower_path.jpg`:
path runs ~15 blocks before the tower. `coral_top.png`: visible sky rings between mid, ships, towers and spawns
(target gaps: mid rim to tower island >= 10, tower island to spawn island >= 10, ship bow to tower island >= 6).

## 2. Watchtower roof is a stepped block pyramid, not a drooping mushroom cap

**Wrong.** `tower()` roof (lines 400-413) stacks three shrinking layers (c<=5, c<=4, c<=2) with only a 1-block lip:
it reads as a stepped hat (`coral_cmp_render.jpg`, `coral_cmp_spawn_ship.jpg` right). RENDER (left tower),
`refs/000310`, `refs/000222`, `refs/000319`: a broad, low, rounded cap clearly **wider than the deck**, a flat-ish top,
and an outer edge that **hangs down 2-3 blocks** all round in scallops (curls down at the face middles and corners),
standing on tall open log columns (5+ blocks of open space between the deck and the cap).

**Fix.** Replace from `// 4 columns up to the roof` to the end of the `// mushroom roof` loop (lines 400-413) with:

```java
        // 4 tall columns: the cap sits high above the deck (RENDER: open pavilion ~5 blocks)
        int r0 = dy + 6;
        for (int su = -1; su <= 1; su += 2) for (int sv = -1; sv <= 1; sv += 2)
            for (int y = dy + 1; y < r0; y++) setL(f, 4 * su, y, 4 * sv, DLOG);
        // mushroom cap (RENDER, 000310, 000222): low dome, brim 2 wider than the deck, edge hanging down in scallops
        for (int u = -7; u <= 7; u++) for (int v = -7; v <= 7; v++) {
            int au = Math.abs(u), av = Math.abs(v);
            int c = Math.max(au, av), s = au + av;
            if (s > 12) continue;                                   // rounded corners
            int along = Math.min(au, av);                           // 0 = middle of a face
            if (c <= 7) setL(f, u, r0, v, DOAK);                    // brim
            if (c <= 6 && s <= 10) setL(f, u, r0 + 1, v, DOAK);
            if (c <= 4 && s <= 7) setL(f, u, r0 + 2, v, DOAK);
            if (c <= 2 && s <= 3) setL(f, u, r0 + 3, v, DOAK);      // crown
            boolean rimEdge = c == 7 || s == 12;
            if (rimEdge) {
                setL(f, u, r0 - 1, v, DOAK);                        // whole edge drops 1
                if (along <= 2 || along >= 5) setL(f, u, r0 - 2, v, DOAK);   // scallops: face middles + corners
                if (along <= 1) setL(f, u, r0 - 3, v, DSLAB_TOP);   // deepest curl at the face middle
            }
            if (c == 6 && s <= 11) setL(f, u, r0 - 1, v, DSLAB_TOP); // inner lip under the brim (curl)
        }
```

Notes: deck corners are cobble at |u|,|v| >= 4 (line 394); the new columns at (+-4,+-4) stand on them, which is what
RENDER shows (posts at the deck corners). Remove nothing else. The tower grows by 2 + 1 blocks (top = dy + 9).

**Check.** `coral_cmp_render.jpg` and `coral_cmp_spawn_ship.jpg`: dark cap overhanging the deck on all sides with a
down-curled edge, sky visible between deck and cap through the columns.

## 3. Spawn islands are mostly flat sand (need terraces, stone walls, terracotta floor)

**Wrong.** `coral_cmp_pool.jpg` and `coral_cmp_spawn_vista.jpg` (right): a big flat sand plate with a few 1-block
props. References: `refs/000219_coral_spawn_pool_stone.jpg` (stone floor around a sunken pool, terracotta mounds),
`sb1/000030_coral_spawn_islands.jpg` (stone walls 4-5 high, sand terraces at several heights, terracotta floor, big
pool with coral, many kelp stalks), `refs/000301_coral_spawn_terrace_stone.jpg` (stacked sandstone/stone cliff walls
4-6 high, terracotta floor, chest in a wall), `refs/000749_coral_spawn_round3_sand.jpg` (sandstone ledges). Flat open
sand in the references is only a narrow strip.

**Fix.** In `spawnIsland()`, after `f = Frame.snapped(a, SPAWN_R);` (line 515), **replace** the two blocks
`// raised sandstone ledges along the back` and `// low sandstone walls on the flanks` (lines 516-531) with:

```java
        // terraces (000030, 000301, 000749): back third 3 high, middle band 1-2, front flat; spawn pad stays flat
        for (int u = -14; u <= 14; u++) for (int v = -16; v <= 16; v++) {
            int x = f.x(u, v), z = f.z(u, v);
            if (!SAND.equals(get(x, 0, z))) continue;
            if (u >= -2 && u <= 2 && v >= 0 && v <= 4) continue;         // spawn points (spawnsOn: u +-1, v 1..3)
            double n = Noise.value2(x * 0.18, z * 0.18, SEED + 97 + k);
            int lv = u >= 6 ? 3 : u >= 2 ? (n > 0.45 ? 2 : 1) : (n > 0.72 ? 1 : 0);
            for (int y = 1; y <= lv; y++)
                set(x, y, z, y == lv ? SAND : (h(x, y, z, 99) < 0.35 ? STONE : SST));
        }
        // stone cliff walls 4-6 high on the back corners and one flank (000030, 000301)
        int[][] walls = {{7, -9, 4, 3, 6}, {7, 6, 4, 4, 5}, {-1, 10, 5, 2, 4}};   // u0, v0, length(v), depth(u), height
        for (int[] w : walls) for (int du = 0; du < w[3]; du++) for (int dv = 0; dv < w[2]; dv++) {
            int x = f.x(w[0] + du, w[1] + dv), z = f.z(w[0] + du, w[1] + dv);
            if (get(x, 0, z) == null) continue;
            int hh = w[4] - (h(x, 3, z, 101) < 0.3 ? 1 : 0);
            for (int y = 1; y <= hh; y++) set(x, y, z, y > hh - 2 && h(x, y, z, 103) < 0.5 ? SST : (h(x, y, z, 105) < 0.3 ? ANDESITE : STONE));
        }
        // terracotta floor in front of the walls (000301, 000030: the reddish-brown floor)
        for (int u = 1; u <= 5; u++) for (int v = -8; v <= -3; v++) {
            int x = f.x(u, v), z = f.z(u, v);
            int gy = groundY(x, z);
            if (gy != Integer.MIN_VALUE && gy <= 2 && h(x, 0, z, 107) < 0.85) set(x, gy, z, TERRA);
        }
```

Also in the same method:
- stone apron (line 538): `u = -7..0, v = -8..0` -> `u = -10..0, v = -11..0`, and coverage `< 0.75` -> `< 0.9`
  (000219: the pool sits in a solid stone floor).
- pool (lines 540-549): `u = -5..-1, v = -6..-1` with rim at -5/-1/-6/-1 -> `u = -8..-1, v = -9..-1` with rim
  `u == -8 || u == -1 || v == -9 || v == -1` (000030 pool is ~6 x 7 water).
- crafting table / barrel (lines 571-572): `(-3,-8)` / `(-2,-8)` -> `(-3,-11)` / `(-2,-11)` (they would land in the
  bigger pool rim otherwise); if `get(x,0,z)` is null there, use `(-3,-10)` / `(-2,-10)`.
- kelp (lines 557-558): replace the two calls with four, taller: `kelp(f, 8, -5, 10, 0); kelp(f, 9, -3, 7, 1);
  kelp(f, 2, 11, 9, 1); kelp(f, -9, 4, 8, 0);` (000030 / 000222: clusters of tall kelp). `kelp()` uses `groundY`,
  so it sits on top of the terraces automatically.
- bushes (lines 554-556): `(4,6,2)`, `(-7,6,1)`, `(7,-3,1)` -> `(5,9,2)`, `(-10,8,1)`, `(10,-4,2)`.
- stone outcrop + blast furnace (lines 533-537): move `v = 5..7` -> `v = 7..9` and the furnace `(-3,1,6)` ->
  `(-3,1,8)`.
- plants loop `for (int y = 2; y >= -2; y -= 2)` -> `for (int y = 3; y >= -2; y--)` so fans also land on the new
  terrace tops at y 1 and 3.

**Check.** `coral_cmp_pool.jpg`: stone floor and a bigger sunken pool, terracotta and stone walls around, little bare
sand. `coral_cmp_spawn_vista.jpg`: sand terraces stepping up, grey walls, several kelp stalks. `coral_iso.png`: spawn
islands read as lumpy multi-level reefs, not flat plates.

## 4. Mid rim is a near-perfect circle at one height; the bowl floor is flat

**Wrong.** `rimR()` (line 165) is `MID_R +- 2` with very low frequency noise, so the rim is a smooth disc; every rim
block is at `Y_RIM`; the sand floor is flat (`midTop` returns `Y_SAND` for all `r < BOWL_SAND`).
`refs/000928_coral_mid_bowl_game_over.jpg` (vs `coral_cmp_mid_bowl.jpg`): irregular, lumpy outline, grass at several
heights, stone terraces, and the sand floor is a **mound** whose contour steps show as rings. RENDER: the mid is an
irregular long band, not a disc. `refs/000925_coral_mid_bowl_spectator.jpg`: cobble walls are long and 3-5 high.

**Fix.**
a) `rimR()` (line 165):

```java
double rimR(double a) {
    double lobes = Math.sin(Math.toRadians(a * 3 + 40)) * 2.5 + Math.sin(Math.toRadians(a * 7 + 10)) * 1.5;
    return MID_R + lobes + (Noise.value2(a * 0.35, 0.5, SEED + 21) - 0.5) * 5;
}
```

b) Sand mound in `midTop()` (line 169): `if (r < BOWL_SAND) return Y_SAND;` ->
`if (r < BOWL_SAND) return Y_SAND + (r < BOWL_SAND * 0.35 ? 2 : r < BOWL_SAND * 0.7 ? 1 : 0);`
and in `mid()` the ripple line (line 197): replace `Math.abs(rip - 2.5)` / `Math.abs(rip - 5.0)` with
`Math.abs(rip - BOWL_SAND * 0.35)` / `Math.abs(rip - BOWL_SAND * 0.7)`. Centre barrel (lines 243-244): `Y_SAND + 1` ->
`Y_SAND + 3` (both lines).

c) Terraced grass rim. Add a helper next to `rimR`:

```java
/** Extra height (0..2) of the outer grass band: grass terraces on the rim (000928, RENDER). */
int rimLift(int x, int z, double r) {
    if (r < BOWL_SLOPE + 5) return 0;                       // keep the lamp/barrel ring at BOWL_SLOPE + 3 flat
    double n = Noise.value2(x * 0.15, z * 0.15, SEED + 26);
    return n > 0.78 ? 2 : n > 0.6 ? 1 : 0;
}
```

In `mid()`, right after `int top = midTop(r);` (line 181) add `if (r >= BOWL_SLOPE + 0.6) top += rimLift(x, z, r);`.
Then props on the outer band must use the lifted ground:
- trees (line 238): `oakTree(x, Y_RIM + 1 + rimLift(x, z, MID_R - 5), z, 5)` with `x = px(a, MID_R - 5)`, `z = pz(...)`.
- `hut()` (line 276): fine (it clears its interior and writes walls), but add before its loops:
  `for (int u = -3; u <= 3; u++) for (int v = -3; v <= 3; v++) for (int y = Y_RIM + 1; y <= Y_RIM + 2; y++) setL(f, u, y, v, null);`
- `gazebo()` (line 297): add the same clearing loop with `-4..4` before its first loop.
- grass/flower decoration (lines 199-203) uses `top + 1`, already correct.

d) Cobble wall ring (lines 206-214): `if (seg > 26) continue;` -> `if (seg > 46) continue;` (long segments, 000925),
height `2 + (int)(... * 2.5)` -> `3 + (int)(... * 2.5)` (3-5 high), and set the base at the local ground:
`int base = Y_RIM + rimLift(x, z, rr);` then loop `y = base + 1 .. base + hgt` (rr = BOWL_SLOPE + 1.2 gives lift 0,
so this is just future-proofing).

**Check.** `coral_cmp_mid_bowl.jpg`: lumpy outline, grass steps on the rim, raised sand mound with two contour rings,
long grey wall segments. `coral_top.png`: mid outline no longer a circle.

## 5. Ships: too many, too tall masts; hull too shallow

**Wrong.** 5 ships x 3 masts, tops at y 14-17 (10-13 above the rim): `coral_cmp_mid_bowl.jpg` (right) shows 15 dark
poles ringing the mid like a fence; `coral_iso.png` the same. `refs/000319_coral_ship_under_mid.jpg`: **2** masts
with crossbars, tops roughly level with the rim trees; the hull is deep and rounded (keel ~7-8 below the deck) and
wide, tucked under the edge of the mid. `refs/000928`: no forest of masts around the bowl.

**Fix.** In `ship()`:
- masts (line 462): `int[][] masts = {{-6, 15}, {0, 17}, {6, 14}};` -> `int[][] masts = {{-5, 10}, {3, 12}};`
- keel (line 449): `int keel = -7 + (int) Math.round(Math.abs(uu) / 6);` ->
  `int keel = Y_DECK - 7 + (int) Math.round(Math.abs(uu) / 2.5);`
- taper (line 451): `double wy = w - (deck - y) * 0.55;` -> `double wy = w - (deck - y) * 0.45;`
- `beam()` (lines 433-438): `return 2.5;` -> `return 3.0;`, both `3.6` -> `4.5`.
- keep `if (y < keel) continue` behaviour as is (the loop already starts at `keel`).

**Check.** `coral_cmp_mid_bowl.jpg`: at most a few mast tips above the rim. `coral_cmp_spawn_ship.jpg`: a deep brown
hull between the towers, under the mid edge, masts with crossbars not much taller than the rim trees.

## 6. Watchtower proportions (secondary, after item 2)

**Wrong.** RENDER: the tower body is about as wide as the plinth and has dark oak **log pillars in the middle of each
face** flanking a tall arched opening; the plinth base is stepped cobble. Ours: 7 x 7 body on a 9 x 9 plinth with
small windows (`coral_cmp_render.jpg`, `coral_cmp_tower_path.jpg`).

**Fix.** In `tower()` body loop (lines 379-390): add log pillars at `along == +-2` on each face:
after `String b = corner ? DLOG : DOAK;` insert `if (!corner && Math.abs(along) == 2) b = DLOG;` (move the
`int along = ...` line above it). Make the window taller: `y <= b0 + 4` -> `y <= b0 + 5` and the arch top test
`y == b0 + 4` -> `y == b0 + 5`. Optional, low priority.

**Check.** `coral_cmp_render.jpg`: vertical dark stripes on the tower faces, tall arched opening.

## 7. Small palette / feature notes (do last, each is minor)

- **Tower path colour**: RENDER and `refs/000322` show a clearly **orange** path; `dirt_path` renders tan-brown. GUESS:
  the MCC pack retextures it. Leave `PATH` as is unless the owner asks; do not invent a block.
- **Red ring**: RENDER shows the ring with visible thickness. In `ring()` (line 673) also set `y = Y_RING + 1` for
  `d == hd` (2-high outer edge). Low priority.
- **Seabed** stays (refs `000316`, `000319` show the sand floor with ripples far below). Only `SEABED_R` changes
  (item 1).
- Not to add: ENDER CUP / MCC sky signs (branding), team-colour blocks in mid frames (player-placed).

## 8. Update the docs

After everything compiles and the previews are re-rendered, update `CORAL_BUILD.md`: the layout table numbers (spawn
radius 96, tower radius 56, ship radius 30, mid 27, bowl 10/13/17, seabed 118, island sizes), "Known differences"
items 1, 3, 4, 5 and 6 (mark what was fixed), and the loot-spot table if counts changed (they should not). Keep the
permission block at the top.

## Done when

- `mvn -o -q package` succeeds.
- All 8 previews re-rendered; in `coral_cmp_spawn_ship.jpg` sky is visible between each tower island and the mid,
  the tower roofs droop, and no view shows a ring of masts around the mid.
- `coral_top.png` shows separate islands with gaps; the mid is not a circle.
