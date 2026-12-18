# Implementation Plan: Players site (rankings + player profiles) and a teams-only ELO page

Owner request 2026-12-18; revised the same day with the owner's answers. Tasks: `tasks/player-profile/todo.md`. (The root `tasks/plan.md` / `tasks/todo.md` belong to the Practice Network plan and are not touched.)

## Overview
A new **Players** section of glenaven.com, with two views in one page:
- **`players.html`: rankings.**
  - Every player's rating, rank, team, games and last change: the table that is on the ELO page now.
  - A search box.
  - "How the numbers work": the rating explanation, also moved from the ELO page.
- **`players.html?name=<username>`: one player's profile.**
  - **Left:** a 3D Minecraft skin you can spin, with the name, the yearbook photo next to it, team, rating and overall rank.
  - **Right:** headline cards, best and worst games, a rating graph, and an MCC-by-MCC table that opens up to show coins per game.

The **ELO page** (`elo.html`) then does one job: making teams.
- It keeps the teams, the cap and the team-average scale, "Looking for a team", the bench and the admin tools.
- Clicking a player there opens their profile.

The **results page** links player names to profiles too, last of all (owner: "yes now but after everything is done").

Inspiration: SkyCrypt (layout), op.gg (best/worst), chess.com / Lichess (rating graph), Basketball-Reference (per-MCC table).

## Owner decisions (2026-12-18)
1. **3D skin library:** my call. Decision: **save skinview3d into the repo** (one file, ~600 KB, MIT licence) rather than load it from a CDN. The site then doesn't depend on a CDN being up, and a hand check of the file is possible. It's one download, from the project's official npm release.
2. **Skin source:** my call. Decision: test **mc-heads.net** first (it takes a UUID or a name and allows loading from other sites), and **crafatar.com** as backup. Task 3 picks whichever actually works from glenaven.com.
3. **Results page links:** yes, as the last task, with a core rebuild and a hosting-PC restart.
4. **Yearbook photo:** yes, shown small next to the name. Players without one show only the skin.
5. **New:** move the ratings list off the ELO page. That page should only be for making teams.

## Architecture decisions
- **Profile data is worked out in advance.** `elo.py` also writes `results/profiles.json`, a small summary per player. The deploy workflow already runs `elo.py` on every push, so it updates after each MCC with no new manual step. The page never loads the ~8 MB of `mcc<N>.json` files.
- **Placement, not coins, ranks games.**
  - Each game uses the player's average place as a percentile (1.0 = 1st, 0.0 = last), from their raw coins: no short-team bonus or cap penalty, the same as the leaderboards and the ELO.
  - Games are grouped by game id, whatever the map.
  - A game played once isn't ranked, and Dodgebolt isn't ranked either.
- **One new page with two views:**
  - source `tools/mcc_profile/players.html`
  - built by `tools/mcc_profile/build.py` into `results/players.html`, with the same hand-edit guard as `build_site.py`
  - added to the deploy workflow's copy step
  - same dark style, fonts, team icons and photos as the ELO page
- **Navigation:** every page gets the same three links at the top: **Results · Players · Teams**.
- **What stays on the ELO page:**
  - The ratings on player rows and team cards, because team making needs them.
  - The admin tools that change ratings and player names, because they write to the team database. These move into a small admin-only "Edit players" list. Nobody else sees it.
- **What leaves the ELO page:**
  - the public Ratings table and "How the numbers work" (both go to Players)
  - the quick history panel added earlier today, which the full profile replaces
- **3D skin fallbacks:** 3D view, then a flat body-render image, then the yearbook photo, then the head. A broken image is never shown.

## Task list

### Phase 1: Data
- [ ] Task 1: `elo.py` writes `profiles.json`, with a test

### Checkpoint A
- [ ] `ratings.json` byte-identical; profiles spot-checked against the results page

### Phase 2: Players page (vertical slices)
- [ ] Task 2: page skeleton: both views, search, the `?name=` link, the build script, the deploy step, the nav bar
- [ ] Task 3: profile: left panel (3D skin with fallbacks, photo next to the name)
- [ ] Task 4: profile: best and worst games
- [ ] Task 5: profile: rating graph and MCC-by-MCC table
- [ ] Task 6: rankings view: the ratings table and "How the numbers work", moved over from the ELO page

### Checkpoint B
- [ ] Local preview: rankings plus 5 profiles, phone width, no console errors
- [ ] Owner sees screenshots before the ELO page changes

### Phase 3: Teams-only ELO page and ways in
- [ ] Task 7: ELO page cleanup: remove the Ratings table, "How", and the quick panel; add the nav bar; clicking a player opens their profile; admin "Edit players" list
- [ ] Task 8: results page: names link to profiles; nav bar (core rebuild; the hosting PC must restart)

### Checkpoint C
- [ ] Pushed; live on glenaven.com; all three pages link to each other; admin swaps and rating edits still work

## Risks and mitigations
| Risk | Impact | Mitigation |
|---|---|---|
| Skin service blocks our page or is down | Med | Test both services in Task 3; fallbacks down to the head; never a broken image. |
| Removing the Ratings table loses admin rating/rename/remove tools | High | Task 7 moves them into the admin-only "Edit players" list before removing anything; tested in admin mode. |
| `elo.py` change breaks ratings in CI | High | Profiles are built after the ratings, in try/except. A failure skips only `profiles.json`. `ratings.json` is checked byte-identical. |
| Deploy workflow doesn't copy the new page | High | Task 2 edits `results-pages.yml`; Checkpoint C checks the live URL. |
| Name changes / capitals | Med | Match on UUID, then a case-insensitive name; the search also knows older names. |
| Results page change needs a core rebuild and restart | Low | Last task; everything else works without it. |
| Old links to the ELO page's Ratings section | Low | The ELO page shows a "Ratings moved to Players" link where the table was. |

## Open questions
- None blocking. The skin service choice is settled by the test in Task 3.
