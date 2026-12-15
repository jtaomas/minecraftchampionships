# MCC event banner audit (2026-12-16)

The banner from refs `images/88.png` ("WALL SPEED INCREASED!") and `images/89.png` ("PLATFORM SHRINKING!") is now a
shared core API:

- `ctx.banner(players, icon, text)` (and overloads) in `plugin-src/com/mcm/api/McmGameContext.java`, with icon names
  `McmGameContext.BANNER_*`.
- Implementation: `plugin-src/com/mcm/McmBanner.java`. The art is `resourcepack/src/event_banner.py`, font `mcm:banner`.
- Layout: a dark-red rounded icon box with an olive pixel icon, a dark translucent panel, and red pixel text in one
  or two lines (`\n` splits the lines; otherwise the text splits at a balanced space). It shows for 3 s.
- It is drawn in the core's top boss-bar name, so it needs no shader and works on every client from 1.21.1 to 26.3
  that has the pack.
- Without the pack (or on an old core), the banner is a red bold subtitle.
- Every chat line was kept. Sounds were kept.

Icons (all our own pixel art): speed, difficulty, shrink (dashed square + two inward arrows, ref 89), lower, warning,
swords, fire, snow, door, clock, chest, star, skull, bolt, wall, tnt, flag, heart, eye.

Sky Battle's `BorderBanner` (also in SkyBlockle, SurvivalGames and WizardBattle) is now a thin wrapper:
`ctx.banner(shrink | lower, "BORDER SHRINKING!" | "BORDER LOWERING!")` plus the border sound. Its per-row
`mcmsky:sky` boss bar is no longer used.

## Changed

| Game | Event | Before | After |
|---|---|---|---|
| Hole in the Wall | wall difficulty up | red action bar + chat | banner `difficulty` "WALL DIFFICULTY / INCREASED!" + chat |
| Hole in the Wall | wall speed up | red action bar + chat | banner `speed` "WALL SPEED / INCREASED!" + chat |
| Hole in the Wall | platform shrinks | red action bar + chat | banner `shrink` "PLATFORM / SHRINKING!" + chat |
| Hole in the Wall | double / triple walls | title + chat | banner `wall` "DOUBLE / WALLS!", "TRIPLE / WALLS!" + chat |
| Sky Battle (MCC) | border shrinking / closing in | `BorderBanner` boss bar (mcmsky glyphs) | banner `shrink` "BORDER / SHRINKING!" |
| Sky Battle (MCC) | height limit coming down | `BorderBanner` boss bar | banner `lower` "BORDER / LOWERING!" |
| Sky Battle (MCC) | border reached the middle | red subtitle | banner `shrink` "BORDER REACHED / THE MIDDLE!" |
| Sky Battle (MCC) | final fight | red subtitle | banner `swords` "FINAL / FIGHT!" |
| Sky Battle (MCC) | overtime | title | banner `clock` "OVERTIME!" |
| SkyBlockle | PvP on (timed and admin skip) | subtitle | banner `swords` "PVP IS / NOW ON!" |
| SkyBlockle | sudden death | title + LOWERING boss bar | banner `skull` "SUDDEN DEATH! / SKY COMING DOWN" |
| SkyBlockle | border shrinking / closing in | BorderBanner (subtitle without it) | banner `shrink` |
| SkyBlockle | last stand | title | banner `skull` "LAST / STAND!" |
| Wizard Battle | PvP on | subtitle | banner `swords` "PVP IS / NOW ON!" |
| Wizard Battle | last stand (+ border) | title | banner `skull` "LAST STAND! / BORDER SHRINKING" |
| Wizard Battle | border shrinking | BorderBanner | banner `shrink` |
| Survival Games | grace period over | chat only | banner `swords` "GRACE PERIOD / OVER!" + chat |
| Survival Games | border shrinks in 30 s | gold subtitle | banner `warning` "BORDER SHRINKS / IN 30S" |
| Survival Games | border shrinking / final shrink | BorderBanner + FINAL SHRINK title | banner `shrink` "BORDER / SHRINKING!", "FINAL / SHRINK!" |
| Survival Games | height limit with the final shrink | BorderBanner LOWERING | banner `lower` "BORDER / LOWERING!" |
| Survival Games | overtime | title | banner `clock` "OVERTIME!" |
| Survival Games | middle chests refilled | title | banner `chest` "MIDDLE CHESTS / REFILLED!" |
| Survival Games | coin crate incoming / landed | title | banner `star` "COIN CRATE / INCOMING!", "COIN CRATE / LANDED!" |
| Survival Games | last stand | title | banner `heart` "LAST STAND! / HEALTH DRAINING" |
| Survival Games | height limit coming down | title | banner `lower` "HEIGHT LIMIT / COMING DOWN!" |
| Rocket Spleef | elytras break in 5 s | title | banner `warning` "ELYTRAS BREAK / IN 5S!" |
| Rocket Spleef | TNT time | title | banner `tnt` "TNT / TIME!" |
| Meltdown (MCC 15) | room meltdown warning | subtitle | banner `fire` "MELTDOWN / WARNING!" (players in the room) |
| Meltdown (MCC 15) | room melting | chat | banner `fire` "ROOM / MELTING!" + chat |
| Meltdown (MCC 15) | inner ring / core doors open | chat | banner `door` "INNER RING / DOORS OPEN!", "CORE DOORS / OPEN!" + chat |
| Meltdown (MCC 15) | capture crates unlocked | chat | banner `chest` "CAPTURE CRATES / UNLOCKED!" + chat |
| Meltdown (MCC 15) | full meltdown imminent | chat | banner `fire` "FULL MELTDOWN / IMMINENT!" + chat |
| Meltdown (MCC 15) | overtime | chat | banner `clock` "OVERTIME!" + chat |
| Sands of Time (Pyramid) | sand timer started | action bar | banner `clock` "SAND TIMER / STARTED!" |
| Sands of Time (Pyramid) | pyramids seal in 60 / 30 s | chat | banner `door` "PYRAMIDS SEAL / IN 60S!" + chat |
| Dodgebolt | arena about to shrink | chat | banner `shrink` "ARENA / SHRINKING!" + chat |
| Parkour Warrior | overtime | title | banner `clock` "OVERTIME! / ONE FALL ENDS IT" + chat |
| Railroad Rush | gold rush | title + chat | banner `star` "GOLD RUSH! / <N>S IN THE MINE" + chat |
| Build Mart | golden build available | title + chat | banner `star` "GOLDEN BUILD / AVAILABLE!" + chat |

## Kept as they are (not MCC banners)

| Game | Notification | Why kept |
|---|---|---|
| Hole in the Wall | "Wall Type appearing:" title | MCC shows this one as a title |
| All games | round start / round over / game over titles, countdowns | MCC uses titles for these |
| All games | personal titles (you died, eliminated, respawn, THAWED, RUN OVER, checkpoint, coins) | personal, not an event |
| Build Mart | BUILD COMPLETED objective box, personal GOLDEN BUILD! | MCC uses its objective box / a personal title |
| Railroad Rush | Golden Cart Run title | end-of-game reveal, not an event warning |
| Parkour Tag | RUN! / HUNT! role titles | role reveal per player |
| Sands of Time | "Ns until the dungeon seals" (classic map), vault opened by X | personal / team, chat already covers it |
| Sky Battle | Skymart / gold popups | its own HUD |
| Ace Race, Race, TGTTOS, Bingo, Battle Box, Find the Button, Grid Runners, Decision Dome | no timed world events | nothing to convert (Decision Dome has its own dunk show) |
| Meltdown (classic) | FREEZING / FROZEN zone titles | the classic map is not the MCC 15 game; left alone |

## Team row (same pass)

The team row now shows in every game (`hud.team-row-all-games`, default true): own team icon, then each teammate's
skin face (a skull when dead or out), then VS, then the other teams.

- Teams that are out turn grey with a red cross in elimination games (PvP games plus `hud.elim-games`, default
  `hitw, holeinthewall`).
- Games mark players out with `ctx.hudPlayerOut(uuid, out)`. Meltdown MCC 15 does this on freeze and thaw, and Parkour
  Tag when a player is tagged. `hudRoundStart` resets the row; Parkour Tag clears its tagged players itself at each round start.
