# Built Survival Games maps (batch 1: balrog, imaginaerum, winter_wonderland; batch 2: 5 more)

Template folders + `map.yml`, ready to copy to `plugins/McmSurvivalGames/worlds/<id>/` (needs the new McmSurvivalGames jar:
fixed pads, chest tiers incl. `good`, `crate_sites`, `carts`, `border_schedule`). Rebuild with `map_build/build_*.py`
(`python -E build_balrog.py <scratch> <out> <chest_specs>`; sources are copies of `sgview_<id>`).

| map | start border (across) | centre | chests (centre/good/normal) |
|---|---|---|---|
| balrog | 408, closes to 256 by 7:00 (`border_schedule: [[120,300,256]]`), then the global stages | (-66,-623) | 183 (12/19/152) |
| imaginaerum | 312 (whole park + full rail loop) | (1076,515) | 232 (12/23/197) |
| winter_wonderland | 384 (whole basin + west domes) | (-9,-3) | 264 (12/22/230) |
| sg4_revamped | 432 (whole map) | (0,-4) construction-site pit | 298 (12/24/262) |
| eye_of_horus | 416 (whole dome) | (-37,220) beacon plaza; floating pyramid overhead is scenery | 318 (12/38/268), 13 ex-ender chests are good |
| section_six | 416 (cut from ~560) | (0,0) round cornucopia | 222 (12/17/193) |
| destinys_shiv | 416 (cut from ~560) | (-4565,588) cornucopia island; 7 missing chunks filled | 319 (12/21/286) |
| survival_games_7 | 496 (whole sky city) | (-52,-72) round plaza | 208 (12/18/178) |

Owner Map Edit overlay for winter_wonderland (backup in plugins/McmSurvivalGames/mapedits) is 10 blocks (a grass row and one
spruce leaf, relative to the view spawn, y about 3 = buried): not applied. No overlay exists for the other two.
Imaginaerum: powered rails on redstone blocks, carts appear at 5 stations (map.yml `carts`) when a player stands near and are
removed when empty and abandoned.

Batch 2 (2026-12-13): surveys in candidate_maps/chest_specs/<id>/ (map_build/survey.py), builds by build_sg4_revamped.py,
build_eye_of_horus.py and build_batch2.py (section_six, destinys_shiv, survival_games_7), anvils by anvils.py.
Staged in plugins/McmSurvivalGames/worlds/; not in round-maps until the owner lists them. Not tested in game yet.
