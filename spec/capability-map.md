# Capability Map: MCC Practice Network — V1 (approved 2026-12-13)

A permanent network hosted on a friend's PC, separate from the tournament server. Anyone with the IP can join, land
in a hub, and pick **MCC Practice** or **SMP**. The game code stays in this repo on `main`; the core gets a
`mode: practice` switch, so game fixes reach both servers.

## Decisions so far (owner, 2026-12-13)

| Question | Decision |
|---|---|
| Where the code lives | Same repo, `main`. Core config `mode: tournament` (default, today's behaviour) or `mode: practice`. Network setup in `practice-network/`. |
| Network shape | Velocity proxy, with one Paper server each for the hub, MCC Practice and SMP |
| Host PC | 32 GB+ RAM |
| V1 scope | Hub + MCC Practice + SMP |
| Access | Public (anyone with the IP) |
| Stats | Practice stats only (personal bests and practice leaderboards), never tournament ELO or results |
| Game start | Still open. Must work with **1 player**. |

## Modules

| Module id | Responsibility | Depends on |
|---|---|---|
| `network` | Velocity proxy, server list, online-mode auth and forwarding secret, start/stop scripts for the friend's PC, update script (pull repo, copy jars, restart) | — |
| `hub` | The old **Minecraft Monday lobby** (world `world`, owner 2026-12-13) on its own server: server-picker compass (MCC Practice, SMP), no building or damage, sends players across the proxy | `network` |
| `practice-mode` | Core `mode: practice`: no Decision Dome, championship, results site or ELO; game menu/queues; games run with 1+ players; leave-game command back to the practice lobby | `network` |
| `practice-stats` | Personal bests and practice leaderboards (e.g. fastest Ace Race lap, HITW wins), stored on the practice server only | `practice-mode` |
| `smp` | **Vanilla** survival world for now (owner 2026-12-13: plugins and mods decided later), only `/hub` added | `network` |

Build order: `network` → `hub`, `practice-mode`, `smp` (in parallel) → `practice-stats`

## Assumptions (correct any of these)

1. Java Edition only; no Bedrock/Geyser.
2. Paper on the same Minecraft version as the tournament server, so the same game jars work unchanged.
3. Your friend forwards one port (the proxy's 25565) on his router; the backend servers stay local-only.
4. Because it's public: online-mode (real Mojang accounts), a ban/mute plugin, and SMP land claims. No staff team, so you and your friend are the moderators.
5. The tournament server and the practice network never share a database, teams file or results folder.
6. Nightly SMP world backups on the friend's PC.

## Out of Scope (Deferred to V2)

- Minigames server: our own Pillars-style game and our own letter-block game (owner wants them, after V1)
- Parties / private games, if queues cover V1
- Linking practice stats to the website
- Bedrock players

## Open Questions

1. Game start in MCC Practice: queues (start when enough players join, 1 player allowed), a pick-and-play menu, or both?
2. Which MCC games are in practice? All 12, or only ones that work well with few players (Dodgebolt and Battle Box need two teams)?
3. Team games with 1–3 players: random solo teams, or a fixed "practice team" per player?
4. ~~SMP rules~~ Decided: vanilla for now, plugins later.
5. Who gets admin on the practice network: you and your friend only?
