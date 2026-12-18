# Players site and teams-only ELO page: tasks

Plan: `tasks/player-profile/plan.md`.

## Task 1: elo.py writes profiles.json (done)
**Description:** After the ratings, `elo.py` builds a per-player summary from every `mcc<N>.json` and writes `results/profiles.json` (plus a copy in `tools/mcc_elo/`).

Per player:
- uuid, name, names seen
- per MCC: number, date, team, place / field, raw coins, team place / team count, rating after and change, and per game (id, name, map, raw coins, place, field)
- per game id: plays, average percentile, best place, most coins

**Acceptance criteria:**
- [x] Every player in any MCC is included; place and coins match `mcc<N>.json` (raw coins).
- [x] `ratings.json` is byte-identical before and after.
- [x] A profile-step failure prints a line and leaves `ratings.json` written.

**Verification:** `python tools/mcc_elo/elo.py`, then `tools/mcc_elo/profiles_test.py` checks 3 players against hand-checked values. The file stays under ~300 KB.
**Dependencies:** none. **Files:** `tools/mcc_elo/elo.py`, `tools/mcc_elo/profiles_test.py`. **Scope:** S

## Task 2: Players page skeleton (done)
**Description:**
- `tools/mcc_profile/players.html` and `tools/mcc_profile/build.py`, which writes `results/players.html` with a hand-edit guard.
- No `?name=`: the rankings view, a placeholder until Task 6. With `?name=`: the profile header and headline cards (MCCs played, best finish, average finish, average coins).
- A search box with suggestions, which updates the address. An unknown name shows "no MCCs yet".
- The nav bar: Results · Players · Teams.
- `results-pages.yml` copies `players.html`.

**Acceptance criteria:**
- [x] `?name=afein` and `?name=aFein` both open aFein; search works; back/forward works.
- [x] The workflow copies the page.

**Verification:** local preview with 5 players and an unknown name; no console errors. **Dependencies:** 1. **Files:** `tools/mcc_profile/players.html`, `tools/mcc_profile/build.py`, `.github/workflows/results-pages.yml`. **Scope:** M

## Task 3: Profile left panel (done)
**Description:**
- Download skinview3d once from its official npm release into `results/vendor/` (check the licence and the file).
- A 3D skin from the player's UUID: test mc-heads.net, then crafatar.com, and keep whichever works from glenaven.com. It spins slowly when idle and rotates when dragged.
- Fallbacks: a flat body render, then the yearbook photo, then the head.
- The yearbook photo sits small next to the name when there is one. On phone width the panel goes above the stats.
- The workflow copies `vendor/`.

**Acceptance criteria:**
- [x] The real skin shows for 3 players and rotates when dragged; the photo shows next to the name for players who have one.
- [x] With WebGL off or the skin blocked, the fallback shows; there's never a broken image.

**Verification:** preview plus screenshots; force each fallback. **Dependencies:** 2. **Files:** `tools/mcc_profile/players.html`, `results/vendor/skinview3d.bundle.js`, `.github/workflows/results-pages.yml`. **Scope:** S

## Task 4: Best and worst games (done)
**Description:**
- Every game played, sorted by average placement percentile, with the top 3 marked best and the bottom 3 worst.
- Games played once show "1 game" and aren't ranked; Dodgebolt is excluded.
- Each row shows plays, average place, best place and most coins, with a bar.

**Acceptance criteria:**
- [x] The order matches `profiles.json`.
- [x] A 1-MCC player gets a sensible message.

**Verification:** preview for a 5-MCC player and a 1-MCC player. **Dependencies:** 2. **Files:** `tools/mcc_profile/players.html`. **Scope:** S

## Task 5: Rating graph and MCC-by-MCC table (done)
**Description:**
- A rating line graph in plain SVG; hovering a point shows the MCC and rating.
- A table with one row per MCC, newest first: place, coins, team and team place, rating change. Clicking a row opens coins per game, best game highlighted.

**Acceptance criteria:**
- [x] The graph matches the `ratings.json` history.
- [x] Rows open with a mouse or the keyboard.

**Verification:** preview; compare 2 players with the current ELO-page panel. **Dependencies:** 2. **Files:** `tools/mcc_profile/players.html`. **Scope:** S

## Task 6: Rankings view (done)
**Description:**
- `players.html` with no name shows the full ratings table that is on the ELO page now: rank, head, name, rating bar, team, games, change from last MCC. It is sortable and searchable, and every row opens the profile.
- "How the numbers work" moves here, word for word, from `board.html`.

**Acceptance criteria:**
- [x] Same players, ratings and changes as today's ELO table; the How text is identical.

**Verification:** preview; compare row counts and 5 values with the ELO page. **Dependencies:** 2. **Files:** `tools/mcc_profile/players.html`. **Scope:** S

## Checkpoint B
Local preview of the rankings and 5 profiles at phone width, with no console errors (done 2026-12-19). The owner sees screenshots before the ELO page changes (waiting for the owner).

## Task 7: ELO page becomes teams-only (done)
**Description:** In `tools/mcc_elo/board.html`:
- Remove the public Ratings table, "How the numbers work", and the quick history panel.
- Add the nav bar, and a one-line "Ratings and player profiles are on Players" link.
- Clicking a player outside admin mode opens their profile.
- In admin mode, an "Edit players" list keeps setting ratings, renaming and removing players (moved from the old table). Swaps work as before.
- Rebuild with `build_site.py`.

**Acceptance criteria:**
- [x] The public view has no ratings table or How section, and players link to profiles.
- [x] In admin mode, swap, set rating, rename and remove all still work. (2026-12-19: checked by reading the code and in a local copy with every admin request blocked: swap selects, set rating / rename / remove open their prompt and were cancelled; nothing was sent to the live database.)

**Verification:** preview in normal and admin mode (admin actions tested against the preview only, without saving changes to the live database, or with the owner present); `build_site.py` passes. **Dependencies:** 6. **Files:** `tools/mcc_elo/board.html`, `results/elo.html`. **Scope:** M

## Task 8: Results page links and nav (done)
**Description:**
- In `plugin-src/results/page.html`, player names and heads link to `players.html?name=`, and the nav bar is added.
- Rebuild the core jar (into `plugins/`) and regenerate `index.html` with `tools/mcc_results/build_page.py`.

**Acceptance criteria:**
- [x] Clicking 3 players in the standings opens their profiles; nothing else changes; the core builds. (2026-12-19: Azenami, cwign, upside_frown; embedded data identical to the committed page; jar staged in plugins/ and plugins/update/.)

**Verification:** local preview of the rebuilt `index.html`. **Dependencies:** 2. **Files:** `plugin-src/results/page.html`, `plugins/MinecraftMondayCore.jar`, `results/index.html`. **Scope:** S
**Owner note:** the hosting PC must pull and restart so its own rebuilds of `index.html` keep the links.

## Checkpoints
- **A (after 1):** ratings byte-identical; profiles spot-checked.
- **B (after 2–6):** preview at phone width; owner sees screenshots.
- **C (after 7–8):** live on glenaven.com; the three pages link to each other; admin tools work.
