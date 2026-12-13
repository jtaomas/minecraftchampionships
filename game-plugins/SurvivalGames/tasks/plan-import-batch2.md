# Implementation Plan: Survival Games map import, batch 2 (5 maps)

Source guidelines: `MAP_SPEC.md` (sections 1.3 fit rules, 3 chests, 4 centre, 5 pads, 9 technical, 10 checklist and workflow), `candidate_maps/OWNER_REVIEW.md`, and the batch-1 pipeline in `built_maps/README.md` and `map_build/`.
Task list: `tasks/todo-import-batch2.md` (next to this file). The repo-root `tasks/plan.md` / `tasks/todo.md` belong to the practice network and are left alone.

## Overview

Import five of the owner's downloaded SG maps the same way Balrog, Imaginaerum and Winter Wonderland were imported, so each can be played in `hungergames`:

| # | Map | Owner verdict (2026-11-29) | View world | Expected fit |
|---|---|---|---|---|
| 1 | The Eye of Horus | Good, likely. Large, gateway walls may get camped, unknown ender chests at the top | `sgview_eye_of_horus` | crop or as is |
| 2 | Section Six | Keep in mind. Old HG style, slightly too big | `sgview_section_six` | light crop |
| 3 | SG4 Revamped | Keep in mind. Good size, OG | `sgview_sg4_revamped` | as is |
| 4 | Destiny's Shiv | Keep in mind. Very large but OK for 40 | `sgview_destinys_shiv` | crop |
| 5 | Survival Games 7 | Maybe, crop. Open island, too large | `sgview_survival_games_7` | crop + compress |

Each map ends up as `built_maps/<id>/` (region, level.dat, `map.yml` schema 2) and a copy in `plugins/McmSurvivalGames/worlds/<id>/`, the same shape as batch 1. The plugin needs no code change: it already reads fixed pads, chest tiers (centre/good/normal), `crate_sites`, `anvils`, `enchanting_tables` and per-map border settings.

## Architecture decisions

- **Reuse the batch-1 pipeline.** One `map_build/build_<id>.py` per map, built on the shared `mcaworld`, `clean`, `nav`, `chests`, `centre`, `anvils` and `render` modules, run as `python -E build_<id>.py <scratch> <out> <chest_specs>` from a scratch copy of the view world. Never edit `sgview_*` or the zips in place.
- **Survey first, then build.** Each map gets a `candidate_maps/chest_specs/<id>/` survey (REPORT.md, chests.csv/json, top-down renders), like batch 1. The owner sees the renders and agrees the border window and centre before any build script is written. This follows the "reference images before building" rule: whoever builds works from the renders, not a text brief.
- **Fit rules from MAP_SPEC 1.3, with the owner's preferences on top.** The target is 256 across. Batch 1 accepted 312-408 starting borders, because the live game uses one continuous border shrink. Crop from the centre so the playable area is only the built and decorated part (owner rule). Never scale.
- **Pads like batch 1, not the spec's radius 40.** Ten fixed 5x5 pads in a ring around the cornucopia, at a radius the ground allows (Balrog uses 17). This matches MCC and the maps already live.
- **Keep the map's own cornucopia** where it has one. Keep 12 centre chests. Add or drop chests to meet the C-checks: about 140-220 in total, every walkable spot within 30 blocks of a chest, about 8-10 % good tier, none within 10 of a pad.
- **Strip, don't keep.** Command blocks, redstone, hoppers, dispensers, spawners, ender chests, portals, mobs, signs with click events (MAP_SPEC 9.2). Ender chests on Eye of Horus are stripped unless the owner wants them as good chests.
- **Not in rotation automatically.** `round-maps` picks the first N installed maps in list order, so new maps only play when the owner lists them. Each map is tested by putting it first in `round-maps` on the test server, then restoring the list.
- **No agents fan out.** Subagents, if used, run on Sonnet and get the renders and paths. The owner asked that this chat do its own work, so default to doing it here.

## Task list

### Phase 1: Survey (all five; read-only on the view worlds)
- [x] Task 1: Survey script and survey of Eye of Horus (proves the survey flow on one map)
- [x] Task 2: Survey of Section Six, SG4 Revamped, Destiny's Shiv and Survival Games 7

### Checkpoint A: owner review
- [ ] The owner has seen the five top-down renders with the proposed border, centre and pad ring, and agreed or moved each window
- [ ] Any map the owner drops is struck from the rest of this plan

### Phase 2: Build (one vertical slice per map: build script, then built map, then validation report)
- [ ] Task 3: Build SG4 Revamped (smallest change; proves the batch-2 build path)
- [ ] Task 4: Build Eye of Horus
- [ ] Task 5: Build Section Six

### Checkpoint B
- [ ] Three maps pass the checklist script, renders look right, staged in `plugins/McmSurvivalGames/worlds/`
- [ ] Solo `/mcm fast` round on each map on the test server: pads, chest scan, crates, border, no errors in the log

### Phase 3: Build the two cropped maps
- [ ] Task 6: Build Destiny's Shiv (crop)
- [ ] Task 7: Build Survival Games 7 (crop + compress)

### Phase 4: Wrap-up
- [ ] Task 8: Docs, credits, commit

### Checkpoint C: complete
- [ ] All kept maps built, validated, staged and solo-tested
- [ ] `built_maps/README.md` table updated; owner decides which go into `round-maps`

## Risks and mitigations

| Risk | Impact | Mitigation |
|---|---|---|
| A map is mostly indoor or too sparse once cropped to ~256 | Med | Survey reports the walkable share and a loot-gap map first; the owner can drop it at Checkpoint A |
| Old (2013-15) maps carry legacy blocks or broken conversion | Med | View worlds are already upgraded to 1.21.1; compare the non-air count against the source window (A11) |
| Eye of Horus gateway walls make camping chokepoints | Med | The survey marks every crossing; add one or two extra openings only if the owner agrees |
| Survival Games 7 "compress" means moving builds closer | High | Never scale. Only crop, and move whole structures only with owner approval (structure copy, not resampling) |
| Region files are large (Section Six is 14 MB) | Low | Trim regions outside border + 24-block skirt (budget <= 30 MB) |
| Server is off / can't test with 40 players | Med | Solo `/mcm fast` and the checklist script now; a full-lobby test at the next event |

## Open questions for the owner
1. Eye of Horus: keep the dividing walls as they are, or open extra gaps so the gateway can't be camped?
2. Eye of Horus ender chests at the top: strip them, or turn them into good-tier chests?
3. Survival Games 7 "compress": is cropping enough, or do you want whole buildings moved inward? Moving them is much more work and risk.
4. Rotation: after the import, should `round-maps` stay at 3 fixed maps, or should the game pick 3 at random from all installed maps? Random would be a small plugin change, outside this plan.
