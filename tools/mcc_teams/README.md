# MCC team builder (glenaven.com/elo.html)

Owner 2026-12-03: one shared lineup for the next MCC, on the ELO page.

- **Database:** Supabase project `mcc-teams` (`ystogmijufplflrmmcny`, ap-southeast-2). The page reads and writes it with the
  public publishable key (in `tools/mcc_elo/board.html`), which is safe to publish. Migrations: `team_builder`,
  `check_team_search_path` (see the project's migration history).
- **Tables:** `settings` (which MCC the lineup is for, the team names), `teams` (event, team, 4 members), `extra_players`
  (players added on the page, 2000 until the admin sets them), `rating_overrides` (admin ratings for ELO-list players).
- **Rules (enforced by the database, not the page):**
  - anyone can read everything;
  - anyone can insert a team of exactly 4 valid, unique names who are on no other team;
  - nobody can update or delete a team, so a set team is locked;
  - anyone can add a player at 2000.
- **Admin:** the `admin_*` RPCs check a bcrypt password in `private.admin`. They swap players, set or clear a team, set a
  rating, remove an added player, and change the event and clear all teams. Set the password once in the Supabase SQL editor:
  `select private.set_admin_password('your password');`
- **New MCC:** admin "Clear all teams", or `select public.admin_set_event('<password>', 3, true);` to move the lineup to MCC 3.
- **Server:** `/mcm team import` previews the website teams; `/mcm team import confirm` replaces the server's teams with
  them. Players who never joined are kept as pending and get their team when they first join.

## Teams of 3 (admin only, 2026-12-04)
`public.check_team()` accepts 3 players only when the transaction-local setting `mcc.admin_write` is `1`, which only
`admin_set_team` (password-checked, SECURITY DEFINER) sets right before its insert. Public inserts still need exactly 4.
Migration: `admin_three_player_teams`.
- **Rename** (admin): a player added here by name gets a **rename** button in the full list; it changes their name to their Minecraft username in the list, their rating and this MCC's teams (RPC `admin_rename_player`).

## ELO-cap coin nerf (owner 2026-12-07)
A team over the ELO cap may lock in but earns fewer coins: 5% per started 100 over (1-100 = -5%, 101-200 = -10%, max 25%; config
`coins.elo-cap-nerf` in the core). The page stores `teams.elo_avg` / `teams.elo_over` at lock time (and, in admin mode, refreshes them
when ratings change). `/mcm team import` reads `elo_over`. Migration (not yet run): `tools/mcc_teams/elo_cap_nerf.sql`.
