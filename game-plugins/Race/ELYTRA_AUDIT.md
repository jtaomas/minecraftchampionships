# Race: elytra map audit (Kite Festival, Hylur North Arc, Hylur Ribcage)

Read-only audit: no code, config or map data was changed. Renders are in `previews/elytra_audit/`. Nothing was flown on a server; the "flyable" statements come from the project's own Kite glide validator (`tools/b/out/kite_validation.txt`, vanilla elytra tick model) and from my own vanilla-tick flight sim for the Hylur maps (`previews/elytra_audit/hylur_glide_sim.py`, crude pilot, ring-to-ring, no collision). Bar = Ace Race Clouds 2 (frames in `game-plugins/research/acerace/`): open sky, big readable pads, one meaning per colour, forced ordered route, checkpoints you can always respawn at.

Supersedes the elytra part of `AUDIT.md` (section 5.4-5.6) where they disagree; the main correction is that Kite's route IS forced by geometry (see K2).

## Verdicts

| Map | Verdict | One line |
|---|---|---|
| Kite Festival | **FIX, do not scrap** | The course structure is sound and validated (sealed canyon, 1,430 blocks, expert 43 s, median ~90 s). What fails the Clouds 2 bar is readability inside the canyon, the TGTTOS-era finish and ledges, and missing engine features (ordered gates are not needed, but air respawn, rocket floor, boost are). |
| Hylur: Ribcage | **FIX (only if the licence allows public use), otherwise park** | Best scenery of the three and a nicer flight rhythm, but no course enforcement, thin 1-block glass rings, trunks on the line, no safety net. |
| Hylur: North Arc | **FIX, lower priority than Ribcage; scrap if the licence is private-only** | Same problems, plus bigger climbs (+24, +23, +13) and three 100-155 block gaps. |

**Licence flag for both Hylur maps:** `map.yml` says "private use only (author: 'we allow people to use it in private, not in public')". If MCM tournaments are streamed or run for a public audience, these two cannot be used at all, and everything below about them is moot. Needs an owner decision before any work.

---

## 1. Kite Festival

Images: `kite_top.png` (folded canyon, 4 legs + 3 hairpins), `kite_iso.png`, `kite_profile.png` (unfolded height profile with every opening and both simulated lines), `kite_start.png` (view from the gantry), `kite_pov_mast_forest.png`, `kite_pov_finish.png`.

### What is actually there (numbers)
- 360k blocks, 64 block types. Centre line 1,426 blocks, gantry y 173 down to the meadow y -45 (218 blocks of height over ~1,430 = average 1:6.5, steeper than the 1:10 elytra glide, so the whole course is a glide-assisted dive; nobody runs out of height on the safe line).
- 25 gates + 2 tubes, three openings per gate (lime 9-11 wide, orange 5-7, red 3x3 or 1-wide slots), 21 movers, 11 gold refill openings, 5 ledge checkpoints, 42 bonus openings.
- Validator: safe line 27/27 gates in 65 s with boosts (81 s with no rockets at all, avg 21 b/s), fast line 29/29 in 43 s but only with 8 rockets (without them 20/29 gates and wall contact). Median ~91 s, weak ~120 s (cut off by the time skip: half finished -> 20 s left). Time and rocket budget are fine: 6 rockets at the start + 11 refills of 2.
- Gate spacing is 25-30 blocks (about 1 s at 30 b/s) in the busy stretches, but there are three gaps of 220-250 blocks with only a hairpin and a pendulum (turns 1, 2, 3 and the last 250 to the finish): 7-9 s each with nothing to do.

### Problems, ranked

**K1. Inside the canyon, you cannot read it (the biggest gap to Clouds 2).**
Every wall is a full-height striped canvas screen, every opening is a black frame with froglight ring, 64 block types, rainbow bunting, kite motifs. `kite_pov_mast_forest.png` shows what a pilot sees in the Tether Forest: a wall of vertical stripes (teal, white, red, purple, black, orange/cream frame) with the next slot a thin sliver in the middle. The three lines are lime/orange/red frames but all next to each other and the same busy stripes surround all of them. Clouds 2 uses few, big, flat shapes with open sky and one colour per meaning. Also: the sky, balloons, floating islands and the kite landmark that the owner asked for (feedback 3) are outside walls 50-60 blocks high, so a pilot never sees any of it. The iso render looks great from outside; nobody flies outside.
Fix: (a) plain wall colour per leg (one muted tone, no stripes) and keep colour only on gate frames and line markers; (b) open the canyon: lower the crest (`KiteCourse.crestY`) from ~55 above the flight line to ~12 above it on legs B-D, or replace alternate wall bays with open-sky cut-outs, so the balloons/islands/the finish kite are visible from the line; (c) a floating "NEXT" banner of the same colour on top of each gate; (d) a giant, tall, single-colour pillar beside the opening that every pilot should aim at (Clouds 2 style landmark) instead of three equal frames. Effort: 2-3 days of generator work (palette + crest + a few new decor builders), no engine change.

**K2. Route forcing: better than the old audit said, but there are still two ways to skip.**
The canyon is sealed (3D flood fill: 0 outside cells), gates span wall to wall and floor to crest, and 76 hazard boxes sit outside the walls, so you cannot fly past a gate. That is a stronger forced route than any imported map. The two ways to skip are (1) the 5 ledges + ladders (8-10 s climb, relaunch to the next 2-3 gates), which exist for punching and are dead weight now, and (2) at the end, the hedge choke and pen. Fix: delete the ledges (or keep them only as 5 checkpoint platforms without ladders; see K4), and make the finish a plain line. Effort: half a day.

**K3. The finish is a 1-wide slit, plus TGTTOS leftovers.**
`kite_pov_finish.png`: a big black/white checker wall with a 1x12 slit that everybody must thread (the validator calls it "one 1-wide slit, 12 tall"), then a hedge choke, a 35-wide pen and decoy chickens. 40 racers at ~30 b/s funnel through one block of width with crash-kills on: a graze of the slit edge = crash = back to the last ledge. That is both unfair and a pile-up. Race's finish rule is "cross the line" (`race.finish: line`), so the choke, pen, hay strip and chickens are all unnecessary. Fix: replace the slit with a 15x15 finish ring (the generator already builds a 15x15 finish frame before the slit), put the finish volume in its opening, land on the meadow after. Keep the 1-wide slit as the red HARD opening only. Effort: half a day. (Also see `README` "Not verified": finish volume tunnelling at elytra speed, 3.5 blocks/tick; use a 5-deep volume or the swept-plane test.)

**K4. Crash and respawn handling hurts the wrong players.**
Config: `crash-kills: true`, `floor-kills: false`, `crash-min-speed 0.25`. Crash returns you to the last of only 5 checkpoints (first one at turn 1, about s 270). A crash in the first 270 blocks (drops, slalom: the busiest 4 screens) means back to the gantry, 15-20 s lost. A racer who lands on the meadow is not dead but has to climb a ladder or rocket up. Fix (also asked in `_candidates/RACE_FEATURES.md`): checkpoint after every 2nd gate group (8-9 total, one per ~170 blocks), respawn in the air at the opening plane with 3 rockets and forward speed (air respawn; today respawn = standing on a ledge), rocket floor 3 at every gate and a 2 s empty timer so no one is stranded. Effort: engine feature in `FeatureRuntime`/`RaceGame` (about 2 days), shared with every elytra map.

**K5. Difficulty pays through three side-by-side frames, which is hard to read and punishes the first flight.**
A first-time flyer meets "EASY / MEDIUM / HARD" signs, three frames side by side (dx -10 / +4 / +14, widths 9 / 6 / 3), the slot position changes every gate, and a wrong choice at speed means a wall hit = crash. 16 of the 20 three-line gates are side by side; they are at least 5 blocks apart but can be flown past while looking at the wrong one. The owner asked for this (feedback 2-3) so keep the idea; make it legible: one big lime default opening in the middle of the line every time (same position each gate, centred), the bonus lines as clearly smaller frames above or below, not left/right. That also keeps the lime line a straight, predictable flight path. Effort: 1-2 days (`KiteCourse` hole layout + validator rerun).

**K6. Start gantry.**
`kite_start.png`: you stand on a long strip looking at a huge dark blue banner (kite emblem) 25 blocks ahead that covers the canyon, with the first openings in the bottom third and a lot of dead sky above. The floor drops 3 s after GO (`elytra.floor-drop-delay-seconds`), which only exists so racers could shove each other, but Race has `punching: false`. Fix: set the delay to 0 (config only), lower the banner so the three first openings and the way ahead are visible, make the first gate lime-dominant. Effort: 1 hour (config + one banner constant).

**K7. Dead stretches and the hairpins.**
Three 220-250 block sections have nothing to do. The hairpin scrub costs 25-40% speed (README) and rockets are used there. Clouds 2 has an event every ~8 s. Fix: add a rotor or ring-boost "gust" in each hairpin, put refill + checkpoint there, add a second row of decor on the inside of the turn. Effort: 1 day.

**K8. Fast line is only a rocket line.**
The fast line (43 s) works only with 8 rockets (without them 20/29 gates); the safe line needs only 5-6 rockets with boosts, 0 without. The measured gap, 43 s vs 65 s, is 34%, which is a healthy reward, but it also means a skilled player holds 6 rockets all race. The refill rule (+2 at gold rings) is OK but rings are optional. Fix: the rocket floor in K4 replaces hoarding.

**K9. Smaller things**
- Chat kit line still says 2 rockets while the player has 6 (README).
- HUD still has "whack" strings (README "Not verified").
- 5 punching ledges and a finish row of 18 chickens are TGTTOS-only; remove them from the Race build.
- The movers (21) are tuned "no faster than playtest-2", and open >= 35-50% of the time, so they do not threaten the lime line. The owner (feedback 3) wanted bigger centre-line movers; they were made bigger but the lime line was kept clear, which is why feedback 3 item 6 is likely still true for easy flyers. Fine, but check by watching a playtest.

### Kite Festival score against Clouds 2 (my judgement)
Route forcing 8, direction 5, readability 3, checkpoints 3, obstacles 6, pacing 5, finish 3, scenery visible from the line 2, length 7. **Overall about 5/10 today; reachable 8/10 with K1-K6.**

---

## 2. Hylur: North Arc

Images: `hylur_northarc_top.png`, `hylur_northarc_pov_start.png`, `_pov_r2.png`, `_pov_r4.png`, `_pov_r7.png` (rider's-eye views looking from one ring station to the next; the camera sits at ring height, so a trunk in the shot is a trunk on the line).

### Facts
- Credit QuanticsBuild, "rings 33-47 of 82", licence private only. 565 x 208 x 931 box, 2.86M blocks (mostly giant trees, mushrooms, terrain). Start on a strip at (-246, 102, 93) facing yaw -120.
- Ring stations along the medium line (centres from the map's own bonus boxes): (-119,67,94), (-51,63,119), (5,81,189), (130,105,264), (199,111,286), (240,98,340), (221,78,389), (196,45,437), (209,25,537), (198,38,692), (175,51,778), goal row at (155..177, 43, 865). Horizontal gaps 52-155 blocks, with climbs of +18 (r3 to r4), +24 (r4 to r6, 146 blocks), +23 (r6 to r7), +13 (r13 to r14). The tail has a 100 block and a 155 block gap (z 437 to 537 to 692).
- Kit: 2 + 4 map rockets = 6 and 5 refills of +2 (rings 3, 6, 9, 12, 15) = 16 total. 4 checkpoints (rings 4, 7, 10, 13), 2 pendulums, 19 bonus regions. No `course:` block.
- My vanilla-tick sim (naive pilot, ring to ring, no tree collisions): completes in ~50 s using ~8 rockets; with 0 rockets it can never make the first climb (stalls); 6 are enough to reach the first refill. The builder's own estimate is 37-43 s expert with 6 rockets, so my number is a rough upper bound and not a validation.

### Problems, ranked
1. **Rings are 1-block-thick glass outlines about 9 across, drawn in three overlapping colours (mint, orange, red) at every station.** In `hylur_northarc_pov_r2.png` three circles overlap into one tangle; in `pov_start` the mint ring is almost invisible against the sky; at 70 blocks distance the ring is a few pixels. A first-time flyer cannot tell which circle is the main route, and glass outlines have no mass. Compare the fat Clouds 2 objects. Fix: one thick ring per station (3-block-thick frame of a solid glowing block, e.g. sea lantern / froglight, one colour for "route"), the orange/red variants moved 12-15 blocks off-line as small optional rings. Effort: 1-2 days scripted on the imported block file (a ring-replace pass plus re-export of `blocks.mcmi.gz`; the maps are third-party data so edit in a local copy).
2. **Nothing enforces the route.** No `course:` block, rings optional, a straight chord from start to goal saves ~20% length (chord 875 vs path ~1,150). Forest trunks and terrain stop most shortcuts but it is not a corridor. Fix: add the `course:` section (the repo builder `_candidates/tools/racecourse.py` already writes it for Ribcage) and the swept-plane gate test from `_candidates/RACE_FEATURES.md`.
3. **Trunks on the line and no safety net.** `pov_r4` and `pov_r2`: a giant trunk fills half the view between stations; `crash-kills` is off for imported maps, void is at y -36 and the forest floor is at y 20-30, so a mistake lands you in a mushroom forest with no way back except the next checkpoint (4 in total, each 150-300 blocks apart). That is the owner's "once you lose the trail you're cooked". Fix: the shared rocket floor/air respawn, and checkpoints at every second station.
4. **Climb-heavy rhythm.** Several stations are higher than the last (+18 to +24) so rockets are mandatory at five points; run dry and you cannot reach the next ring (my sim stalls at 0 rockets). Acceptable with the rocket floor; without it North Arc is much harsher than Ribcage.
5. **Start**: the barrier is a glass box on a strip; yaw -120 looks at the first ring cluster but a trunk and ridge fill the right half of the view (`pov_start`). Rotate the strip or clear one trunk; verify in game.
6. **Finish** is the old chicken/hay row on moss at y 43, no arch. Replace with a finish ring.

---

## 3. Hylur: Ribcage

Images: `hylur_ribcage_top.png`, `hylur_ribcage_pov_start.png` (start view blocked by a trunk), `hylur_ribcage_pov_r2.png` (ring 2 to ring 3: the station sits in a gap between two giant trunks and its three outlines overlap into one tangle, the same ring problem as North Arc).

- Rings "53-66 of 82", 13 medium stations: (130,95,90), (142,104,178), (160,110,244), (178,117,324), (150,105,375), (92,86,458), (50,65,542), (15,45,612), (-6,27,675), (-65,21,746), (-78,28,819), (-95,35,878), goal (-197, 2, 892..914). Gaps 58-101 blocks, even rhythm: four climbs of +6 to +9 early (rings 2-5), then a steady descent of -12 to -21 per station (glide ratio 3.7-5.3, flyable with some dive), then two small climbs.
- 6 rockets up front, 4 refills (rings 3, 6, 9, 12), 4 checkpoints (rings 4, 7, 10, 13), 2 pendulums. My sim: ~48 s, ~8 rockets.
- It is the better of the two: smaller gaps, a smooth rhythm, and the landscape descends towards the end so rocket-starved players still get through. The problems are the same as North Arc: thin overlapping rings, no `course:` enforcement, no air respawn, a floor-level finish (goal row at y 2, void -36) right below where the last ring sits at y 35, 100 blocks east of the last ring: add a clear arch.
- Verdict: fix in this order: ring pass, course enforcement, finish ring, checkpoints.

---

## 4. Should Race be its own game, and can Kite reach the Clouds 2 bar?

**Short answer: do not scrap Kite Festival. Scrap the idea only if the owner will not fund the engine work, and then fold Kite into Ace Race rather than lose the map.**

Why Kite is worth keeping: the hard, expensive part (a sealed 1,430-block canyon with validated gates, validated lines, glide model, 21 movers, refills and bonus openings, and a generator that writes it in 0.4 s) is done and passes its own validator. The things that make it feel worse than Clouds 2 are mostly cheap: presentation (K1, K6), TGTTOS leftovers (K2, K3, K9) and three shared engine features that all elytra maps need.

**What it takes to bring Kite to the Clouds 2 bar (about 8-10 agent-days):**
1. Readability pass (K1, K5, K6): plain walls, lower crest so the sky is visible, one lime default opening per gate in a fixed position, a tall landmark pillar. 3-4 days, generator only.
2. Finish and cleanup (K2, K3, K9): 1 day.
3. Shared engine (K4, from `RACE_FEATURES.md`): rocket floor + empty-timer refill, air respawn with speed, checkpoints every ~170 blocks (8-9), a next-gate HUD line, optional ordered gate test for the Hylur maps. 2-3 days. These are also needed for Frozen Canal and the Hylur maps (the boat maps need the shared ordered-checkpoint/off-lane items from `AUDIT.md`).
4. One real playtest with 8+ players afterwards: crash threshold, slit/finish at speed, rubber-banding at 40 b/s.

**Race as a separate game:** worth it only if there are about 6 maps. Today: Kite Festival (fixable), Frozen Canal (5.5/10 per `AUDIT.md`, climb being removed), two Hylur maps (licence-gated), two imported boat maps (3.5/10, no obstacles). With 4 rounds per game you need at least 5-6 acceptable maps or the same one comes up in every event. I would do: 1 (Kite) -> engine items -> Frozen Canal -> Ribcage (if licence OK) -> then decide. If Hylur is licence-blocked and the boat maps stay at 3.5, Race has two real maps, which is not a game. In that case move Kite Festival into Ace Race (it already has ordered waypoints, checkpoint pads, boost rings with a 2 s cooldown, and a per-player respawn; a one-lap Kite route is the elytra map Ace Race lacks) and delete the Race plugin.

**Decision for the owner:** (a) is the Hylur licence "private use" a blocker for your events? (b) will you fund the shared engine work (about 3 days)? If both yes, keep Race and fix Kite first; if (a) is a blocker, it is Kite + Frozen Canal only, and I would fold both into Ace Race/TGTTOS rather than run a 2-map game.

## 5. Caveats
- Nothing was played in game. Crash behaviour, slit width at speed and the 40-racer start are untested.
- Hylur ring centres come from the maps' own `bonus` boxes (medium ring) and orange-glass clusters; the easy (mint) ring positions were not extracted. Ring "5", "12" and "15" have no medium box.
- The Hylur flight sim is a rough pilot without collision; use it only for "needs rockets at the climbs" and the ~50 s order of magnitude. The Kite numbers come from the repo's own validator output dated 2026-11-24 (the validator text and the README disagree on a few details, e.g. 25 vs 27 gates, 21 vs 6 movers; the validator text is the newer).
- Only some of my rider's-eye renders of Kite were usable (cameras close to a gate plane are meaningless); I kept the ones I looked at and trust.
