# MCC results

The core logs every real MCC championship and builds the results page itself. No manual step, no Python at runtime.

**What gets logged:** an MCC championship (`/mcm start mcc`) with at least `results.min-players` (default 24) non-spectator players on teams at the start. Below that nothing is written (one console line says why). Minecraft Monday championships are only logged with `results.include-minecraft-monday: true` (files `mm<N>.json`).

**Output** in `plugins/MinecraftMondayCore/results/`:

| file | meaning |
|---|---|
| `mcc<N>.json` | one finished championship: games in order, per-team and per-player coins per game, totals, winner, every coin payment |
| `index.html` | the page: mcc.live-style page: event picker, game strip (click a game for its coins), team standings, player coin standings, skin heads (photos/<name>.png overrides), self-contained (no external requests) |
| `next.txt` | next number (default start `results.first-number: 1`) |
| `in_progress.json` | live progress, saved after every game; shown as LIVE in the page; not committed |
| `mcc<N>_incomplete.json` | a championship that was stopped early; the number is not used up |

Config (`plugins/MinecraftMondayCore/config.yml`): `results.enabled`, `results.min-players`, `results.first-number`, `results.include-minecraft-monday`.

**Totals:** the core's own team points are authoritative. The summed coin log is stored too (`coinSum`, `coinsMatchCore`). The winner is the finale's declared team (Dodgebolt) when there is one, else the highest team total.

**After an event:** commit only the `results/` files (`git add plugins/MinecraftMondayCore/results/mcc<N>.json plugins/MinecraftMondayCore/results/index.html plugins/MinecraftMondayCore/results/next.txt`) and republish `index.html` as the MCC results Artifact (same Artifact each time).

**Files in this folder**
- `plugin-src/results/page.html` (template, embedded in the core jar; placeholder `/*MCC_DATA*/[]`)
- `build_page.py [results_dir] [out_html]` rebuilds the page by hand from the same template (optional)
- `make_demo.py <dir>` writes fake demo data (flagged `"demo": true`, the page shows a DEMO banner)
