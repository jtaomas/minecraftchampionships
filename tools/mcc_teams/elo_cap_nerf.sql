-- ELO-cap coin nerf (owner 2026-12-07). NOT yet applied: run in the Supabase SQL editor (project ystogmijufplflrmmcny).
-- Each team stores the page's average rating and how far it is over the ELO cap at lock time (0 = at or under the cap).
-- The server's /mcm team import reads elo_over and computes the nerf: 5% per started 100 over, max 25% (config coins.elo-cap-nerf).
-- The page works before this migration (it retries the insert without the new columns) but then no nerf reaches the server.

alter table public.teams add column if not exists elo_avg numeric;
alter table public.teams add column if not exists elo_over integer not null default 0;

-- the admin RPC also stores the numbers (the old 3-argument version is replaced, not overloaded)
drop function if exists public.admin_set_team(text, text, text[]);
create or replace function public.admin_set_team(pass text, p_team text, p_members text[],
                                                 p_elo_avg numeric default null, p_elo_over integer default null)
returns void language plpgsql security definer set search_path to '' as $function$
declare ev int;
begin
  if not private.is_admin(pass) then perform pg_sleep(1); raise exception 'Wrong admin password'; end if;
  select event into ev from public.settings where id = 1;
  if p_members is null or array_length(p_members,1) is null then
    delete from public.teams where event = ev and team = p_team; return;
  end if;
  perform pg_catalog.set_config('mcc.admin_write', '1', true);
  insert into public.teams (event, team, members, elo_avg, elo_over)
  values (ev, p_team, p_members, p_elo_avg, greatest(0, coalesce(p_elo_over, 0)))
  on conflict (event, team) do update
    set members = excluded.members, elo_avg = excluded.elo_avg, elo_over = excluded.elo_over;
end $function$;
grant execute on function public.admin_set_team(text, text, text[], numeric, integer) to anon, authenticated;

-- admin: refresh a locked team's numbers after ratings changed (the page does this automatically in admin mode)
create or replace function public.admin_set_team_elo(pass text, p_team text, p_elo_avg numeric, p_elo_over integer)
returns void language plpgsql security definer set search_path to '' as $function$
declare ev int;
begin
  if not private.is_admin(pass) then perform pg_sleep(1); raise exception 'Wrong admin password'; end if;
  select event into ev from public.settings where id = 1;
  perform pg_catalog.set_config('mcc.admin_write', '1', true);
  update public.teams set elo_avg = p_elo_avg, elo_over = greatest(0, coalesce(p_elo_over, 0)) where event = ev and team = p_team;
end $function$;
grant execute on function public.admin_set_team_elo(text, text, numeric, integer) to anon, authenticated;
