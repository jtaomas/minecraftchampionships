#!/usr/bin/env python3
"""
rebalance_sim.py - replay MCC 1 through the CURRENT coin settings.

For every game of MCC 1 (plugins/MinecraftMondayCore/results/mcc1.json) every single payment is looked at again and
re-priced with the values that are in the plugin config files RIGHT NOW (read at run time, so just re-run after you
change a number). The result is the projected BASE coins per participating player (before the event multiplier), shown
next to what MCC 1 really paid in base coins. Target: about 250 base coins per player in every game.

    python tools/mcc_results/rebalance_sim.py

Writes tools/mcc_results/rebalance_sim.json ({game: {mcc1_base_per_player, projected_base_per_player, participants, notes}}).

How it works (short version)
  * A payment in mcc1.json is already multiplied by the game's event multiplier AND by the short-team bonus
    (teams.size / team size: a team of 3 earns x1.33, a duo x2). base = coins / multiplier. The projection keeps
    the short-team bonus, so both columns are comparable (JSON also holds the numbers without the bonus).
  * Every payment row is ONE event for ONE player. The row is re-priced by what it was for (reason text), the
    current config, and where needed the surrounding rows (claim order, team pool, round, ...).
  * Team pools pay pool / coins.mcc-team-size to each member row (core config coins.team-pool-split = mcc), or
    pool / rows-in-the-group when that setting is "team".
  * Anything that cannot be recomputed keeps its MCC 1 base value and is listed in the notes.
"""
import json
import re
import sys
from collections import Counter, defaultdict
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PLUGINS = ROOT / "plugins"
RESULTS = PLUGINS / "MinecraftMondayCore" / "results" / "mcc1.json"
BINGO_ITEMS = ROOT / "game-plugins" / "Bingo" / "src" / "main" / "java" / "com" / "mcm" / "games" / "bingo" / "BingoItem.java"
BUILDS_DIR = ROOT / "game-plugins" / "BuildMart" / "src" / "main" / "resources" / "builds"
OUT_JSON = Path(__file__).resolve().parent / "rebalance_sim.json"

TARGET = 250.0
OWNER_MAPS = 7            # the owner plays 7 Race / TGTTOS maps (MCC 1 had 9)
PER_STAR_FALLBACK = 20    # Build Mart: coins per star when coins.per-star is not in the config
CRATE_POOL_FALLBACK = 300 # Hunger Games Coin Crate team pool (unscaled by rounds) when no config key exists
MCC1_PARKOURTAG = {"tag": 6, "tag-all": 42}   # Parkour Tag start values MCC 1 was played with
# TGTTOS checkpoint coins cannot be replayed (MCC 1 had no checkpoint payments): assume this share of the per-round
# cap is earned by players who finished / who did not finish.
CHECKPOINT_SHARE_FINISHER = 0.8
CHECKPOINT_SHARE_OTHER = 0.4


# ----------------------------------------------------------------------------------------------------------------
# Minimal YAML reader (no PyYAML on this machine). Handles nested maps by indentation, scalars and inline [a, b] lists,
# which is all the coin sections use. Comments (" #") are stripped.
# ----------------------------------------------------------------------------------------------------------------
def _scalar(s):
    s = s.strip()
    if s.startswith("[") and s.endswith("]"):
        inner = s[1:-1].strip()
        return [_scalar(x) for x in inner.split(",")] if inner else []
    if (s.startswith('"') and s.endswith('"')) or (s.startswith("'") and s.endswith("'")):
        return s[1:-1]
    low = s.lower()
    if low in ("true", "false"):
        return low == "true"
    try:
        return int(s)
    except ValueError:
        pass
    try:
        return float(s)
    except ValueError:
        return s


def load_yaml(path):
    root = {}
    stack = [(-1, root)]
    for raw in Path(path).read_text(encoding="utf-8").splitlines():
        line = re.sub(r"(^|\s)#.*$", "", raw).rstrip()
        if not line.strip() or line.lstrip().startswith("-"):
            continue
        indent = len(line) - len(line.lstrip())
        m = re.match(r"^\s*([^:\s][^:]*?)\s*:\s*(.*)$", line)
        if not m:
            continue
        key, val = m.group(1), m.group(2)
        while stack and stack[-1][0] >= indent:
            stack.pop()
        parent = stack[-1][1]
        if val == "":
            child = {}
            parent[key] = child
            stack.append((indent, child))
        else:
            parent[key] = _scalar(val)
    return root


class Cfg:
    """Config lookup by dotted path, remembering what was read (so notes can name the values used)."""

    def __init__(self, path):
        self.path = Path(path)
        self.data = load_yaml(path) if self.path.exists() else {}

    def get(self, dotted, default=None):
        cur = self.data
        for part in dotted.split("."):
            if not isinstance(cur, dict) or part not in cur:
                return default
            cur = cur[part]
        return cur

    def need(self, dotted):
        v = self.get(dotted)
        if v is None:
            raise KeyError(f"{self.path}: missing {dotted}")
        return v


# ----------------------------------------------------------------------------------------------------------------
# Data model
# ----------------------------------------------------------------------------------------------------------------
def ts(s):
    return datetime.fromisoformat(s.replace("Z", "+00:00"))


class Row:
    """One MCC 1 payment: one event for one player."""
    __slots__ = ("t", "uuid", "coins", "reason", "team", "mult", "f", "base_obs", "unf_obs")

    def __init__(self, p, mult, f):
        self.t = ts(p["t"])
        self.uuid = p["uuid"]
        self.coins = p["coins"]
        self.reason = p["reason"]
        self.team = p.get("team")
        self.mult = mult
        self.f = f                              # short-team factor that was applied to this row in MCC 1
        self.base_obs = p["coins"] / mult       # what MCC 1 paid in base coins (includes the short-team factor)
        self.unf_obs = self.base_obs / f        # the same without the short-team factor


class Sim:
    """Collects the re-priced rows of one game."""

    def __init__(self, rows, players_in_game, team_factor):
        self.rows = rows
        self.players = players_in_game
        self.team_factor = team_factor          # team name -> short-team factor
        self.total_f = 0.0                      # projected, with short-team bonus
        self.total_unf = 0.0                    # projected, without
        self.notes = []
        self.kept = 0                           # rows that kept their MCC 1 value
        self.mean_f = sum(r.f for r in rows) / len(rows) if rows else 1.0

    def price(self, row, value_unf):
        """Re-price one row: value_unf = new base coins for the row WITHOUT the short-team factor."""
        self.total_unf += value_unf
        self.total_f += value_unf * row.f

    def keep(self, row):
        self.kept += 1
        self.total_unf += row.unf_obs
        self.total_f += row.base_obs

    def extra(self, value_unf, f=None):
        """Coins for an event that has no MCC 1 row (e.g. second place in Rocket Spleef)."""
        self.total_unf += value_unf
        self.total_f += value_unf * (self.mean_f if f is None else f)

    def note(self, text):
        if text not in self.notes:
            self.notes.append(text)


def cluster(rows, gap_seconds):
    """Group time-sorted rows into clusters whose consecutive rows are at most gap_seconds apart."""
    out, cur, last = [], [], None
    for r in sorted(rows, key=lambda x: x.t):
        if last is not None and (r.t - last).total_seconds() > gap_seconds:
            out.append(cur)
            cur = []
        cur.append(r)
        last = r.t
    if cur:
        out.append(cur)
    return out


def pool_share(core, pool, group_size):
    """What one member row of a team pool receives (core coins.team-pool-split)."""
    if str(core.get("coins.team-pool-split", "mcc")).lower() == "team":
        return pool / max(1, group_size)
    return pool / float(core.get("coins.mcc-team-size", 4))


def place_of(reason):
    m = re.search(r"(\d+)(?:st|nd|rd|th) place", reason)
    return int(m.group(1)) if m else None


# ----------------------------------------------------------------------------------------------------------------
# Per game models
# ----------------------------------------------------------------------------------------------------------------
def sim_hungergames(sim, cfg, core):
    scale_on = bool(cfg.get("coins.scale-for-multi-round", True))
    # rounds = how many times "Team Placement #1" was paid (one timestamp group per round)
    groups = cluster([r for r in sim.rows if r.reason == "Team Placement #1"], 5)
    rounds = max(1, len(groups))
    scale = 1.0 / rounds if scale_on else 1.0
    kill, outlive = cfg.need("coins.kill") * scale, cfg.need("coins.outlive") * scale
    placement = [p * scale for p in cfg.need("coins.placement")]
    crate_pool = cfg.get("coins.airdrop-unscaled", cfg.get("coins.crate-unscaled", CRATE_POOL_FALLBACK))
    sim.note(f"{rounds} rounds detected; kill/outlive/placement x1/{rounds} (scale-for-multi-round={scale_on}).")
    sim.note(f"Coin Crate = flat {crate_pool} team pool per crate, not scaled (config key coins.airdrop is {cfg.get('coins.airdrop')}, "
             f"ignored: new rule assumed).")
    by_group = Counter((r.t, r.team, r.reason) for r in sim.rows)
    for r in sim.rows:
        gs = by_group[(r.t, r.team, r.reason)]
        m = re.match(r"Team Placement #(\d+)", r.reason)
        if r.reason.startswith("You eliminated"):
            sim.price(r, kill)
        elif r.reason.endswith("was eliminated"):
            sim.price(r, outlive)
        elif m:
            n = int(m.group(1))
            sim.price(r, pool_share(core, placement[min(n, len(placement)) - 1], gs))
        elif r.reason == "Coin Crate":
            sim.price(r, pool_share(core, crate_pool, gs))
        else:
            sim.keep(r)


def sim_race_like(sim, cfg, core, name):
    """Race and TGTTOS share their coin layout."""
    first, step, minimum = cfg.need("coins.finish-first"), cfg.need("coins.finish-step"), cfg.get("coins.finish-minimum", 0)
    top10 = cfg.need("coins.top10-bonus")
    team_bonus = cfg.need("coins.team-bonus")
    tiers = cfg.get("coins.line-bonus-tier", [5, 15])
    line_cap = cfg.get("coins.line-bonus-cap", 75)
    place_rows = [r for r in sim.rows if place_of(r.reason)]
    starts = sorted(r.t for r in place_rows if place_of(r.reason) == 1)
    rounds = max(1, len(starts))
    sim.rounds = rounds

    def round_of(t):
        idx = 0
        for i, s in enumerate(starts):
            if t >= s:
                idx = i
        return idx

    # team-finish pools: order of the teams inside each round decides 100/75/50/25
    team_rows = [r for r in sim.rows if "whole team" in r.reason]
    team_groups = defaultdict(list)
    for r in team_rows:
        team_groups[(round_of(r.t), r.team)].append(r)
    order = {}
    per_round = defaultdict(list)
    for (rd, team), rs in team_groups.items():
        per_round[rd].append((min(x.t for x in rs), team))
    for rd, lst in per_round.items():
        for i, (_, team) in enumerate(sorted(lst)):
            order[(rd, team)] = i
    for r in sim.rows:
        n = place_of(r.reason)
        if n:
            v = max(minimum, first - step * (n - 1)) + (top10[n - 1] if n <= len(top10) else 0)
            sim.price(r, v)
        elif "whole team" in r.reason:
            key = (round_of(r.t), r.team)
            i = order[key]
            pool = team_bonus[i] if i < len(team_bonus) else 0
            sim.price(r, pool_share(core, pool, len(team_groups[key])))
        elif r.reason.startswith("Line bonus"):
            parts = [p.strip() for p in r.reason.split(":", 1)[1].split(",")]
            v, ok = 0, True
            for p in parts:
                if p.endswith(" medium"):
                    v += tiers[0]
                elif p.endswith(" hard"):
                    v += tiers[1]
                else:
                    ok = False
            if ok:
                sim.price(r, min(v, line_cap))
            else:
                sim.keep(r)
        else:
            sim.keep(r)
    sim.note(f"{rounds} rounds (maps) in MCC 1 detected from the 1st-place payments. Finish = finish-first - {step}/place "
             f"(min {minimum}) + top10-bonus; team pools by finish order of the teams in each round.")
    cp, cap = cfg.get("coins.checkpoint"), cfg.get("coins.checkpoint-cap")
    if cp and cap:
        finishers = len(place_rows)
        participants = len({r.uuid for r in sim.rows})
        others = max(0, participants * rounds - finishers)
        for r in place_rows:
            sim.extra(cap * CHECKPOINT_SHARE_FINISHER, r.f)
        for _ in range(others):
            sim.extra(cap * CHECKPOINT_SHARE_OTHER)
        sim.note(f"ASSUMPTION: checkpoint coins ({cp} each, cap {cap}/round) are new, MCC 1 has no data: finishers assumed to "
                 f"earn {int(CHECKPOINT_SHARE_FINISHER * 100)}% of the cap, non-finishers {int(CHECKPOINT_SHARE_OTHER * 100)}%.")
    if name == "race":
        sim.note("Line bonus recomputed from the gate list in the reason (medium/hard tiers, per-round cap).")


def sim_skyblockle(sim, cfg, core):
    kill, surv, end = cfg.need("coins.kill"), cfg.need("coins.survive-death"), cfg.need("coins.alive-at-end")
    for r in sim.rows:
        if r.reason.startswith("You eliminated"):
            sim.price(r, kill)
        elif r.reason == "Sky Blockle survived":
            sim.price(r, end)
        else:
            sim.price(r, surv)     # every other line is a death message paid to each player still alive
    sim.note("Kill count taken from MCC 1 (kill-credit rules not re-simulated); death-message rows = survive-death.")


def sim_hitw(sim, cfg, core):
    outlive, wall, plc = cfg.need("coins.outlive"), cfg.need("coins.wall"), cfg.need("coins.placement")
    for r in sim.rows:
        n = place_of(r.reason)
        if r.reason.startswith("Outlived"):
            sim.price(r, outlive)
        elif r.reason == "Survived a wall":
            sim.price(r, wall)
        elif n and "Finished" in r.reason and n <= len(plc):
            sim.price(r, plc[n - 1])
        else:
            sim.keep(r)
    sim.note("Row counts (outlived/walls) are MCC 1's; ties on podium places are not split.")


def sim_rocketspleef(sim, cfg, core, team_factor):
    outlive, elim = cfg.need("coins.outlive"), cfg.need("coins.elimination")
    sole = cfg.need("coins.sole-team-survival")
    second, third = cfg.get("coins.second-place", 0), cfg.get("coins.third-place", 0)
    for r in sim.rows:
        if r.reason.startswith("Outlived"):
            sim.price(r, outlive)
        elif r.reason.startswith("You eliminated"):
            sim.price(r, elim)
        elif r.reason == "Survived the round":
            sim.price(r, sole)
        else:
            sim.keep(r)
    # 2nd / 3rd place: rounds end at each "Survived the round"; every death pays "Outlived a player" to everybody
    # still alive, so the last two death clusters before a round end identify 2nd and 3rd place.
    ends = sorted(r.t for r in sim.rows if r.reason == "Survived the round")
    outl = [r for r in sim.rows if r.reason.startswith("Outlived")]
    prev, paid_rounds, small = None, 0, 0
    for end in ends:
        window = [r for r in outl if (prev is None or r.t > prev) and r.t <= end]
        prev = end
        clusters = cluster(window, 0.5)
        recips = {r.uuid for r in window}
        if len(recips) + 1 < 6 or len(clusters) < 3:
            small += 1
            continue
        paid_rounds += 1
        sets = [{r.uuid for r in c} for c in clusters]
        for place_value, idx in ((second, -1), (third, -2)):
            # the victim of cluster k is who got cluster k-1 but not cluster k
            victims = sets[idx - 1] - sets[idx] if len(sets) >= -idx + 1 else set()
            if not victims:
                sim.extra(place_value)
                continue
            for u in victims:
                tf = team_factor.get(next((r.team for r in window if r.uuid == u), None), sim.mean_f)
                sim.extra(place_value / len(victims), tf)
    sim.note(f"2nd/3rd place ({second}/{third}) derived from the death order in {paid_rounds} rounds with 6+ players "
             f"({small} too small); MCC 1 never paid them.")
    sim.note("Outlived-row count is MCC 1's; the old 'Survived the round' rows (1 survivor per round) now pay sole-team-survival.")


def parse_bingo_tiers():
    tiers = {}
    if BINGO_ITEMS.exists():
        for m in re.finditer(r"\badd\((\d)\s*,\s*([A-Z0-9_]+)\)", BINGO_ITEMS.read_text(encoding="utf-8")):
            tiers[m.group(2)] = int(m.group(1))
    return tiers


def sim_bingo(sim, cfg, core):
    tier_vals = cfg.need("coins.bingo-tier")
    pct = cfg.need("coins.bingo-placement-percent")
    first4 = cfg.need("coins.bingo-line-first-4")
    later = cfg.need("coins.bingo-line-later")
    max_paid = cfg.need("coins.bingo-line-max-paid")
    tiers = parse_bingo_tiers()
    # squares: one claim = rows of one team for one item (all within the same moment)
    claims = defaultdict(list)       # (item, team) -> rows
    lines = defaultdict(list)        # (team, reason) -> rows
    for r in sim.rows:
        if r.reason.startswith("Bingo line"):
            lines[(r.team, r.reason)].append(r)
        elif r.reason.startswith("Bingo:"):
            claims[(r.reason.split(":", 1)[1].strip(), r.team)].append(r)
        else:
            sim.keep(r)
    by_item = defaultdict(list)
    for (item, team), rs in claims.items():
        for c in cluster(rs, 5):
            by_item[item].append((c[0].t, team, c))
    unknown = set()
    for item, lst in by_item.items():
        key = re.sub(r"[^A-Z0-9]+", "_", item.upper()).strip("_")
        tier = tiers.get(key)
        for order, (_, team, rs) in enumerate(sorted(lst, key=lambda x: x[0])):
            if tier is None:
                unknown.add(item)
                for r in rs:
                    sim.keep(r)
                continue
            pool = tier_vals[tier - 1] * pct[min(order, len(pct) - 1)] / 100.0
            for r in rs:
                sim.price(r, pool_share(core, pool, len(rs)))
    # lines: per team in the order they were completed
    per_team = defaultdict(list)
    for (team, reason), rs in lines.items():
        for c in cluster(rs, 2):
            per_team[team].append((c[0].t, c))
    for team, lst in per_team.items():
        for k, (_, rs) in enumerate(sorted(lst, key=lambda x: x[0]), start=1):
            pool = first4 if k <= 4 else (later if k <= max_paid else 0)
            for r in rs:
                sim.price(r, pool_share(core, pool, len(rs)))
    sim.note("Square pool = tier value x placement% (order the teams claimed the item); each member row = pool / team size. "
             f"Tiers read from BingoItem.java ({len(tiers)} items).")
    if unknown:
        sim.note("Items not found in BingoItem.java (kept MCC 1 value): " + ", ".join(sorted(unknown)))


def sim_battlebox(sim, cfg, core):
    elim, win, draw, bye = (cfg.need("coins.elimination"), cfg.need("coins.round-win"),
                            cfg.get("coins.draw", 0), cfg.need("coins.bye"))
    by_group = Counter((r.t, r.team, r.reason) for r in sim.rows)
    for r in sim.rows:
        gs = by_group[(r.t, r.team, r.reason)]
        if r.reason.startswith("You eliminated"):
            sim.price(r, elim)
        elif r.reason == "Battle Box round win":
            sim.price(r, pool_share(core, win, gs))
        elif r.reason == "Battle Box bye":
            sim.price(r, pool_share(core, bye, gs))
        elif "draw" in r.reason.lower():
            sim.price(r, pool_share(core, draw, gs))
        else:
            sim.keep(r)
    sim.note("Win/bye rows re-priced as team pool / team size; row counts (wins, byes, kills) are MCC 1's.")


def sim_parkourwarrior(sim, cfg, core):
    courses = cfg.get("coins.course", {})
    name = "mcc6_full" if "mcc6_full" in courses else next(iter(courses), None)
    cps = courses[name]["checkpoints"]
    finish = courses[name].get("finish")
    for r in sim.rows:
        m = re.match(r"Checkpoint (\d+) completed", r.reason)
        if m:
            sim.price(r, cps[min(int(m.group(1)), len(cps)) - 1])
        elif r.reason == "Course completed" and finish is not None:
            sim.price(r, finish)
        else:
            sim.keep(r)
    sim.note(f"Checkpoint values from coins.course.{name}; nobody finished the course in MCC 1, so finish coins add nothing.")


def sim_parkourtag(sim, cfg, core):
    s10 = cfg.need("coins.survive-10s")
    tag, tag_all = cfg.need("coins.tag"), cfg.need("coins.tag-all")
    clear_pool, run_pool = cfg.need("coins.first-clear-pool"), cfg.need("coins.runners-survive-pool")
    tag_rows = [r for r in sim.rows if r.reason.startswith("You tagged ")]
    all_rows = [r for r in sim.rows if r.reason.startswith("You've tagged")]
    # MCC 1 paid a value that fell with time; the old START value is the largest one seen. The decay step is unchanged,
    # so each row moves by (new start - old start).
    # MCC 1's own config was tag 6 / tag-all 42 (git 0b034837, before balance pass 2); the observed maxima agree
    # (6 and 35 = 42 - 7), so they are fixed here instead of guessed from the data.
    old_tag, old_all = MCC1_PARKOURTAG["tag"], MCC1_PARKOURTAG["tag-all"]
    by_group = Counter((r.t, r.team, r.reason) for r in sim.rows)
    run_group = Counter((r.t, r.team) for r in sim.rows if r.reason.startswith("Your team outlasted"))
    for r in sim.rows:
        if r.reason.startswith("You successfully survived"):
            sim.price(r, s10)
        elif r.reason.startswith("You tagged "):
            sim.price(r, max(1, round(r.unf_obs) + (tag - old_tag)))
        elif r.reason.startswith("You've tagged"):
            sim.price(r, max(1, round(r.unf_obs) + (tag_all - old_all)))
        elif r.reason.startswith("Your team tagged"):
            sim.price(r, pool_share(core, clear_pool, by_group[(r.t, r.team, r.reason)]))
        elif r.reason.startswith("Your team outlasted"):
            # MCC 1 split the runner pool over the runners who were still alive (1 row each)
            sim.price(r, run_pool / run_group[(r.t, r.team)])
        else:
            sim.keep(r)
    sim.note(f"Tag values shifted by new-old start (tag {old_tag}->{tag}, tag-all {old_all}->{tag_all}, decay unchanged); "
             f"runner pool {run_pool} split over the surviving runners as in MCC 1.")
    sim.note("Shorter hunts (60s -> 45s, 40 -> 35s) are NOT modelled: they would lower survive/tag counts a little.")


def sim_buildmart(sim, cfg, core):
    per_star = cfg.get("coins.per-star", PER_STAR_FALLBACK)
    stars = {}
    for f in BUILDS_DIR.glob("*.json"):
        try:
            d = json.loads(f.read_text(encoding="utf-8"))
            stars[d["name"].strip().lower()] = d["stars"]
        except Exception:
            pass
    done, unfinished, missing = [], [], set()
    for r in sim.rows:
        m = re.match(r"Your team was \d+\w+ to complete (.+)$", r.reason)
        if m:
            s = stars.get(m.group(1).strip().lower())
            if s is None:
                missing.add(m.group(1))
                sim.keep(r)
            else:
                v = s * per_star
                sim.price(r, v)
                done.append((r, v))
        elif r.reason.startswith("Unfinished builds"):
            unfinished.append(r)
        else:
            sim.keep(r)
    ratio = 1.0
    if done:
        new_typ = sum(v for _, v in done) / len(done)
        old_typ = sum(r.unf_obs for r, _ in done) / len(done)
        ratio = new_typ / old_typ if old_typ else 1.0
    for r in unfinished:
        sim.price(r, r.unf_obs * ratio)
    sim.note(f"Completed build = stars x {per_star} to every player of the team (no decay / order). 'Unfinished builds filled in' "
             f"kept at MCC 1 value x{ratio:.2f} (new/old typical build value) - approximation.")
    if missing:
        sim.note("Builds not found in the builds JSONs (kept MCC 1 value): " + ", ".join(sorted(missing)))


# ----------------------------------------------------------------------------------------------------------------
# Driver
# ----------------------------------------------------------------------------------------------------------------
GAMES = [
    # id, plugin config folder
    ("hungergames", "McmSurvivalGames"),
    ("race", "McmRace"),
    ("skyblockle", "McmSkyBlockle"),
    ("hitw", "McmHoleInTheWall"),
    ("tgttos", "McmTgttos"),
    ("rocketspleef", "McmRocketSpleef"),
    ("bingo", "McmBingo"),
    ("battlebox", "McmBattleBox"),
    ("parkourwarrior", "McmParkourWarrior"),
    ("parkourtag", "McmParkourTag"),
    ("buildmart", "McmBuildMart"),
]


def main():
    data = json.loads(RESULTS.read_text(encoding="utf-8"))
    core = Cfg(PLUGINS / "MinecraftMondayCore" / "config.yml")
    full_team = core.get("teams.size", 4)
    games = {g["id"]: g for g in data["games"]}
    by_game = defaultdict(list)
    for p in data["payments"]:
        by_game[p["game"]].append(p)

    results, table = {}, []
    for gid, folder in GAMES:
        g = games[gid]
        cfg = Cfg(PLUGINS / folder / "config.yml")
        sizes = Counter(g["playerTeams"].values())
        team_factor = {t: (full_team / n if n < full_team else 1.0) for t, n in sizes.items()}
        rows = [Row(p, g["multiplier"], team_factor.get(p.get("team"), 1.0)) for p in by_game[g["index"]]]
        participants = len({r.uuid for r in rows})
        sim = Sim(rows, participants, team_factor)
        sim.note(f"short-team bonus kept (x1.33 / x2 for teams of 3 / 2); multiplier x{g['multiplier']}.")
        try:
            if gid == "hungergames":
                sim_hungergames(sim, cfg, core)
            elif gid in ("race", "tgttos"):
                sim_race_like(sim, cfg, core, gid)
            elif gid == "skyblockle":
                sim_skyblockle(sim, cfg, core)
            elif gid == "hitw":
                sim_hitw(sim, cfg, core)
            elif gid == "rocketspleef":
                sim_rocketspleef(sim, cfg, core, team_factor)
            elif gid == "bingo":
                sim_bingo(sim, cfg, core)
            elif gid == "battlebox":
                sim_battlebox(sim, cfg, core)
            elif gid == "parkourwarrior":
                sim_parkourwarrior(sim, cfg, core)
            elif gid == "parkourtag":
                sim_parkourtag(sim, cfg, core)
            elif gid == "buildmart":
                sim_buildmart(sim, cfg, core)
        except KeyError as e:
            sim.note(f"CONFIG KEY MISSING, game not re-priced: {e}")
            for r in rows:
                sim.keep(r)
        mcc1 = sum(r.base_obs for r in rows) / participants
        proj = sim.total_f / participants
        entry = {
            "mcc1_base_per_player": round(mcc1, 1),
            "projected_base_per_player": round(proj, 1),
            "projected_base_per_player_no_short_team_bonus": round(sim.total_unf / participants, 1),
            "participants": participants,
            "notes": sim.notes,
        }
        results[gid] = entry
        table.append((gid, participants, mcc1, proj, None))
        if gid in ("race", "tgttos"):
            rounds = getattr(sim, "rounds", 9)
            p7 = proj * OWNER_MAPS / rounds
            entry["maps_in_mcc1"] = rounds
            entry["projected_base_per_player_7_maps"] = round(p7, 1)
            entry["notes"].append(f"7-map projection = {OWNER_MAPS}/{rounds} of the {rounds}-map projection.")
            table.append((f"{gid} ({OWNER_MAPS} maps)", participants, mcc1 * OWNER_MAPS / rounds, p7, None))

    results["acerace"] = {"mcc1_base_per_player": 0, "projected_base_per_player": None, "participants": 0,
                          "notes": ["Voided in MCC 1 (0 payments); skipped."]}
    results["dodgebolt"] = {"mcc1_base_per_player": 0, "projected_base_per_player": None, "participants": 0,
                            "notes": ["No coins by design; skipped."]}
    OUT_JSON.write_text(json.dumps(results, indent=2, ensure_ascii=False), encoding="utf-8")

    print(f"MCC 1 replayed with the current configs  (base coins per player, target {TARGET:.0f})")
    print(f"{'game':<22}{'players':>8}{'MCC1 base/pl':>14}{'projected':>11}{'vs 250':>9}")
    print("-" * 64)
    for name, n, m1, pr, _ in table:
        flag = "" if 200 <= pr <= 320 else "  <<<"
        print(f"{name:<22}{n:>8}{m1:>14.0f}{pr:>11.0f}{pr - TARGET:>+9.0f}{flag}")
    print("-" * 64)
    print("Ace Race: voided in MCC 1 (no payments), skipped. Dodgebolt: no coins, skipped.")
    print("Race/TGTTOS rows marked (7 maps) scale the 9-map result by 7/9; MCC1 column scaled the same way.")
    print(f"Details written to {OUT_JSON}")
    if "-v" in sys.argv:
        for gid, e in results.items():
            print(f"\n[{gid}]")
            for n in e["notes"]:
                print("  -", n)


if __name__ == "__main__":
    main()
