# Tasks: SG map import, batch 2

Plan: `plan-import-batch2.md`. Guidelines: `../MAP_SPEC.md` (checklist 10.1), batch-1 pipeline `../map_build/`, `../built_maps/README.md`.
Rules for every task: work on scratch copies only (never edit `sgview_*` or the zips); no commit of world region files from playtests; ask before restarting the server if players are online.

---

## Task 1: Survey script and survey of Eye of Horus

**Description:** Write a reusable survey (based on the batch-1 survey outputs) that loads a view world and reports: full extent, walkable area from a chosen start point, existing chests (with barrels/trapped/ender), candidate centre, proposed square border window, pad ring fit, the list of blocks to strip, and top-down renders with the border, centre, pads and chests drawn on. Run it on `sgview_eye_of_horus`.

**Acceptance criteria:**
- [x] `candidate_maps/chest_specs/eye_of_horus/` has REPORT.md, chests.csv, chests.json, topdown_plain.png and topdown_chests.png, the same layout as `chest_specs/balrog/`
- [x] REPORT.md states the size, proposed border (across + centre), walkable share inside it, chest plan (centre/good/normal), pad radius, strip list, the gateway/wall crossings and the ender chests
- [x] Every reachable floor cell inside the proposed border is within 30 blocks of a planned chest

**Verification:**
- [x] Script runs: `python -E map_build/survey.py <scratch>/src/eye_of_horus candidate_maps/chest_specs/eye_of_horus`
- [x] Manual check: open the renders; the border hugs the built part, and the pads sit on open ground around the centre

**Dependencies:** None
**Files likely touched:** `map_build/survey.py` (new), `candidate_maps/chest_specs/eye_of_horus/*`
**Estimated scope:** M

## Task 2: Survey the other four maps

**Description:** Run the survey on `sgview_section_six`, `sgview_sg4_revamped`, `sgview_destinys_shiv` and `sgview_survival_games_7`. For the two oversized maps (Destiny's Shiv, SG7), propose a crop window and list what falls outside it.

**Acceptance criteria:**
- [x] Four `chest_specs/<id>/` folders with the same files as Task 1
- [x] Each REPORT.md applies MAP_SPEC 1.3 (accept / crop / reject) and names its window
- [x] A one-page summary (`chest_specs/BATCH2_SUMMARY.md`) with all five renders side by side, for the owner

**Verification:**
- [x] All four runs finish without errors
- [x] Manual check: renders reviewed; no window cuts a building in half without saying so

**Dependencies:** Task 1
**Files likely touched:** `candidate_maps/chest_specs/{section_six,sg4_revamped,destinys_shiv,survival_games_7}/*`, `candidate_maps/chest_specs/BATCH2_SUMMARY.md`
**Estimated scope:** M

## Checkpoint A: owner review
- [x] Owner agreed or moved each border window and centre (2026-12-13: Section Six + Destiny's Shiv 416, SG7 and SG4 whole map, Eye 416)
- [x] Owner answered the plan's open questions 1-3 (no crop for SG7 and no moving buildings; Eye ender chests -> good; Eye hedge walls kept; SG4 cornucopia = construction site)
- [x] Dropped maps struck from Tasks 3-7 (none dropped)

---

## Task 3: Build SG4 Revamped

**Description:** `map_build/build_sg4_revamped.py`, modelled on `build_ww.py`: clean (MAP_SPEC 9.2), crop to the agreed window plus a 24-block skirt, place the 12 centre chests and 10 fixed pads, place the planned chests with tiers, crate sites, anvils and enchanting tables (`anvils.py`), write `map.yml` schema 2 with credit, and render the final top-down.

**Acceptance criteria:**
- [x] `built_maps/sg4_revamped/` holds region/, level.dat and map.yml; no banned blocks, mobs or ender chests are left
- [ ] Checklist (MAP_SPEC 10.1, A + C + D groups as batch 1 applied them) passes, or each exception is written in the report
- [x] `built_maps/_renders/sg4_revamped_final.png` and `_chests.png`

**Verification:**
- [x] `python -E map_build/build_sg4_revamped.py <scratch> built_maps/sg4_revamped candidate_maps/chest_specs` finishes
- [x] Copied to `plugins/McmSurvivalGames/worlds/sg4_revamped/` (2026-12-13); plugin load not checked yet (server off)
- [ ] Manual check: a solo `/mcm fast` round with sg4_revamped first in `round-maps` (pads, chests fill, crates land, border shrinks to the Last Stand)

**Dependencies:** Checkpoint A
**Files likely touched:** `map_build/build_sg4_revamped.py`, `built_maps/sg4_revamped/*`, `built_maps/_renders/*`
**Estimated scope:** M

## Task 4: Build Eye of Horus

**Description:** As Task 3 for Eye of Horus, plus the owner's answers on the gateway walls (extra openings or not) and the ender chests.

**Acceptance criteria:**
- [x] Same as Task 3 for `eye_of_horus`
- [x] Wall crossings match the owner's decision; the 39 ender chests are replaced by good-tier chests (owner 2026-12-13)

**Verification:** same as Task 3
**Dependencies:** Checkpoint A, Task 3
**Files likely touched:** `map_build/build_eye_of_horus.py`, `built_maps/eye_of_horus/*`, `built_maps/_renders/*`
**Estimated scope:** M

## Task 5: Build Section Six

**Description:** As Task 3 for Section Six, with the light crop agreed at Checkpoint A, and its regions trimmed to stay within the 30 MB budget.

**Acceptance criteria:**
- [x] Same as Task 3 for `section_six`
- [x] Region data <= 30 MB

**Verification:** same as Task 3
**Dependencies:** Checkpoint A, Task 3
**Files likely touched:** `map_build/build_section_six.py`, `built_maps/section_six/*`, `built_maps/_renders/*`
**Estimated scope:** M

## Checkpoint B
- [ ] Tasks 3-5 maps are staged and each passed a solo round with no errors in the server log
- [ ] Owner has looked at the three final renders (and in game if they want)

---

## Task 6: Build Destiny's Shiv (crop)

**Description:** As Task 3, cropping to the agreed window. Everything outside the border is cut back to a 24-block scenery skirt.

**Acceptance criteria:**
- [x] Same as Task 3 for `destinys_shiv`
- [x] Border edges cross open ground, not the middle of buildings (B8 >= 70 %)

**Verification:** same as Task 3
**Dependencies:** Checkpoint B
**Files likely touched:** `map_build/build_destinys_shiv.py`, `built_maps/destinys_shiv/*`, `built_maps/_renders/*`
**Estimated scope:** M

## Task 7: Build Survival Games 7 (crop + compress)

**Description:** As Task 6. Move structures inward only if the owner approved it at Checkpoint A, by copying whole structures (never scaling).

**Acceptance criteria:**
- [x] Same as Task 6 for `survival_games_7`
- [x] Any moved structure is listed in the report with its old and new position

**Verification:** same as Task 3
**Dependencies:** Checkpoint B
**Files likely touched:** `map_build/build_survival_games_7.py`, `built_maps/survival_games_7/*`, `built_maps/_renders/*`
**Estimated scope:** M

## Task 8: Docs, credits, commit

**Description:** Add the kept maps to the `built_maps/README.md` table (start border, centre, chest counts), credit each original author in `map.yml` and the README, and commit only the build scripts, chest_specs, built_maps and docs. Leave `round-maps` as is unless the owner says which maps to list.

**Acceptance criteria:**
- [ ] README table and credits updated
- [ ] Commit has specific paths only: no `plugins/update`, no playtest world files, no `sgview_*`

**Verification:**
- [ ] `git status` is clean for the committed paths; `git show --stat` lists only the intended files

**Dependencies:** Tasks 3-7
**Files likely touched:** `built_maps/README.md`, `candidate_maps/README.md`
**Estimated scope:** S

## Checkpoint C: complete
- [ ] Every kept map is built, validated, staged and solo-tested
- [ ] Owner picks which maps go into `round-maps`


## Status 2026-12-13
All five built and staged in plugins/McmSurvivalGames/worlds/ (server off, so no in-game test yet = Checkpoint B open). Task 8 (commit) not done.
