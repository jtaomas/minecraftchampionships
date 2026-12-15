# Meltdown Laboratory room audit 2 (2026-12-15, after the rebuild T3.1-T3.10)

Our renders compared with the MCC frames on the reference boards in `previews/rebuild_refs/<board>.png`. Frame numbers
(`board n`) are the numbers printed on each board. The raw files are listed in `REBUILD_REFS.md`.

Side-by-sides from after the fixes: `previews/rebuild_refs/audit2_<type>.png`. Each shows the board on top and our
top-down and iso renders below. They are local only, like the boards.

Note: the room renders are cut at WALK+9, so anything higher does not show in them: the chem column top, orange beams
and wall greenery.

Status per item: **[done]** = changed in this pass, **[open]** = still different, left for later (reason given).

## Shared shell (all rooms)

- Owner's report: "small red things float along the top of walls". **Checked:** a scan of the generated lab found no
  red block without support.
  - The only red blocks at WALK+5 and up are 228 redstone lamps, the door-portal alarm lamps, each sitting on the
    orange lintel against the wall.
  - There are also capture-wall stripes and the red-brick sub-room tops.
  - So the floating red things were the old siren displays, which were moved onto the door frames today.
- [open] MCC upper storeys show orange girders leaning at angles across the corners (ring_chem 1-4, ring_store 2-4).
  Ours stand upright against the wall. This is now added inside the chem room only.
- [open] MCC floors have darker polished paths in front of machines (walls_ceiling, arm 4). Ours are uniform stone brick
  everywhere except the arm (see below).

## Central Core (`core` board; owner screenshot x136 y72 z109)

1. **[done] The balcony was 1-2 blocks wide in the middle of every wall.** Before the fix:
   - The railing circle had radius `half - 2.5` (19.5 in a 45-wide core), so at mid-wall the ring was only the railing
     plus one cell.
   - That one cell was also where the quartz wall pillars stand.
   - The NE and SW wall stairs cut 3-block holes into that strip.

   MCC's gallery (core 1-3, 6) is a broad ring, about 4-5 wide. Now the radius is `half - 5.5`:
   - 4 walkable cells at mid-wall;
   - 3 past a wall pillar or beside a stairwell;
   - the corners are wide landings.

   The wing pillars now rise through the balcony floor. This also fixes the "weird outer boundary", the ragged 1-2
   block strip between the circle and the square wall. `tools/central_room_previews.py` still walks from every door
   to the deck and to the balcony: 0 problems.
2. [open] MCC's gallery floor is plain light grey. Ours has a diagonal light-grey stripe every 4 (core 1-3). Minor.
3. [open] MCC core 4, 5 and 8 show the hub as a dark deck with white wing ramps. Ours matches. The pinwheel fan layout
   is not built, by the owner's decision ("keep ours").

## Spawn / Entrance Lab (`spawn` board)

1. **[done] Staircase sides.** MCC's wide white staircase runs between solid navy balustrades with a light cap
   (spawn 2, 3, 6, 7). Ours had open sides. Now there is a navy wall rising with the steps on both sides, with a
   quartz slab cap.
2. [open] MCC's lime tank row stands at floor/ledge height on the back wall, with dark machines and cyan pipes between
   them (spawn 10, 12). Ours stand on the +5 balcony ledge. Moving them would empty the balcony.
3. [open] MCC's walls along the stair landing are dark blue up to the walkway (spawn 5, 8). Ours are the standard white
   lower band. This is shell-level.

## Chemistry Lab (`ring_chem` board)

1. **[done] The teal column.** MCC has a teal/cyan column from floor to ceiling (ring_chem 2). We had a 1-wide copper
   chimney 4 high with a lightning rod. Now the column is 3x3 from the reactor top to the roof, with:
   - waxed oxidized copper and cyan glass windows;
   - a light-grey ring every 4 blocks;
   - a sea-lantern core.
2. **[done] Orange beams overhead.** MCC has orange L-beams over the corners (ring_chem 2, 3, 9). We had none. Now there
   are four L-beams, 2 high at WALK+11..12, 9 long each way.
3. [open] MCC 9 (top-down) shows cyan pool corners and leaves on the partitions. We have none. There is no free corner:
   the sub-rooms and gallery take them.

## Server Room (`ring_server` board)

1. **[done] The middle.** Ours had a glowing hologram column with an end rod; no MCC frame shows one. It is now a
   stepped 3x3 black server tower with lit blue panels, 7/5/3 high, matching the black server columns on the benches
   (ring_server 2-4).
2. [open] MCC's benches are longer, about 10+ blocks, and run the length of the room (ring_server 2-4). Ours are 6 x 5.
   They are boxed in by the south door lane and the gallery stairs, so lengthening them means relaying the room.
3. [open] The teal glass floor/panel area in ring_server 3/4 (lower left) is not built.

## Tank Hall (`ring_tank` board)

1. [open] MCC surrounds the pool with bulky dark-green machines 2-4 high on its long sides (ring_tank 2, 5, 6). Ours has
   green machines only by the north door path and on the side walls. The pool's long sides are walkway with crate
   spots, so machines there would move the crate spots. This is the biggest remaining difference in this room.
2. [open] MCC's cyan pipe climbs diagonally over the pool (ring_tank 3). Ours is a square arch.
3. Matches: the lime pool with quartz rim and railings, the white +5 gallery with dark railings (4), and the lime tank
   columns (7-9).

## Storage Bay (`ring_store` board)

1. **[done] Mezzanine decks.** From above they were four bare oak squares. MCC's platforms carry crate stacks and
   barrels, and the planks show seams (ring_store 2, 4, 5). Now every mezzanine has:
   - a 2x2x2 oak crate;
   - a barrel cluster;
   - a spruce plank seam every 4.
2. [open] In the 45 x 33 version (L53) the middle cross is a large empty floor. MCC 013442 shows tanks and machines in
   the middle of the room.
3. [open] The teal wall slabs (ring_store 6, 8) are only under the decks.

## Generator Room (`ring_gen` board)

1. **[done] Solar panels.** The generator tops were pale daylight detectors, which render pale green. MCC's are dark
   blue panels in a grey grid (ring_gen 1, 4). Now they are blue stained glass in a light-grey frame every 3.
2. **[done] Machine base.** MCC's machine foot is hazard-striped (ring_gen 1, 5). It now has a yellow/black striped
   bottom row; before, it was all yellow down to the apron.
3. Matches: the red-brick buildings with white window frames, the oak stairs, the orange cross beams and the big oak
   crates (2-7).

## Bio Lab (`ring_bio` board)

1. **[done] Greenery on the walls.** MCC's walls are overgrown at the top (ring_bio 1, 3, 5, 8: moss and leaves on the
   wall tops). Ours had greenery only on the gallery front. Now moss and azalea leaves run along the top of every wall
   (WALK+11..13), hanging down in clumps of 1-3.
2. [open] MCC's lower walls are light grey with a dark-teal horizontal stripe (ring_bio 1-4). Ours are the standard white
   panels. This is shell-level.
3. [open] Our glass-railed catwalk across the middle is not in any frame. It is kept because it gives the room its
   second-level route and crate spot.

## Reactor Wing / plus arm (`arm` board)

1. **[done] Navy floor.** MCC's floor has a dark navy band along the walls with a ragged edge (arm 4, 5). Ours was all
   stone brick. Now there is a blue terracotta band, 5-6 deep, under both galleries.
2. **[done] Gallery crates.** MCC has oak crates on its ledges (arm 1, 7). Ours had none. Now there are 2 crates on each
   gallery.
3. Matches: the glass-fronted bench row (2, 5, 6), the dark stairs (5, 6) and the lime tank strip on the rail (8).

## Capture Lab, MCC 26 (`capture_mcc26` board; L24, L42)

1. **[done] Raised corners.** Ours were two blank grey 11x11 slabs, the dominant shape from above. MCC's are dark ledges
   reached by stone stairs, with crates on them (capture_mcc26 3, 8, 15). Now they have:
   - deepslate-brick faces;
   - a stone-brick deck with a polished deepslate border;
   - a 2x2x2 crate and two 2x2 crates;
   - a barrel row.

   The crate spots and stair landings stay free.
2. [open] The MCC 28 version adds cyan blocks and a big yellow glass slanted element (capture_mcc26 12, 13, 15).
3. Matches: the dark pad with white tiles and the stack, the stripe murals, the low coffered ceiling, the 3x3 crates and
   the window-wall booth.

## Capture Lab, greenhouse (`capture_greenhouse` board; L22, L44)

1. **[done] Floor.** The MCC floor is mostly orange terracotta and packed mud in big patches (capture_greenhouse 3-6, 9,
   12). Ours was mud, coarse dirt, grass and moss with no orange. It now has large orange and brown terracotta patches.
2. **[done] Trees.** MCC's oak trees have full 5x5 crowns about 5-6 up (3-5, 10-12). Ours were 3x3 azalea bushes on
   sticks. The two big trees are now 6-high oaks with round 5x5 crowns. A tree falls back to the small one if its crown
   would touch a door lane or a prop.
3. **[done] Cacti.** MCC has cacti (board 4). Ours had none. There are now 3 cacti on sand where the floor is clear.
4. **[done] Railings.** MCC's balcony railings are dark (2, 5, 9). Ours were white glass panes. They are now iron bars.
5. [open] MCC's balconies are narrower and the room reads greener and busier under them (5, 9). Ours are 6 deep and
   dominate the top-down view. Narrowing them is possible: the deck count is 351 against a minimum of 40.

## Audit after the changes

`python tools/lab_previews.py map`: every room above 50% cover with a +5 deck, stairs, a tall piece and floor and deck
crates. Result: `crate spots total 262, floaters 0, problems 0`. `tools/central_room_previews.py`: problems 0.
