# Handoff: MCC Practice Network — V1

Read in this order: this file → `spec/capability-map.md` (what and why) → `tasks/plan.md` (decisions, risks) →
`tasks/todo.md` (13 tasks with acceptance criteria). Project overview: `PROJECT.md`; repo rules: `AGENTS.md`.

## State on 2026-12-13
- Spec (capability map) and plan approved by the owner. **No code written yet.** Next task is **Task 1** (NetworkLink plugin).
- The four files above are **not committed** (commit only `spec/` and `tasks/` paths when asked).

## What the owner wants (in their words, condensed)
A permanent practice network that **their friend hosts** on his PC, separate from the tournament. Anyone with the IP joins,
lands in the **old Minecraft Monday lobby**, and picks **MCC Practice** or **SMP**. Later: a minigames server (own versions of a
Pillars-style game and a "stand on the block starting with the letter" game).

## Decisions (owner, 2026-12-13)
| Topic | Decision |
|---|---|
| Code | Same repo, branch `main`. Core config `mode: practice` / `mode: tournament` (default = today's behaviour). Network setup in `practice-network/`. |
| Shape | Velocity proxy (25565, the only forwarded port) + Paper 1.21.1 servers hub (30066), mcc (30067), smp (30068) on 127.0.0.1 |
| Host | Friend's PC, 32 GB+. **Nothing is downloaded or run on this PC** except building jars. |
| Friend's flow | `git clone`/`git pull`, then double-click `practice-network/start-all.bat`. First run downloads Paper 1.21.1 + Velocity (PaperMC API), copies worlds/jars from the repo, generates the forwarding secret, starts all. |
| Hub | The old Minecraft Monday lobby = repo folder `world` (tracked in git, spawn 0,157,0). |
| SMP | Vanilla survival, only `/hub` added. Plugins/mods decided later. |
| Access | Public (anyone with the IP), online-mode at the proxy. |
| Admins | aFein, Vortorix, skibertum (op on all servers). |
| Game start | Anyone picks a game → 30 s join window → starts with whoever joined (1 player OK). One game at a time. |
| Two-team games | Battle Box / Dodgebolt stay listed; with one team: "Requires 2 teams to start". |
| Teams | Players pick their own (team picker unlocked in practice); a teamless player gets a free colour. |
| Stats | Practice personal bests + leaderboards only; never tournament results or ELO. |

## Still open
- Asked, not yet answered: does the hub only need to be walkable with the server-picker compass in V1 (my guess: yes), or must
  the core's lobby features (lobby parkour, flight) work there too? They live in the core (`plugin-src/com/mcm/lobby/`), which
  won't run on the hub server.

## Key facts about the codebase
- Paper `1.21.1` (log: `Paper version 1.21.1-133`). Tournament server runs from the repo root on port 25580 (`start-mcm-server.bat`).
- Builds are **offline Maven**: `cd game-plugins/<P> && JAVA_HOME='C:\Users\LeonS\Desktop\java' /c/Users/LeonS/Desktop/java-tools/maven/bin/mvn.cmd -q -B -o package`;
  core: same in `plugin-build/` (sources in `plugin-src/`). No new dependencies can be fetched, so NetworkLink uses only the
  Paper API and the `BungeeCord` plugin-message channel (Velocity supports it), not a Velocity plugin.
- Git: `plugins/*.jar` (29 jars) and the `mcc_*` / `world` worlds are tracked, so a pull gives the friend jars and worlds. `paper.jar` is **not** tracked.
- Core lobby selection: `default-lobby` in `plugins/MinecraftMondayCore/config.yml`; `defaultLobby()` / `travelToMm()` in
  `plugin-src/com/mcm/MinecraftMondayPlugin.java` (~4596, ~5851). MCC hub island = world `mcc_lobby` (the practice server's own lobby).
- Championship results are written only for 24+ players (`results.min-players`), but practice mode must still turn the results writer off explicitly (Task 6).

## Rules for the next agent
- Don't change tournament behaviour: every practice change sits behind `mode: practice`; re-check tournament mode at Checkpoint B.
- Never commit the forwarding secret, downloaded server jars or copied worlds under `practice-network/` (add a `.gitignore`).
- Don't start or stop the tournament server or commit without the owner asking. Commit specific paths only; never force-push.
- Subagents use Sonnet and must not spawn agents (owner memory rule).
- Don't commit the files AGENTS.md lists as excluded (Kessler/Sunset generators, dome previews, ParkourTag Dustbowl edits, world region changes from playtests, `plugins/update`).
