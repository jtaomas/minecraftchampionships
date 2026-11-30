# Built Survival Games maps (balrog, imaginaerum, winter_wonderland)

Template folders + `map.yml`, ready to copy to `plugins/McmSurvivalGames/worlds/<id>/` (needs the new McmSurvivalGames jar:
fixed pads, chest tiers incl. `good`, `crate_sites`, `carts`, `border_schedule`). Rebuild with `map_build/build_*.py`
(`python -E build_balrog.py <scratch> <out> <chest_specs>`; sources are copies of `sgview_<id>`).

| map | start border (across) | centre | chests (centre/good/normal) |
|---|---|---|---|
| balrog | 408, closes to 256 by 7:00 (`border_schedule: [[120,300,256]]`), then the global stages | (-66,-623) | 183 (12/19/152) |
| imaginaerum | 312 (whole park + full rail loop) | (1076,515) | 232 (12/23/197) |
| winter_wonderland | 384 (whole basin + west domes) | (-9,-3) | 264 (12/22/230) |

Owner Map Edit overlay for winter_wonderland (backup in plugins/McmSurvivalGames/mapedits) is 10 blocks (a grass row and one
spruce leaf, relative to the view spawn, y about 3 = buried): not applied. No overlay exists for the other two.
Imaginaerum: powered rails on redstone blocks, carts appear at 5 stations (map.yml `carts`) when a player stands near and are
removed when empty and abandoned.
