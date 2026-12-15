# Hole in the Wall: the N / E / S / W letter bays (research, 2026-12-15)

Question: what does the real MCC Hole in the Wall arena show around the platform so players can call "north!"?

No footage was downloaded and nothing third-party was copied into the repo. All frames below are in the private MCC research archive
`game-plugins/research/mcc_archive/hole_in_the_wall/` (hitw-1, see its `REFERENCE_IMAGES.md` and `notes.md`); paths are relative to `hitw-1/frames/`.
The archive frames come from the MCC wiki/MCC Island wiki renders and two public VOD sections (MC Championship stream "Colour the World", De Hef; PeteZahHutt MCC Absolute Zero VOD, Frozen Pit). yt-dlp and a new wiki pass were not needed.

## What MCC looks like

- The platform floats in a pit; the **four sides of the pit are four "bays", one per compass direction**, each with its own **colour**: North **blue**, East **yellow**, South **purple**, West **green**.
  Evidence: `classic_arena_mcci_topdown.png` (looking down on the Classic platform: blue bay with a white panel and a blue "N", yellow bay with an "E", green and purple bays at the sides; the pit floor under each bay is that bay's colour).
- Each bay is framed in **red and white** (thick red beams, white quartz trim, black corner blocks) and its far wall carries a **big letter panel**: white tiled field, the letter in the bay colour, a dot/diamond motif either side of the letter (`classic_arena_mcci_topdown.png`).
- The walls come out of those bays; the panels are the "side labels". Same idea on every map, restyled per theme:
  - Classic (`classic_arena_event_1080.png`): bays and panels inside a red/white/black-and-white-checker studio, glass-walled pit around the platform, MCC sign on the wall.
  - Fishbowl (described in `notes.md`, section Fishbowl): purple "S" screen behind the platform, blue "N" and yellow "E" side panels.
  - De Hef (`020235_dehef_start_platform_detail.jpg`, `020300_dehef_arena_bridge_wide.jpg`): giant red-framed letter boards (an "E" and an "N" visible, yellow/pink/purple glyphs) floating over the water at the four sides; the Observer cam shows two of them at the platform ends.
  - Frozen Pit (`notes.md`): purple letter panels (S, E) on industrial walls.
- The platform sits in the middle at about player-eye height of the panels; the letters are large (several times a player's height) and read from the platform without looking up much.

## What we built (own art, no MCC logos)

`HitwEnclosure.java` (called from the end of `Arena.build()`), purely cosmetic:

- A square box (inner -24..23 on both axes, floor y 84, top y 114): dark gray concrete walls, red/white trim, black base, open roof.
- One letter panel per side at the far wall, 22 x 22 blocks: red ring, team-colour ring, white field, black plate, a 10 x 14 block letter (bright team colour) and a small diamond either side. N blue, E yellow, S purple, W green, as in MCC.
- A team-colour partition on each side of every bay (lateral -12 and 11, from the gate to the panel, red-capped), and a pit floor split into four team-colour triangles.
- Compass is exactly the one the game already uses (`Wall.fromName()`; Minecraft north = -Z): the N panel is at z -25 (facing +Z), E at x +24, S at z +24, W at x -25. A wall that "comes from the West" (axisX, dir +1, starts at x -14) comes out of the bay with the W panel. Letters were checked for reading direction from the platform (not mirrored) on all four sides.
- Preview renders (our own art, safe to keep): `previews/hitw_arena_nesw_a0.png`, `previews/hitw_arena_nesw_a2.png` (isometric, two corners) and `previews/hitw_arena_nesw_top.png` (top-down). A sample slime wall is drawn crossing the corridors to show the clearance.

Not copied from MCC: the checker floor, MCC sign, glass pit, spectator stands, mannequins. Left for later if wanted.
