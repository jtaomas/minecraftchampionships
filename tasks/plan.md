# Implementation Plan: MCC Practice Network — V1

Source spec: `spec/capability-map.md` (approved 2026-12-13). Tasks: `tasks/todo.md`.

## Overview

A Velocity proxy on the friend's PC fronts three Paper 1.21.1 servers:
- **hub**: the old Minecraft Monday lobby, world `world`;
- **mcc**: MCC Practice, the same core and game jars as the tournament, with `mode: practice`;
- **smp**: a vanilla survival world.

Players join the proxy, land in the hub, and use a compass to pick MCC Practice or SMP. `/hub` returns them from anywhere.
Everything is built from this repo on `main`; the tournament server keeps `mode: tournament` and behaves exactly as today.

## Architecture Decisions

- **One small new Paper plugin, `NetworkLink`, on all three servers** instead of a Velocity plugin. It sends players
  between servers through the `BungeeCord` plugin-message channel, which Velocity supports by default. It provides
  `/hub`, `/mcc` and `/smp`, the hub compass picker, and hub protection (no building, no damage, no hunger). It only needs the
  Paper API we already build against offline; a Velocity plugin would need a new dependency we can't fetch offline.
- **Practice mode is a config switch in the core** (`mode: practice`, default `tournament`). There's no branch or fork:
  game fixes reach both servers.
- **Worlds are not committed twice.** `practice-network/setup.ps1` copies `world` (hub) and the `mcc_*` game worlds from
  the repo root into the friend's server folders. Only configs, scripts and docs live in `practice-network/`.
- **The forwarding secret is never committed.** `setup.ps1` generates it on the friend's PC; `practice-network/.gitignore` covers it.
- **Ports:** proxy 25565 (the only forwarded port); hub 30066, mcc 30067, smp 30068, bound to 127.0.0.1. These don't clash with
  the tournament server's 25580, so the whole network can also be tested on this PC.
- **Backends run `online-mode=false` behind modern forwarding.** Auth happens at the proxy (`online-mode = true` in Velocity).
- **The MCC Practice server's own lobby is the MCC hub island** (`mcc_lobby`), as on the tournament server. The network
  hub is the Minecraft Monday lobby.

## Task List

### Phase 1: Network foundation (riskiest first)
- [ ] Task 1: NetworkLink plugin, `/hub` `/mcc` `/smp` switching
- [ ] Task 2: `practice-network/` skeleton (Velocity config, three server folders, start scripts, setup script)
- [ ] Task 3: Local end-to-end run on this PC

### Checkpoint A
- [ ] Join the proxy, land in the hub world, `/mcc` and `/smp` and `/hub` move you, the tournament server on 25580 is untouched. Owner review.

### Phase 2: Hub and SMP
- [ ] Task 4: Hub = Minecraft Monday lobby, with the compass picker and protection
- [ ] Task 5: SMP vanilla world with `/hub`

### Phase 3: MCC Practice mode
- [ ] Task 6: Core `mode: practice` switch (championship machinery off)
- [ ] Task 7: Auto teams for practice
- [ ] Task 8: Anyone can start a game; starts with 1+ players
- [ ] Task 9: One-player audit of every MCC game
- [ ] Task 10: Fixes from the audit (one sub-task per broken game)

### Checkpoint B
- [ ] One player alone can play every practice-listed game start to finish; two players on different teams too. The tournament server with `mode: tournament` is unchanged (championship start, Decision Dome, results). Owner review.

### Phase 4: Practice stats
- [ ] Task 11: Personal bests and `/stats`
- [ ] Task 12: Practice leaderboards in the MCC practice lobby

### Phase 5: Hand-over
- [ ] Task 13: Friend's PC guide: install, update, autostart, nightly SMP backup

### Checkpoint C
- [ ] Fresh install on a clean folder from the guide alone works. Owner approves hand-over.

## Risks and Mitigations

| Risk | Impact | Mitigation |
|---|---|---|
| Games assume 2+ players or 2+ teams and end instantly or never start | High | Task 9 audits all 12 first; Battle Box already has a practice dummy; games that truly need two teams can be hidden in practice |
| Core code paths for championships run in practice and write results or lock teams | High | `mode: practice` guards at one place each (championship start, results writer, Decision Dome, team lock); Checkpoint B re-tests tournament mode |
| Public server, no network-wide bans | Medium | V1 uses vanilla `/ban` per server plus the hub as the only entry; a proper ban plugin goes in when SMP plugins are picked |
| Paper/Velocity downloads fail on the friend's PC | Low | `start-all.bat` uses the official PaperMC API with a pinned version and prints a manual download link if it fails |
| Friend's PC sleeps or reboots | Medium | Task 13: autostart on login and disable sleep; SMP backups |
| Hub world copy includes core-generated lobby builds that need core logic (lobby parkour items) | Low | Task 4 checks what still works with only NetworkLink; parkour can follow later |

## Parallelization

After Checkpoint A, Phase 2 (hub, SMP) and Phase 3 (core practice mode) touch different files and can run at the same time.
Phase 4 needs Phase 3. Phase 5 is last.

## Owner answers (2026-12-13)

1. Game start: agreed. Pick a game, a 30-second join window, and it starts with whoever joined (1 is fine).
2. Battle Box and Dodgebolt stay listed. Picking one with only one team present says "Requires 2 teams to start".
3. Teams: players choose their own (free team picker in the practice lobby, switching allowed between games). No auto-assign
   beyond giving a teamless player a free team so games can start.
4. Default admins (op on all three servers): aFein, Vortorix, skibertum. Nothing more for now.
5. **The friend hosts, not us.** Nothing is downloaded or run here beyond building jars. The friend's flow must be:
   `git clone` / `git pull`, then double-click `practice-network/start-all.bat`. On first run that script downloads
   Paper 1.21.1 and Velocity itself (official PaperMC download API), builds the server folders, generates the
   forwarding secret and starts everything. Task 3 (local run) becomes optional; the owner or friend runs it.

## Open Questions
- None blocking. Do the hub lobby's own features (lobby parkour, flight, NPCs from the core) need to work on the hub server
  in V1, or is a walkable lobby with the server picker enough? (Task 4)
