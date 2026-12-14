#!/usr/bin/env python3
"""
Coin balance simulator (owner 2026-12-15): average BASE coins per player (before the event multiplier, the short-team boost
and the ELO nerf) for every MCC-coin game at N = 20, 30, 40, 50 players, plus how top-heavy each game is.

    python tools/mcc_coins/simulate.py              # table of averages + distribution report
    python tools/mcc_coins/simulate.py --trials 400 --seed 7 --team-size 3

Reads the coin values from the LIVE configs (plugins/Mcm<Game>/config.yml) and re-implements each game's coin rules as the
plugins pay them (game-plugins/COINS.md "Scaling"). Reproducible: fixed seed, numpy only.

Performance model (the same for every game):
  * every player has a hidden skill s ~ Normal(0, 1); a team's skill is its members' mean.
  * every round, a placing / finishing / elimination order is skill + Normal(0, 1) noise (individual games) or team skill +
    Normal(0, 0.6) noise (team results), so better players place better on average but anyone can win a round.
  * rates observed in MCC 1-4 (plugins/MinecraftMondayCore/results/mcc*.json): finish rates (TGTTOS 0.87, Race 0.84,
    Ace Race 0.68), kill shares of deaths (SG 0.88, Sky Battle 0.70, Rocket Spleef 0.80), Battle Box 5 eliminations per
    4v4 match and 5% draws, HITW ~13 walls per player per round, Bingo ~17 claimed squares and ~3.3 lines per team,
    Meltdown ~180 crates mined per round with ~4.9 freezes per player per game, 44% of them thawed (taken back).
  * Parkour Warrior and Parkour Tag do not depend on the player count (per-challenge coins / always 9 rounds, pools paid per
    member); they are shown from the real MCC 2-3 payouts (Parkour Warrior x0.8 for the 12-11 trim).
  * Teams: N players in teams of 4 (or --team-size 3), as even as possible (30 players = 6 x 4 + 2 x 3).
The "old" column and the old distribution come from the real payouts of mcc1-4.json (multiplier divided out, raw coins).
"""
import argparse, functools, glob, json, math, os, re, sys
from collections import defaultdict
import numpy as np
import yaml

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
PL = os.path.join(ROOT, 'plugins')
RES = os.path.join(PL, 'MinecraftMondayCore', 'results')
TARGET = 250          # base coins per player per game (MCC's own tuning at 40 players; SG pays ~250 under the new rules)
BAND = 0.20


CONFIG_REV = None     # --rev: read the configs from this git revision instead of the working tree (e.g. the old system)


@functools.lru_cache(maxsize=None)
def cfg(plugin):
    if CONFIG_REV:
        import subprocess
        txt = subprocess.run(['git', '-C', ROOT, 'show', f'{CONFIG_REV}:plugins/{plugin}/config.yml'],
                             capture_output=True, text=True, encoding='utf-8', check=True).stdout
        return yaml.safe_load(txt) or {}
    with open(os.path.join(PL, plugin, 'config.yml'), encoding='utf-8') as f:
        return yaml.safe_load(f) or {}


def get(d, path, default):
    for k in path.split('.'):
        if not isinstance(d, dict) or k not in d:
            return default
        d = d[k]
    return d


# ----------------------------------------------------------------------------------------------- shared helpers (= Java)

def stretched(table, ref, actual, place):
    """MCC table written for `ref` places used in a field of `actual` (Settings.stretched in TGTTOS/Race, Ace Race,
    Rocket Spleef, Sky Battle, SG, Meltdown). Top-K tables pay the same share of the field; full tables pay every place."""
    n = len(table)
    if n == 0 or place < 1:
        return 0
    if ref <= 0 or actual <= 0:
        return table[place - 1] if place <= n else 0
    paid = actual if n >= ref else max(1, jround(n * actual / ref))
    if place > paid:
        return table[-1] if n >= ref else 0
    return table[min(n - 1, int(math.floor((place - 1) * n / paid)))]


def full_table(table, ref, teams, place):
    """Team placement tables that cover every team (SG, Sky Battle, Meltdown): stretched, or as written (last value repeats)."""
    if ref > 0 and teams > 0:
        return table[max(0, min(len(table) - 1, int(math.floor((place - 1) * len(table) / teams))))]
    return table[min(place, len(table)) - 1]


def jround(x):
    """Java Math.round."""
    return int(math.floor(x + 0.5))


class World:
    """One simulated event: players, skills and teams."""
    def __init__(self, n, team_size, rng):
        self.n = n
        self.rng = rng
        t = math.ceil(n / team_size)
        sizes = [n // t + (1 if i < n % t else 0) for i in range(t)]
        self.team_of = np.repeat(np.arange(t), sizes)
        self.teams = t
        self.skill = rng.normal(0, 1, n)
        self.team_skill = np.array([self.skill[self.team_of == k].mean() for k in range(t)])
        self.members = [np.where(self.team_of == k)[0] for k in range(t)]

    def order(self, noise=1.0):
        """Players best first."""
        return list(np.argsort(-(self.skill + self.rng.normal(0, noise, self.n))))

    def team_order(self, noise=0.6):
        return list(np.argsort(-(self.team_skill + self.rng.normal(0, noise, self.teams))))

    def pick(self, candidates, weight=0.7):
        """A random candidate, better players more likely (kills, crates)."""
        c = np.array(candidates)
        w = np.exp(weight * self.skill[c])
        return int(self.rng.choice(c, p=w / w.sum()))


# ----------------------------------------------------------------------------------------------------------- the games

def sim_race_like(w, c, rounds, finish_rate):
    """TGTTOS and Race (Settings.placementPoints / top10Bonus / teamBonusPool)."""
    co = c.get('coins', {})
    f_ref, t_ref, r_ref = co.get('field-reference', 0), co.get('teams-reference', 0), co.get('rounds-reference', 0)
    first, step, mn = co.get('finish-first', 40), co.get('finish-step', 1), co.get('finish-minimum', 0)
    field_mode = str(first).strip().lower() == 'field'
    top10, team = co.get('top10-bonus', []), co.get('team-bonus', [])
    scale = r_ref / rounds if r_ref else 1.0
    out = np.zeros(w.n)
    for _ in range(rounds):
        order = w.order()
        fin = [p for p in order if w.rng.random() < finish_rate]
        for i, p in enumerate(fin):
            pl = i + 1
            f1 = w.n if field_mode else first
            idx = math.floor((pl - 1) * f_ref / w.n) if (f_ref and not field_mode) else pl - 1
            out[p] += jround(max(mn, f1 - idx * step) * scale)
            out[p] += jround(stretched(top10, f_ref, w.n, pl) * scale)
        pos = {p: i for i, p in enumerate(fin)}
        done = sorted([k for k in range(w.teams) if all(m in pos for m in w.members[k]) and len(w.members[k]) >= 2],
                      key=lambda k: max(pos[m] for m in w.members[k]))
        places = len(team) if not t_ref else (w.teams if len(team) >= t_ref else max(1, jround(len(team) * w.teams / t_ref)))
        for j, k in enumerate(done[:places]):
            pool = stretched(team, t_ref, w.teams, j + 1) * scale
            for m in w.members[k]:
                out[m] += jround(pool / 4)
    return out


def sim_acerace(w, c):
    co = c.get('coins', {})
    f_ref = co.get('field-reference', 0)
    first, step = co.get('finish-first', 400), co.get('finish-step', 10)
    placement = co.get('placement', [])
    cp, lap = co.get('checkpoint', 0), co.get('lap', 0)
    cps_per_lap, laps = 10, 2          # Clouds 2: 10 checkpoints a lap, 2 laps (the only map in rotation)
    out = np.zeros(w.n)
    order = w.order()
    fin = [p for p in order if w.rng.random() < 0.68]
    for i, p in enumerate(fin):
        pl = i + 1
        mp = 1 + math.floor((pl - 1) * f_ref / w.n) if f_ref else pl
        out[p] += max(0, first - step * (mp - 1)) + stretched(placement, f_ref, w.n, pl)
        out[p] += cp * cps_per_lap * laps + lap * (laps - 1)
    for p in order:
        if p in fin:
            continue
        reached = int(w.rng.integers(6, cps_per_lap * laps))      # non-finishers: 6-19 checkpoints (MCC 4: 17 average overall)
        out[p] += cp * reached + (lap if reached >= cps_per_lap else 0)
    return out


def elimination_round(w, kill_share, outlive, kill, on_death=None):
    """Players die one by one (worst first, team-correlated); returns (coins, death order, last team)."""
    out = np.zeros(w.n)
    score = 0.6 * w.skill + 0.4 * w.team_skill[w.team_of] + w.rng.normal(0, 0.8, w.n)
    alive = set(range(w.n))
    deaths = []
    while len({w.team_of[p] for p in alive}) > 1:
        victim = min(alive, key=lambda p: score[p])
        alive.discard(victim)
        deaths.append(victim)
        enemies = [p for p in alive if w.team_of[p] != w.team_of[victim]]
        if enemies and w.rng.random() < kill_share:
            out[w.pick(enemies)] += kill
        for p in alive:
            out[p] += outlive
    return out, deaths, alive


def team_places(w, deaths, alive):
    """Team placement: surviving team 1st, then by the time their last member died."""
    order = [w.team_of[next(iter(alive))]] if alive else []
    for p in reversed(deaths):
        k = w.team_of[p]
        if k not in order:
            order.append(k)
    return order


def sim_sg(w, c):
    co = c.get('coins', {})
    rounds = c.get('rounds', 3)
    div = rounds if co.get('scale-for-multi-round', True) and rounds > 1 else 1
    f_ref, t_ref = co.get('field-reference', 0), co.get('teams-reference', 0)
    oscale = (f_ref - 1) / (w.n - 1) if f_ref > 1 else 1.0
    tscale = w.teams / t_ref if t_ref else 1.0
    placement = co.get('placement', [])
    out = np.zeros(w.n)
    for _ in range(rounds):
        o, deaths, alive = elimination_round(w, 0.88, co.get('outlive', 3) / div * oscale, co.get('kill', 65) / div)
        out += o
        for j, k in enumerate(team_places(w, deaths, alive)):
            pool = full_table(placement, t_ref, w.teams, j + 1) / div
            out[w.members[k]] += pool / 4
        for _ in range(int(get(c, 'timings.crate-count', 4))):
            k = int(w.rng.choice(w.teams, p=np.exp(w.team_skill) / np.exp(w.team_skill).sum()))
            out[w.members[k]] += co.get('airdrop', 180) / div * tscale / 4
    return out


def sim_skybattle(w, c):
    co = c.get('coins', {})
    rounds = c.get('rounds', 3)
    f_ref, t_ref = co.get('field-reference', 0), co.get('teams-reference', 0)
    surv = co.get('survive-death', 2) * ((f_ref - 1) / (w.n - 1) if f_ref > 1 else 1)
    table = co.get('team-bonus', [])
    out = np.zeros(w.n)
    for _ in range(rounds):
        o, deaths, alive = elimination_round(w, 0.70, surv, co.get('kill', 40))
        out += o
        for p in alive:
            out[p] += co.get('alive-at-end', 50) / len(alive)
        for j, k in enumerate(team_places(w, deaths, alive)):
            out[w.members[k]] += full_table(table, t_ref, w.teams, j + 1) / 4
    return out


def sim_hitw(w, c):
    co = c.get('coins', {})
    rounds = c.get('rounds', 3)
    f_ref = co.get('field-reference', 0)
    outl = co.get('outlive', 2) * ((f_ref - 1) / (w.n - 1) if f_ref > 1 else 1)
    wall, placement = co.get('wall', 2), co.get('placement', [100, 70, 30])
    out = np.zeros(w.n)
    for _ in range(rounds):
        order = w.order()                          # best first
        walls_total = 26                           # ~13 walls survived per player per round (MCC 3-4)
        for i, p in enumerate(order):
            frac = 1 - i / w.n
            out[p] += wall * int(round(walls_total * frac))
            out[p] += outl * (w.n - 1 - i)         # outlives everyone below
        for i, v in enumerate(placement):
            out[order[i]] += v
    return out


def sim_rocketspleef(w, c):
    co = c.get('coins', {})
    rounds = c.get('rounds', 3)
    f_ref = co.get('field-reference', 0)
    outl = co.get('outlive', 3) * ((f_ref - 1) / (w.n - 1) if f_ref > 1 else 1)
    placement = co.get('placement', [])
    out = np.zeros(w.n)
    for _ in range(rounds):
        order = w.order()
        for i, p in enumerate(order):
            out[p] += outl * (w.n - 1 - i)
            out[p] += stretched(placement, f_ref, w.n, i + 1)
        for i in range(1, w.n):                     # each fall: 80% credited to a better player
            if w.rng.random() < 0.8:
                out[w.pick(order[:i])] += co.get('elimination', 10)
    return out


def sim_battlebox(w, c, bench=True):
    co = c.get('coins', {})
    t = w.teams
    slots = t + (t % 2)
    rounds = min(c.get('max-rounds', 9), max(slots - 1, 3))
    r_ref = co.get('rounds-reference', 0)
    sc = r_ref / rounds if r_ref else 1.0
    kill, win, draw, bye = (co.get(k, d) * sc for k, d in (('elimination', 15), ('round-win', 160), ('draw', 60), ('bye', 80)))
    out = np.zeros(w.n)
    lst = list(range(t)) + ([None] if t % 2 else [])
    for _ in range(rounds):
        for i in range(slots // 2):
            a, b = lst[i], lst[slots - 1 - i]
            if a is None or b is None:
                k = a if b is None else b
                out[w.members[k]] += bye / 4
                continue
            ma, mb = list(w.members[a]), list(w.members[b])
            size = min(len(ma), len(mb)) if bench else None
            if bench:
                ma = list(w.rng.permutation(ma))[:size]
                mb = list(w.rng.permutation(mb))[:size]
            pa = 1 / (1 + math.exp(-2 * (w.team_skill[a] - w.team_skill[b])))
            r = w.rng.random()
            for _k in range(w.rng.poisson(5.0 * max(len(ma), len(mb)) / 4)):
                side = ma if w.rng.random() < (0.6 if r < pa else 0.4) else mb
                out[w.pick(side)] += kill
            if r < 0.05:
                out[ma] += draw / 4; out[mb] += draw / 4
            elif r < pa:
                out[ma] += win / 4
            else:
                out[mb] += win / 4
        lst = [lst[0]] + [lst[-1]] + lst[1:-1]
    return out


def sim_meltdown(w, c):
    m = c.get('mcc15', {})
    co = m.get('coins', {})
    rounds = m.get('rounds', 3)
    t_ref, gw = co.get('teams-reference', 0), co.get('game-weight', 1.0)
    crate = co.get('crate', 10) * (w.teams / t_ref if t_ref else 1) * gw
    freeze = co.get('freeze', 25) * gw
    table = co.get('placement', [])
    out = np.zeros(w.n)
    ts = np.exp(0.8 * w.team_skill)
    for _ in range(rounds):
        mined = w.rng.multinomial(180, ts / ts.sum())      # ~180 crates mined a round on the Laboratory (MCC 4)
        for k in range(w.teams):
            out[w.members[k]] += mined[k] * crate / 4
        for _f in range(w.rng.poisson(4.9 * w.n / rounds)):
            p = w.pick(list(range(w.n)))
            out[p] += freeze * (0 if w.rng.random() < 0.44 else 1)   # 44% thawed = taken back (MCC 4: 63 of 143)
        torder = w.team_order()
        tab = [table[min(len(table) - 1, int(math.floor(i * len(table) / w.teams)))] for i in range(w.teams)] if t_ref else \
              [table[min(i, len(table) - 1)] for i in range(w.teams)]
        surv = 2                                          # ~2 teams alive at the end tie for 1st (MCC 4)
        tie = tab[0] if not surv else sum(tab[:surv]) / surv
        for j, k in enumerate(torder):
            pool = (tie if j < surv else tab[j]) * gw
            out[w.members[k]] += pool / 4
    return out


def sim_bingo(w, c):
    co = c.get('coins', {})
    tier = co.get('bingo-tier', [50])[0]
    pct = co.get('bingo-placement-percent', [100])
    l4, ll = co.get('bingo-line-first-4', 200), co.get('bingo-line-later', 100)
    out = np.zeros(w.n)
    claims = {}
    for k in range(w.teams):                                  # ~17 of 25 squares per team (MCC 2-4: 8..22)
        n_k = int(np.clip(round(17 + 3.5 * w.team_skill[k] / max(1e-9, w.team_skill.std() or 1) + w.rng.normal(0, 1.5)), 5, 25))
        diff = np.arange(25) / 25.0
        p = np.exp(-2.5 * diff); p /= p.sum()
        claims[k] = set(w.rng.choice(25, n_k, replace=False, p=p))
    for sq in range(25):
        who = [k for k in range(w.teams) if sq in claims[k]]
        who.sort(key=lambda k: -(w.team_skill[k] + w.rng.normal(0, 0.8)))
        for r, k in enumerate(who):
            pts = max(1, jround(tier * (pct[min(r + 1, len(pct)) - 1]) / 100.0))
            out[w.members[k]] += pts / 4
    lines = [[r * 5 + i for i in range(5)] for r in range(5)] + [[i * 5 + col for i in range(5)] for col in range(5)] + \
            [[i * 6 for i in range(5)], [4 + i * 4 for i in range(5)]]
    for k in range(w.teams):
        done = sum(1 for L in lines if all(s in claims[k] for s in L))
        out[w.members[k]] += (min(done, 4) * l4 + max(0, done - 4) * ll) / 4
    return out


# --------------------------------------------------------------------------------- real payouts (old system, mcc1-4.json)

GAME_IDS = {'tgttos': 'TGTTOS', 'race': 'Race', 'acerace': 'Ace Race', 'hungergames': 'Survival Games',
            'battlebox': 'Battle Box', 'mccskybattle': 'Sky Battle', 'hitw': 'Hole in the Wall',
            'rocketspleef': 'Rocket Spleef', 'bingo': 'Bingo', 'meltdown15': 'Meltdown',
            'parkourwarrior': 'Parkour Warrior', 'parkourtag': 'Parkour Tag', 'buildmart': 'Build Mart'}


def real_payouts():
    """{game id: [(event, {player: base coins}, {player: team})]} from the results files."""
    res = defaultdict(list)
    for f in sorted(glob.glob(os.path.join(RES, 'mcc*.json'))):
        d = json.load(open(f, encoding='utf-8'))
        ev = d.get('number')
        games = {g['index']: g for g in d['games']}
        per = defaultdict(lambda: defaultdict(float))
        team = defaultdict(dict)
        for p in d['payments']:
            g = games.get(p['game'])
            if not g:
                continue
            raw = p.get('raw')
            if raw is None:
                raw = p['coins'] / ((p.get('boost') or 1) * (p.get('nerf') or 1))
            per[p['game']][p['uuid']] += raw / (g.get('multiplier') or 1)
            team[p['game']][p['uuid']] = p.get('team')
        for gi, g in games.items():
            if per[gi]:
                res[g['id']].append((ev, dict(per[gi]), team[gi]))
    return res


# ------------------------------------------------------------------------------------------------- distribution metrics

def dist(values, teams=None):
    v = np.sort(np.asarray(values, float))[::-1]
    n = len(v)
    tot = v.sum() or 1
    top10 = v[:max(1, round(n * 0.10))].sum() / tot
    top25 = v[:max(1, round(n * 0.25))].sum() / tot
    med = float(np.median(v))
    p10 = float(np.percentile(v, 10))
    asc = v[::-1]
    gini = (2 * np.sum((np.arange(1, n + 1)) * asc) / (n * asc.sum()) - (n + 1) / n) if asc.sum() > 0 else 0
    out = dict(avg=v.mean(), top10=top10, top25=top25, top_med=v[0] / med if med else float('inf'),
               med_p10=med / p10 if p10 > 0 else float('inf'), gini=gini)
    if teams is not None:
        tv = [t for t in teams if t > 0]
        out['team'] = max(tv) / min(tv) if tv and min(tv) > 0 else float('inf')
    return out


def verdict(g):
    if g < 0.22: return 'flat'
    if g < 0.32: return 'moderately top-heavy'
    if g < 0.42: return 'top-heavy'
    return 'very top-heavy'


# ----------------------------------------------------------------------------------------------------------------- main

def games():
    tg, rc = cfg('McmTgttos'), cfg('McmRace')
    return [
        ('TGTTOS', 'tgttos', lambda w: sim_race_like(w, tg, tg.get('rounds', 9), 0.87)),
        ('Race', 'race', lambda w: sim_race_like(w, rc, rc.get('rounds', 8), 0.84)),
        ('Ace Race', 'acerace', lambda w: sim_acerace(w, cfg('McmAceRace'))),
        ('Survival Games', 'hungergames', lambda w: sim_sg(w, cfg('McmSurvivalGames'))),
        ('Battle Box', 'battlebox', lambda w: sim_battlebox(w, cfg('McmBattleBox'))),
        ('Sky Battle', 'mccskybattle', lambda w: sim_skybattle(w, cfg('McmSkyBattleMcc'))),
        ('Hole in the Wall', 'hitw', lambda w: sim_hitw(w, cfg('McmHoleInTheWall'))),
        ('Rocket Spleef', 'rocketspleef', lambda w: sim_rocketspleef(w, cfg('McmRocketSpleef'))),
        ('Bingo', 'bingo', lambda w: sim_bingo(w, cfg('McmBingo'))),
        ('Meltdown', 'meltdown15', lambda w: sim_meltdown(w, cfg('McmMeltdown'))),
    ]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--trials', type=int, default=200)
    ap.add_argument('--seed', type=int, default=20261215)
    ap.add_argument('--team-size', type=int, default=4)
    ap.add_argument('--players', default='20,30,40,50', help='player counts, e.g. 28 to compare with MCC 4')
    ap.add_argument('--rev', default=None, help='simulate the configs of a git revision (e.g. HEAD = before 2026-12-15)')
    a = ap.parse_args()
    global CONFIG_REV
    CONFIG_REV = a.rev
    Ns = [int(x) for x in a.players.split(',')]
    real = real_payouts()
    print(f'Target: {TARGET} base coins per player per game, band +/-{int(BAND * 100)}% '
          f'({int(TARGET * (1 - BAND))}-{int(TARGET * (1 + BAND))}). Teams of {a.team_size}, {a.trials} events per cell, seed {a.seed}.\n')
    rows, drows = [], []
    for name, gid, fn in games():
        cells, dcells = [], []
        for n in Ns:
            rng = np.random.default_rng(a.seed + n)
            allv, d_acc = [], defaultdict(float)
            for _ in range(a.trials):
                w = World(n, a.team_size, rng)
                v = fn(w)
                allv.append(v.mean())
                teams = [v[w.members[k]].sum() for k in range(w.teams)]
                for k, x in dist(v, teams).items():
                    d_acc[k] += x / a.trials
            cells.append(float(np.mean(allv)))
            dcells.append(d_acc)
        old = [np.mean(list(p.values())) for _, p, _ in real.get(gid, [])]
        rows.append((name, old[-1] if old else None, cells))
        drows.append((name, gid, dcells))
    for name, gid, n in (('Parkour Warrior', 'parkourwarrior', 0.8), ('Parkour Tag', 'parkourtag', 1.0)):
        ev = real.get(gid, [])
        vals = [np.mean(list(p.values())) * n for _, p, _ in ev[-2:]]
        rows.append((name + ' (real, N-independent)', np.mean(list(ev[-1][1].values())) if ev else None, [float(np.mean(vals))] * len(Ns)))

    print('AVERAGE BASE COINS PER PLAYER' + (f' (configs at git {CONFIG_REV})' if CONFIG_REV else ' (live configs)'))
    hdr = f'{"Game":40s} {"old (last event)":>16s} ' + ' '.join(f'{"N=" + str(n):>7s}' for n in Ns) + '  verdict'
    print(hdr)
    for name, old, cells in rows:
        ok = all(abs(c / TARGET - 1) <= BAND for c in cells)
        o = f'{old:16.0f}' if old else f'{"-":>16s}'
        print(f'{name:40s} {o} ' + ' '.join(f'{c:7.0f}' for c in cells) + ('  ok' if ok else '  OUT OF BAND'))

    src = f'configs at git {CONFIG_REV}' if CONFIG_REV else 'live configs'
    print(f'\nDISTRIBUTION ({src}, simulated; averages over the events)')
    print(f'{"Game":18s} {"N":>3s} {"top10%":>7s} {"top25%":>7s} {"top/med":>8s} {"med/p10":>8s} {"Gini":>6s} {"team1/last":>10s}  verdict')
    for name, gid, dc in drows:
        for n, d in zip(Ns, dc):
            print(f'{name:18s} {n:3d} {d["top10"]:7.0%} {d["top25"]:7.0%} {d["top_med"]:8.2f} {d["med_p10"]:8.2f} {d["gini"]:6.2f} '
                  f'{d["team"]:10.2f}  {verdict(d["gini"])}')
    print('\nDISTRIBUTION (old rules, real payouts mcc1-4.json)')
    print(f'{"Game":18s} {"event":>5s} {"N":>3s} {"top10%":>7s} {"top25%":>7s} {"top/med":>8s} {"med/p10":>8s} {"Gini":>6s} {"team1/last":>10s}  verdict')
    for gid, name in GAME_IDS.items():
        for ev, per, team in real.get(gid, []):
            tt = defaultdict(float)
            for u, x in per.items():
                tt[team.get(u)] += x
            d = dist(list(per.values()), list(tt.values()))
            print(f'{name:18s} {ev:5d} {len(per):3d} {d["top10"]:7.0%} {d["top25"]:7.0%} {d["top_med"]:8.2f} {d["med_p10"]:8.2f} '
                  f'{d["gini"]:6.2f} {d["team"]:10.2f}  {verdict(d["gini"])}')


if __name__ == '__main__':
    main()
