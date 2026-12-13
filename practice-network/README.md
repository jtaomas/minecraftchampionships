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

Router: forward 24454 and 25581 to this PC. Keep the router's DoS protection off.

## Running it
- Double-click `START NETWORK.bat` and leave the window open. The first join wakes the network (that player is told to
  rejoin in ~20 s). Hub, practice and SMP each stop after 15 min empty; the proxy stops after 15 min with nobody online.
- Never start servers from a Claude session: they die when the Claude app updates or restarts.
- MCC tournament: start `start-mcm-server.bat` in its folder; it is closed to non-admins until an admin runs `/mcc open`
  (`/mcc close` after). Admins: `proxy\plugins\netcore\netcore.properties` (`admins=`).

## Plugins written for this network (sources in `src\`)
- `netcore` (Velocity): hub on join (login waits while the hub boots), on-demand start of hub/practice/smp, MCC lock,
  `only-version.smp=MINECRAFT_26_3`, `/hub`, idle proxy shutdown.
- `nethub` (hub): glass box, compass menu with Online / Asleep / Closed status.
- `netagent` (hub, practice, smp): stop after 15 min empty; removes the MCC resource pack on arrival.
- `practicecore` (practice): practice lobby, menu, mode registry for drills.
Build a Paper plugin: `tools\build-paper-plugin.ps1 -Name <src folder> -Dest <server folder>[,...]`.

## Secrets
`proxy\forwarding.secret` and the `secret:` in each `config\paper-global.yml` (and the MCC server's) must match. They are
never committed; the backup redacts them.
