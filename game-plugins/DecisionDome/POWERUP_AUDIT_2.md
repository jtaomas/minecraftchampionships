# Decision Dome power-up audit 2 (2026-12-16)

Owner: "audit all like the item stuff that's in the decision dome ... I think half the items like don't really work or
function properly". MCC reference (owner screenshot): every use shows a big centre title for everyone,
`<icon> Purple Pandas used Ultra Adhesive` (team in its colour, "used" white, item red), a chat line such as
`Decision Dome: Watch your step, <icon> <player> made a segment all sticky!`, and the effect visible in the world
(the segment covered in green slime).

Sources for "what MCC does": `research/dome/mechanics_vote/README.md` (wiki tables, S1-S10), `research/decision_dome_real/REPORT.md`,
`research/decision_dome_vod/NOTES.md` (exact chat lines: "froze a chicken!", "made a copy of a chicken!", "transmutated a
chicken!", "Lime Llamas got dunked by ...!"). First audit: `POWERUP_AUDIT_2026-12-15.md`.

## What was wrong for every item

1. **No title.** A use was one small chat line, "`<player> used <item> for <team>!`". Nobody saw it happen.
2. **Effects were invisible.** Most effects showed a single burst of 12 particles at the moment of use and nothing after,
   so a sticky segment, a frozen chicken or a hypnotised dome looked the same as a normal one.
3. **Dunks were a puff of smoke.** The pod turned cyan (`setPodState("dunked")`) and that was all.

All three are fixed for every item (see the table). Team names now use the core's icons and names ("Aqua Axolotls",
pack glyph or a coloured square), through the new `DomeText`.

## Every item

| Item | What MCC does | What ours did | Fixed? |
|---|---|---|---|
| Decision Egg | 1 egg, chicken = +1 where it stands at the tally | worked (audit 1) | unchanged |
| Frog Egg | frog, -1 | worked (audit 1) | grant line now has the team icon + name |
| Mega Chicken Egg | +3 | worked | same |
| Mega Frog Egg | -3 | worked | same |
| Spell of Glacia | freeze one mob, rest of the vote | froze for 60 s (rest of the vote) but nothing showed it after the first puff | **fixed**: title + "`<player> froze a chicken!`"; the frozen mob gives off ice/snowflake particles while frozen; glass-break sound |
| Spell of Mitosis | copy one mob | worked | title + "`made a copy of a chicken/frog!`", squish sound |
| Spell of Waxing / Waning | one size larger / smaller | worked (scale only, as in MCC) | title + "`made a chicken bigger/smaller!`", pufferfish sound |
| Spell of Swapping | MCC: **you** swap places with a dial mob | swapped two random mobs; with exactly two mobs it could roll the same mob twice and refund itself | **fixed**: always two different mobs; title + "`swapped two chickens!`". Still swaps two mobs, not the player (needs a player-on-the-dial mechanic; not done) |
| Spell of Sticking (MCC's Ultra Adhesive) | segment sticky, rest of the vote | 10 s; 75 % of steps skipped but the rest could still **walk out** of the segment; one particle burst | **fixed**: lasts the rest of the vote (to the end of the settle), mobs in it **cannot leave it**, the segment is covered in slime particles the whole time, slime sounds; title + "`Watch your step, <player> made a segment all sticky!`" |
| Coin of Fate | 3 uses, 50/50: double your eggs or dunk yourself | 1 use; bad side = cyan pod + puff | **fixed**: 3 flips (the team is told how many are left); good side "`<player> flipped the Coin of Fate: <team>'s eggs were doubled!`"; bad side = the full dunk show below |
| Spellcheck | stop all spells and curses (10 s; ours 6 s, owner 2026-12-04) | worked | title + "`cast Spellcheck: no spells or curses for 6 seconds!`" |
| Swinging Watch | hypnotise all mobs (10 s; ours 5 s, owner 2026-12-04) | worked; one note burst | title + "`hypnotised every chicken!`"; notes float over every mob while it lasts |
| Spell of Levitas *(phase 2)* | levitate a segment's mobs | raised the mobs 1.6 blocks for 8 s but they **kept walking** in mid-air | **fixed**: floating mobs don't walk; end-rod particles over the segment; title + "`made a segment float!`" |
| Spell of Infernus *(phase 2)* | segment on fire, its mobs burn | removed the segment's mobs; one flame burst | flames + smoke on the segment for 3 s; title + "`set a segment on fire!`" |
| Spell of Petrification *(phase 2)* | one mob to stone, rest of the vote | same as Glacia with crit particles | stone particles while petrified; title + "`turned a chicken to stone!`" |
| Spell of Transmutation *(phase 2)* | chicken <-> frog, flips the vote | the vote flipped, but the **mob on the dial stayed a chicken** (or frog): the visual never changed | **fixed**: `ChickenService.sync` swaps the entity when its kind changes (witch particles); title + "`transmutated a chicken!`" |
| Curse of Entrapment *(phase 2)* | cage another team's pod | cage bars for 10 s, but the caged team **could still throw**; when the cage ended during the settle it **reopened the gate after voting closed** | **fixed**: a caged team can't throw until it lifts; the gate only reopens while voting is open; only while voting (kept otherwise); never targets a dunked pod; title + "`<player> trapped <team> in a cage!`". Duration stays 10 s (MCC: rest of the vote) |
| Curse of Freezing *(phase 2)* | freeze a pod, its eggs become Frozen Chicken Eggs | pod can't throw for 10 s; ending during the settle reopened the gate | **fixed** gate; snowflakes on the pod while frozen; only while voting; never a dunked pod; title + "`<player> froze <team>!`". Frozen Chicken Eggs not done |
| Curse of Dunking *(phase 2)* | smash another pod, the team drops into the pit | cyan pod + puff; could hit an already dunked pod | **fixed**: the full dunk show; a dunked pod is never picked again |
| Magic Mirror, Vampirism, Ultra Glacia, Ultra Waxing, Featherweight, Infestation, Jack, Shrinking, Supporting, Amphibia, Dropshot, Invasion, Discombobulation | MCC items | not in this build | not added (out of scope) |

## The dunk show (Coin of Fate's bad side, Curse of Dunking)

- **Pod collapse** (`PodCollapse` plans it from the world, `PodDunks` does it): the floor under the pod spawn, and every
  block above it in the pod's footprint up to its top, crumble top-down one layer every 2 ticks as falling, spinning,
  shrinking block displays; the floor goes last. In the hub towers that is 262 blocks (checked against the real
  `HubRecreation` data for all ten towers).
- **Pool**: before the floor goes, the tower's shaft gets water 6 blocks down, inside its white glass band (25 water
  blocks on a dark prismarine floor; a missing band block on two towers gets a glass plug). The team falls in and is
  visible through the glass. It is above the core's pit rescue line, so the core does not send them to the terrace.
  A dunked player who leaves the pool is put back in it; one who falls lower goes back to the pool, not the pod.
- **Title** for everyone: `<icon> Aqua Axolotls dunked <icon> Orange Ocelots` (self-dunk: `<icon> Orange Ocelots dunked themselves`).
- **Chat**: `[▶] Decision Dome: <icon> Orange Ocelots got dunked by <icon> Aqua Axolotls!`
  (self-dunk: `... flipped the Coin of Fate and got dunked!`).
- **Particles**: explosion, large smoke, squid ink and ash at the pod; three splashes + bubbles at the pool when the team lands.
- **Sounds**: everyone: explosion + anvil, then a big splash; dunked team: the pack's `mcc.team_eliminated` (wither
  break without the pack) and a beacon power-down.
- **Rules kept**: remaining power-ups stripped; the team's eggs are taken (they can't throw anyway); no egg is handed
  back to them later by the roster sync; eggs already in the air still land.
- **Restore**: every changed block's exact state is saved before the dunk (memory and `dunked-pods.yml`). At the end of the
  vote (normal end, skip, cancel, error, plugin disable) the pods come back exactly, before the venue repaints its pod
  states, and the dunked team is put back on its floor. After a crash the file is replayed on the next enable or the next vote.

## Paths that dunk a pod

| Path | Code | Covered |
|---|---|---|
| Coin of Fate, bad side (self-dunk) | `PowerUpService.apply("coin_of_fate")` -> `dunk(pod, pod, player)` | yes |
| Curse of Dunking (another team) | `PowerUpService.apply("dunking")` -> `dunk(target, pod, player)` | yes (phase 2, off by default) |
| A team dunking another by egg or vote | **does not exist** in this build (no Dunk egg / bow) | n/a |
| Same pod twice | `dunk()` returns early; `PodDunks.collapse` keeps the first originals; curses skip dunked pods; a dunked team can't use power-ups | yes |

## Tests

- `PodCollapseTest` (new, 30): tower model from the recreation's measured layers; floor, 7x7 footprint, top, every block
  above the floor, top-down order, pool in the glass band, enclosure, floor under the water, a hole plugged, neighbour pod
  untouched, apply-then-restore puts every block back, min pool height respected, a pod on solid ground, no floor, same plan twice.
- `PowerUpEngineTest` (new, 9): sticky segment holds its mobs for 30 s and lets them go after; floating mobs don't walk;
  transmutation flips the sign both ways; Coin of Fate has three uses.
- Existing: `DomeVisualsTest` 48 passed, `VoteEngineTest` 106 passed.
- Scratch check against the real `HubRecreation` block data (all ten towers): floor y64, 7x7, top y77, 262/260 blocks,
  pool y58 with 25 water each.

## Not verified in game

Titles, chat icons, particles, sounds, the collapse animation, the fall into the pool, the pool hold and the restore were
not run on a server (no server was started). Check with `/dome test hub` and phase 2 on (or a Coin of Fate until it lands
on the bad side): the hub has hand patches on top of the recreation that the offline check does not see.
