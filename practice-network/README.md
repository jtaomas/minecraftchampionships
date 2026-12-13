# MCC Network (live on this PC)

The live network runs from `C:\Users\duoka\mcnetwork` on the hosting PC. A copy of the scripts, configs and plugin
sources is backed up to the GitHub repo under `practice-network/` by `tools\backup-to-github.ps1` (no secrets, jars or worlds).

## Layout
| Folder | What | Port |
|---|---|---|
| `sss\` | SleepingServerStarter: holds port 24454 while asleep, starts the proxy when someone joins | 24454 (public) |
| `proxy\` | Velocity 4.3.2 (accepts clients 1.7.2-26.4) + NetCore plugin | 24454 (public) |
| `hub\` | Paper 1.21.1: glass box, compass server menu (NetHub), ViaVersion | 127.0.0.1:25601 |
| `practice\` | Paper 1.21.1: MCC practice (PracticeCore + modes), ViaVersion | 127.0.0.1:25602 |
| `smp\` | Paper 26.3: survival, HuskHomes (/tpa), whitelist, 26.3 clients only, no ViaVersion | 127.0.0.1:25603 |
| MCC tournament | `Desktop\mcc\minecraftchampionships` (its own folder; started by hand) | 127.0.0.1:25604, pack 25581 (public) |
| `mcmonday\` | Paper 1.21.1: MC Monday (core MM games + Find the Button, open play), ViaVersion | 127.0.0.1:25605 |

Router: forward 24454 and 25581 to this PC. Keep the router's DoS protection off.

## Running it
- Double-click `START NETWORK.bat` and leave the window open. The first join wakes the network (that player is told to
  rejoin in ~20 s). Hub, practice, SMP and MC Monday each stop after 15 min empty; the proxy stops after 15 min with nobody online.
- Never start servers from a Claude session: they die when the Claude app updates or restarts.
- MCC tournament: start `start-mcm-server.bat` in its folder; it is closed to non-admins until an admin runs `/mcc open`
  (`/mcc close` after). Admins: `proxy\plugins\netcore\netcore.properties` (`admins=`).

## Plugins written for this network (sources in `src\`)
- `netcore` (Velocity): hub on join (login waits while the hub boots), on-demand start of hub/practice/smp/mcmonday, MCC lock,
  `only-version.smp=MINECRAFT_26_3`, `/hub`, idle proxy shutdown.
- `nethub` (hub): glass box, compass menu with Online / Asleep / Closed status.
- `netagent` (hub, practice, smp, mcmonday): stop after 15 min empty; removes the MCC resource pack on arrival.
- `practicecore` (practice): practice lobby, menu, mode registry for drills.
Build a Paper plugin: `tools\build-paper-plugin.ps1 -Name <src folder> -Dest <server folder>[,...]`.

## MCC Practice (practice\)
- Own copy of the MCC core + 13 games (from main, see `mcc-src\BASE_COMMIT.txt`), patched in `mcc-src\` behind
  `practice.enabled` (the tournament server never gets these builds). Changes vs main: `practice-network/mcc-practice.patch` on GitHub.
- Build: `tools\build-mcc-core.ps1 -Dest C:\Users\duoka\mcnetwork\practice`, `tools\build-mcc-game.ps1 -Game <Game> -Dest ...`
  (both refuse to deploy into the tournament folder).
- Compass -> game -> rounds/maps -> 30 s join window (`/practice join|leave|cancel|stop`). Round ranges: core config `practice.rounds`.
- Results, ELO, website team import, championships are off in practice\plugins\MinecraftMondayCore\config.yml.
- Race is hidden until the owner supplies practice maps. Free play (Race, Parkour Warrior, Ace Race, Dropper) is not built yet.
- Parkour Warrior maps: MCC 6 (`mcc6_full`) and MCC 28 (`mcc28_full`, pool in `practice\plugins\McmParkourWarrior\config.yml`).
  Install or update the map files on the hosting PC with `tools\install-pw-maps.ps1` (copies them from the tournament repo).
- Fixes from main that need a practice rebuild come as patches in `patches\` with a script: `tools\update-practice-hitw.ps1`
  (Hole in the Wall shuffle bag, main f071c091). Run after a pull while practice is asleep.
- The practice resource pack is served on port 25582 (needs a router forward); without it practice plays without the MCC pack.

## MC Monday (mcmonday\)
- Same practice core build (`tools\build-mcc-core.ps1 -Dest C:\Users\duoka\mcnetwork\mcmonday`) + McmFindTheButton, Multiverse,
  OldCombatMechanics, TAB, ViaVersion/ViaBackwards, netagent. Worlds: world (MM lobby), sg/sg4/parkour/dropper/tntrun/spleef/pvp/
  oneshot/survival_world, mcc_findthebutton (from the tournament repo's main). No MCC game plugins, no MCC hub, no resource pack.
- Core config `mcmonday.open-play: true`: any non-staff player starts an MM game from the lobby compass when none is running
  (built-ins take everyone online). Results, ELO, team import, event multiplier are off. Compass slot 22 in the hub, `/server mcmonday`.

## Secrets
`proxy\forwarding.secret` and the `secret:` in each `config\paper-global.yml` (and the MCC server's) must match. They are
never committed; the backup redacts them.
