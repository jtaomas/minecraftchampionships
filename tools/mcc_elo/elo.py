"""
MCC skill rating ("ELO") for team balancing. Owner request 2026-12-01.

Usage:
    python tools/mcc_elo/elo.py                 # rebuild ratings from every results/mcc<N>.json, write ratings.json + report
    python tools/mcc_elo/elo.py --teams FILE    # check a team list (json {"Team": ["name", ...]}) against the cap

Model (see README.md next to this file):
  * One overall rating per player, floor MIN (1000). MCC 1 seeded the field on 1000..3000; owner 2026-12-15: no ceiling
    after that, so the top player can keep gaining.
  * Per game, a player is judged on percentile results, never raw coins, so a 2.5x game and a 1x game weigh the same
    and our coin values can change without breaking ratings.
  * Each game has a team weight w (0 = pure individual, 1 = pure team). A player's game score is
        (1 - w) * (A_ind - E_ind)                       how you placed among all players vs how your rating expected
      + w * ((A_team - E_team) + L * (A_in - E_in))     how your team placed vs its expected place,
                                                        plus how you ranked inside your team vs your teammates
    A = actual percentile (0..1), E = expected percentile from ratings (Elo logistic, scale D).
    Strong team, team does fine, you score the least on it: the inside-team term pulls you down.
    Weak team that beats its expectation: everyone on it goes up, its best scorer the most.
  * Event change = K * average game score, capped per event: +-CAP_FAST for a player's first FAST_EVENTS MCCs (K_NEW,
    then K_FAST), +-CAP after that (K).
  * Zero-sum (owner 2026-12-04): every change in an event is then shifted by the same amount so the points gained equal
    the points lost (zero_sum). Only new players' starting 2000 and owner adjustments add points to the pool.
  * First event (no history): ratings are fitted to the event (repeated small updates until stable), then stretched so
    the best player sits at MAX and the worst at MIN. Later events only move ratings by the update above.
"""
import argparse, glob, json, math, os, re, statistics
from collections import Counter

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, '..', '..'))
RESULTS = os.path.join(ROOT, 'plugins', 'MinecraftMondayCore', 'results')

MIN, MAX = 1000, 3000
NEW_PLAYER = 2000          # first rating of someone new (a bit below the MCC 1 field mean 2275: unknown counts as average-minus)
D = 800                    # logistic scale: +800 rating = 10x the odds of out-placing someone
# owner 2026-12-01: big moves while a rating is still a guess, then steady. A player's first FAST_EVENTS MCCs move up to
# CAP_FAST (the first NEW_EVENTS of them at K_NEW, the rest at K_FAST); after that K and CAP (about half).
K_NEW, K_FAST, K = 1800, 1200, 600   # owner 2026-12-04: x2 (was 900, 600, 300), bigger swings per event
CAP_FAST, CAP = 1200, 600            # owner 2026-12-04: x2 (was 600, 300)
NEW_EVENTS, FAST_EVENTS = 1, 4   # a brand-new player's first MCC at K_NEW; MCC 1 players: MCC 2-4 at K_FAST, MCC 5+ at K
L_INSIDE = 0.4             # weight of "how you ranked inside your team"
INSIDE_DOWN = 0.5          # owner 2026-12-01: scoring lowest on a strong team costs only half as much as topping a team gains
ABSENT_PAYS, ABSENT_COINS = 2, 0.15   # in a game, at most 2 payments AND under 15% of the median player's coins = left / AFK: not counted
DROP_WORST_FROM = 8        # owner 2026-12-01 (outliers): with 8+ counted games a player's 2 worst games are dropped,
DROP_WORST = 2             # with 5-7 games the worst one (disconnects mid game, a crash-out, bad luck)
RANK_BLEND = 0.5           # seeding: 0 = straight stretch of the fit, 1 = evenly spaced by rank (more spread at the bottom)
MIN_GAMES_SOLID = 6        # fewer scored games in total = provisional

# team weight per game id: 0 = individual skill, 1 = team result. Unknown ids default to 0.5.
TEAM_WEIGHT = {
    'tgttos': 0.0, 'race': 0.0, 'acerace': 0.0, 'hitw': 0.0, 'rocketspleef': 0.0, 'parkourwarrior': 0.0,
    'hungergames': 0.4, 'skyblockle': 0.5, 'mccskybattle': 0.5, 'parkourtag': 0.5, 'wizardbattle': 0.4,
    'battlebox': 0.7, 'meltdown15': 0.8, 'dodgebolt': 1.0,
    'bingo': 1.0, 'lockout': 1.0, 'buildmart': 1.0, 'gridrunners': 1.0, 'gridrunners15': 1.0, 'gridrunnersmcc': 1.0,
    'sandsoftime15': 1.0, 'sandsoftime': 1.0, 'findthebutton': 0.0,
}
# how much each game counts toward a rating: team results say less about one player than solo results
GAME_WEIGHT = lambda w: 1.0 - 0.5 * w


def logistic(diff):
    return 1.0 / (1.0 + 10 ** (-diff / D))


def pct_ranks(values):
    """{key: percentile 0..1} with 1 = best, ties averaged; a single entry is 0.5."""
    keys = list(values)
    n = len(keys)
    if n <= 1:
        return {k: 0.5 for k in keys}
    order = sorted(keys, key=lambda k: values[k])
    out, i = {}, 0
    while i < n:
        j = i
        while j + 1 < n and values[order[j + 1]] == values[order[i]]:
            j += 1
        r = (i + j) / 2 / (n - 1)
        for k in order[i:j + 1]:
            out[k] = r
        i = j + 1
    return out


def short_team_boosts(d):
    """{(game index, team): factor} for teams whose coins carried the core's short-team bonus (x teams.size / team size).
    Not stored per payment, so it is measured: payments with a fixed amount for everyone ("Outlived X", "Survived a wall",
    "X was eliminated", ...) are compared with the usual amount for that exact reason. A team paid ~1.33x (or more) of the
    usual amount had the bonus; the factor is snapped to 4/3, 2 or 4."""
    amts = {}
    for p in d.get('payments', []):
        amts.setdefault((p.get('game'), p.get('reason')), []).append(p.get('coins', 0))
    base = {k: statistics.mode(v) for k, v in amts.items() if len(v) >= 5 and statistics.mode(v) > 0}
    ratios = {}
    for p in d.get('payments', []):
        b = base.get((p.get('game'), p.get('reason')))
        if b:
            ratios.setdefault((p.get('game'), p.get('team')), []).append(p.get('coins', 0) / b)
    out = {}
    for k, r in ratios.items():
        if len(r) < 8:
            continue
        m = statistics.median(r)
        if m >= 1.2:
            out[k] = min((4 / 3, 2.0, 4.0), key=lambda f: abs(f - m)) if m < 1.7 else min((2.0, 4.0), key=lambda f: abs(f - m))
    return out


def elo_nerfs(d):
    """{(game index, team): factor} of the ELO-cap coin nerf (owner 2026-12-07), exact: the core records "nerf" (0.9 = -10%)
    on every payment it reduced. Older events have none."""
    out = {}
    for p in d.get('payments', []):
        f = p.get('nerf')
        if f:
            out[(p.get('game'), p.get('team'))] = f
    return out


def load_events():
    files = sorted(glob.glob(os.path.join(RESULTS, 'mcc*.json')), key=lambda f: int(re.findall(r'\d+', os.path.basename(f))[0]))
    events = []
    for f in files:
        d = json.load(open(f, encoding='utf-8'))
        if d.get('placeholder'):
            continue   # results not in yet (e.g. MCC 3, 2026-12-11)
        names = {p['uuid']: p['name'] for p in d.get('players', [])}
        pays = {}
        for pay in d.get('payments', []):
            pays[(pay.get('game'), pay.get('uuid'))] = pays.get((pay.get('game'), pay.get('uuid')), 0) + 1
        boost = short_team_boosts(d)
        nerf = elo_nerfs(d)
        games, absent = [], []
        for g in d.get('games', []):
            pc = g.get('playerCoins') or {}
            pt = g.get('playerTeams') or {}
            if not pc or sum(pc.values()) <= 0:
                continue                                    # voided / unscored (Ace Race MCC 1, Dodgebolt)
            rc = g.get('playerRawCoins')
            if d.get('rawRecorded') and rc is not None:
                # owner 2026-12-09: the core records each player's exact raw coins (no team boost - short-team or the admin's
                # manual /mcm boost - and no ELO-cap nerf). Skill is rated on these only.
                players = {u: rc.get(u, 0) for u in pc if pt.get(u)}
            else:
                players = {u: c for u, c in pc.items() if pt.get(u)}
                # owner 2026-12-01: the core's short-team bonus (every coin x4/3 for a team of 3) says nothing about skill
                players = {u: c / boost.get((g.get('index'), pt[u]), 1.0) for u, c in players.items()}
                # owner 2026-12-07: the same for the ELO-cap nerf (a team over the cap earned fewer coins on purpose, not because it played worse)
                players = {u: c / nerf.get((g.get('index'), pt[u]), 1.0) for u, c in players.items()}
            # owner 2026-12-01: someone who left or went AFK shows up with almost no coins. A game where a player got far
            # fewer payments than the median player is not counted for them (it says nothing about their skill).
            cnt = {u: pays.get((g.get('index'), u), 0) for u in players}
            if players:
                med = statistics.median(players.values())
                for u in [u for u in players if cnt[u] <= ABSENT_PAYS and players[u] < ABSENT_COINS * med]:
                    absent.append({'game': g.get('index'), 'id': g['id'], 'name': names.get(u, u[:8]), 'coins': players[u]})
                    del players[u]
            # owner 2026-12-16: rate on BASE coins - also without the game multiplier (later games pay x1.5, x2...), the same
            # coins as the plaza top 10 and the results site's individual standings. Everyone in one game has the same multiplier.
            mult = g.get('multiplier') or 1.0
            players = {u: c / mult for u, c in players.items()}
            games.append({'id': g['id'], 'name': g.get('name', g['id']), 'coins': players,
                          'team': {u: pt[u] for u in players}})
        start = {}
        for g in d.get('games', []):                         # teams as they started the event
            for u, t in (g.get('playerTeams') or {}).items():
                start.setdefault(u, t)
        events.append({'number': d.get('number'), 'file': os.path.basename(f), 'names': names, 'games': games,
                       'start_teams': start, 'absent': absent})
    return events


def game_scores(game, R):
    """{uuid: score} for one game, score roughly in -1..1 (actual minus expected, mixed by team weight)."""
    w = TEAM_WEIGHT.get(game['id'], 0.5)
    coins, team = game['coins'], game['team']
    ps = list(coins)
    a_ind = pct_ranks(coins)
    teams = {}
    for u in ps:
        teams.setdefault(team[u], []).append(u)
    t_avg = {t: sum(coins[u] for u in m) / len(m) for t, m in teams.items()}
    a_team = pct_ranks(t_avg)
    t_rating = {t: sum(R[u] for u in m) / len(m) for t, m in teams.items()}
    out = {}
    for u in ps:
        others = [v for v in ps if v != u]
        e_ind = sum(logistic(R[u] - R[v]) for v in others) / len(others) if others else 0.5
        s = (1 - w) * (a_ind[u] - e_ind)
        if w > 0:
            t = team[u]
            rivals = [x for x in teams if x != t]
            e_team = sum(logistic(t_rating[t] - t_rating[x]) for x in rivals) / len(rivals) if rivals else 0.5
            mates = teams[t]
            inside = 0.0
            if len(mates) > 1:
                vals = [coins[m] for m in mates]
                mean = statistics.mean(vals)
                cv = statistics.pstdev(vals) / mean if mean > 0 else 0.0
                lam = L_INSIDE * min(1.0, cv / 0.25)      # fully shared payouts (all equal) say nothing about who carried
                if lam > 0:
                    a_in = pct_ranks({m: coins[m] for m in mates})[u]
                    e_in = sum(logistic(R[u] - R[m]) for m in mates if m != u) / (len(mates) - 1)
                    diff = a_in - e_in
                    inside = lam * (diff if diff > 0 else diff * INSIDE_DOWN)
            s += w * ((a_team[t] - e_team) + inside)
        out[u] = s
    return out


def event_deltas(ev, R, k_of, cap_of):
    per, count = {}, {}
    for g in ev['games']:
        gw = GAME_WEIGHT(TEAM_WEIGHT.get(g['id'], 0.5))
        for u, s in game_scores(g, R).items():
            per.setdefault(u, []).append((s, gw))
            count[u] = count.get(u, 0) + 1
    n_games = max(1, len(ev['games']))
    deltas = {}
    for u, lst in per.items():
        drop = DROP_WORST if len(lst) >= DROP_WORST_FROM else (1 if len(lst) >= 5 else 0)
        lst = sorted(lst, key=lambda x: x[0])[drop:]
        avg = sum(s * w for s, w in lst) / sum(w for _, w in lst)
        played = count[u] / n_games                       # left early = smaller change
        d = k_of(u) * avg * min(1.0, played * 1.25)
        c = cap_of(u)
        deltas[u] = max(-c, min(c, d))
    return deltas, count


def zero_sum(R, deltas, cap_of):
    """Owner 2026-12-04: rating points gained in an event = rating points lost. Dropping worst games, the softer
    inside-team penalty and different K per player all push the raw changes upward, so every player's change is shifted
    by the same amount s until the changes (after the per-event cap and the MIN floor) add up to 0."""
    if not deltas:
        return deltas

    def applied(s):
        out = {}
        for u, d in deltas.items():
            c = cap_of(u)
            out[u] = max(MIN, R[u] + max(-c, min(c, d + s))) - R[u]   # owner 2026-12-15: no 3000 ceiling (floor 1000 stays)
        return out

    span = 2 * max(cap_of(u) for u in deltas) + 1
    lo, hi = -span, span                                  # total(lo) <= 0 <= total(hi); total rises with s
    for _ in range(80):
        mid = (lo + hi) / 2
        if sum(applied(mid).values()) > 0:
            hi = mid
        else:
            lo = mid
    return applied((lo + hi) / 2)


def seed(ev):
    """Fit ratings to one event, then stretch best -> MAX, worst -> MIN."""
    ps = {u for g in ev['games'] for u in g['coins']}
    R = {u: 2000.0 for u in ps}
    for _ in range(400):
        d, _ = event_deltas(ev, R, lambda u: 40, lambda u: CAP_FAST)
        for u, x in d.items():
            R[u] += x
        m = statistics.mean(R.values())
        for u in R:
            R[u] += 2000 - m
    lo, hi = min(R.values()), max(R.values())
    stretch = (MAX - MIN) / (hi - lo) if hi > lo else 1.0
    rank = pct_ranks(R)
    return {u: MIN + (MAX - MIN) * ((1 - RANK_BLEND) * (r - lo) / (hi - lo if hi > lo else 1) + RANK_BLEND * rank[u])
            for u, r in R.items()}, stretch


def build():
    events = load_events()
    if not events:
        raise SystemExit('no results/mcc*.json')
    names, games_played, events_played = {}, {}, {}
    for ev in events:
        names.update(ev['names'])
    first = events[0]
    R, stretch = seed(first)
    history = {u: [{'event': first['number'], 'rating': round(r), 'change': None}] for u, r in R.items()}
    for g in first['games']:
        for u in g['coins']:
            games_played[u] = games_played.get(u, 0) + 1
    for u in R:
        events_played[u] = 1
    split_file = os.path.join(HERE, 'zero_sum_split.json')
    split = json.load(open(split_file, encoding='utf-8')) if os.path.isfile(split_file) else {}
    for ev in events[1:]:
        for g in ev['games']:
            for u in g['coins']:
                R.setdefault(u, NEW_PLAYER)
        k_of = lambda u: (K_NEW if events_played.get(u, 0) < NEW_EVENTS
                          else K_FAST if events_played.get(u, 0) < FAST_EVENTS else K)
        cap_of = lambda u: CAP_FAST if events_played.get(u, 0) < FAST_EVENTS else CAP
        deltas, counts = event_deltas(ev, R, k_of, cap_of)
        raw = deltas
        deltas = zero_sum(R, raw, cap_of)
        # owner 2026-12-14: tools/mcc_elo/zero_sum_split.json {"<event>": ["Team", ...]}. Those teams keep the change the
        # whole field gave them; everyone else is re-balanced among themselves to net zero, so one team's huge loss is
        # not handed out as gains to the rest (MCC 4: Pink lost ~500 each).
        keep_teams = set(split.get(str(ev['number']), []))
        if keep_teams:
            kept = {u for u in deltas if ev['start_teams'].get(u) in keep_teams}
            rest = zero_sum(R, {u: d for u, d in raw.items() if u not in kept}, cap_of)
            deltas = {u: (deltas[u] if u in kept else rest[u]) for u in deltas}
        for u, d in deltas.items():
            R[u] = R[u] + d
            events_played[u] = events_played.get(u, 0) + 1
            games_played[u] = games_played.get(u, 0) + counts[u]
            history.setdefault(u, []).append({'event': ev['number'], 'rating': round(R[u]), 'change': round(d)})
    # owner's own judgement on top of the data: tools/mcc_elo/adjustments.json {"name": +200, ...}, each capped at +-300
    adj_file = os.path.join(HERE, 'adjustments.json')
    adjust = {}
    if os.path.isfile(adj_file):
        raw = json.load(open(adj_file, encoding='utf-8'))
        by_name = {n.lower(): u for u, n in names.items()}
        for n, v in raw.items():
            u = by_name.get(n.lower())
            if u in R:
                adjust[u] = max(-300, min(300, float(v)))
                R[u] = max(MIN, R[u] + adjust[u])
    players = []
    for u, r in sorted(R.items(), key=lambda x: -x[1]):
        players.append({'uuid': u, 'name': names.get(u, u[:8]), 'rating': round(r),
                        'games': games_played.get(u, 0), 'events': events_played.get(u, 0),
                        'provisional': games_played.get(u, 0) < MIN_GAMES_SOLID, 'history': history.get(u, []),
                        'adjusted': round(adjust[u]) if u in adjust else None})
    # 'max' only scales the ratings page's bars now (no ceiling since 2026-12-15): the top rating or 3000
    return {'model': {'min': MIN, 'max': max(MAX, round(max(R.values()))), 'new_player': NEW_PLAYER, 'D': D, 'K': K, 'K_new': K_NEW, 'K_fast': K_FAST, 'cap': CAP, 'cap_fast': CAP_FAST,
                      'fast_events': FAST_EVENTS,
                      'team_weight': TEAM_WEIGHT, 'inside_weight': L_INSIDE, 'seed_stretch': stretch},
            'events': [e['number'] for e in events], 'players': players,
            'last_event_teams': {'event': events[-1]['number'], 'teams': last_teams(events[-1])},
            'not_counted': [dict(a, event=e['number']) for e in events for a in e['absent']]}


# ------------------------------------------------------------------ player profiles (owner 2026-12-18, glenaven.com/players.html)

NOT_RANKED = {'dodgebolt'}   # the final: two teams only, says nothing about a player's game


def ordinal_place(values, u):
    """1-based place of u among values {uuid: coins}, ties share the better place (1, 1, 3)."""
    return 1 + sum(1 for v in values.values() if v > values[u])


def base_game_coins(d, g, boosts=None, nerfs=None):
    """{uuid: base coins} for one game: no short-team/manual boost, no ELO-cap nerf and no event multiplier, rounded the
    same way as the results page's individual standings. Raw-recorded events (MCC 4+) are exact; older events are divided
    out by team."""
    pc = g.get('playerCoins') or {}
    if not pc or sum(pc.values()) <= 0:
        return {}                                           # voided / unscored (Ace Race MCC 1, Dodgebolt)
    mult = g.get('multiplier') or 1.0
    rc = g.get('playerRawCoins')
    if d.get('rawRecorded') and rc is not None:
        return {u: int(round(rc.get(u, 0) / mult)) for u in pc}
    if boosts is None:
        boosts = short_team_boosts(d)
    if nerfs is None:
        nerfs = elo_nerfs(d)
    pt = g.get('playerTeams') or {}
    out = {}
    for u, c in pc.items():
        f = boosts.get((g.get('index'), pt.get(u)), 1.0) * nerfs.get((g.get('index'), pt.get(u)), 1.0)
        out[u] = int(round(c / f / mult))
    return out


def build_profiles(ratings):
    """Per-player summary for the Players page, from every mcc<N>.json plus the ratings history. Coins are BASE coins:
    no short-team/manual boost, no ELO-cap nerf and no event multiplier. Games where a player left/AFK (the ELO absent
    rule) don't count towards their per-game averages."""
    files = sorted(glob.glob(os.path.join(RESULTS, 'mcc*.json')), key=lambda f: int(re.findall(r'\d+', os.path.basename(f))[0]))
    hist = {p['uuid']: {h['event']: h for h in p.get('history', [])} for p in ratings['players']}
    people, events, game_names, absent_cells = {}, [], {}, set()
    for f in files:
        d = json.load(open(f, encoding='utf-8'))
        if d.get('placeholder'):
            continue
        num = d.get('number')
        ps = d.get('players', [])
        teams = sorted(d.get('teams', []), key=lambda t: -t.get('total', 0))
        tplace = {}
        for t in teams:
            tplace.setdefault(t['name'], 1 + sum(1 for x in teams if x.get('total', 0) > t.get('total', 0)))
        boosts, nerfs = short_team_boosts(d), elo_nerfs(d)
        paycnt = Counter((p.get('game'), p.get('uuid')) for p in d.get('payments', []))
        games = []
        for g in d.get('games', []):
            coins = base_game_coins(d, g, boosts, nerfs)
            if not coins:
                continue
            med = statistics.median(coins.values())
            absent = {u for u in coins if paycnt[(g.get('index'), u)] <= ABSENT_PAYS and coins[u] < ABSENT_COINS * med}
            games.append({'id': g['id'], 'map': g.get('map'), 'coins': coins, 'absent': absent})
            game_names[g['id']] = g.get('name', g['id'])     # latest name wins
        totals = {p['uuid']: sum(g['coins'].get(p['uuid'], 0) for g in games) for p in ps}
        events.append({'number': num, 'date': (d.get('startTime') or '')[:10], 'players': len(ps), 'teams': len(teams)})
        for p in ps:
            u = p['uuid']
            pr = people.setdefault(u, {'uuid': u, 'name': p['name'], 'names': [], 'mccs': []})
            pr['name'] = p['name']                          # latest name wins
            if p['name'] not in pr['names']:
                pr['names'].append(p['name'])
            h = hist.get(u, {}).get(num)
            row = {'event': num, 'date': events[-1]['date'], 'team': p.get('team'),
                   'place': ordinal_place(totals, u), 'field': len(ps), 'coins': totals[u],
                   'teamPlace': tplace.get(p.get('team')), 'teamCount': len(teams),
                   'rating': h['rating'] if h else None, 'change': h['change'] if h else None, 'games': []}
            for g in games:
                if u not in g['coins']:
                    continue
                row['games'].append({'id': g['id'], 'map': g['map'], 'coins': g['coins'][u],
                                     'place': ordinal_place(g['coins'], u), 'field': len(g['coins'])})
                if u in g['absent']:
                    absent_cells.add((num, g['id'], u))
            pr['mccs'].append(row)
    rated = {p['uuid']: (i, p) for i, p in enumerate(ratings['players'], 1)}
    out = []
    for u, pr in people.items():
        agg = {}
        for m in pr['mccs']:
            for g in m['games']:
                if (m['event'], g['id'], u) in absent_cells:
                    continue                                # left / AFK: not counted for per-game averages
                a = agg.setdefault(g['id'], {'id': g['id'], 'plays': 0, 'pct': [], 'places': [], 'coins': [],
                                              'bestPlace': None, 'bestField': None, 'mostCoins': 0})
                a['plays'] += 1
                a['pct'].append((g['field'] - g['place']) / (g['field'] - 1) if g['field'] > 1 else 0.5)
                a['places'].append(g['place'])
                if a['bestPlace'] is None or g['place'] < a['bestPlace']:
                    a['bestPlace'], a['bestField'] = g['place'], g['field']
                a['coins'].append(g['coins'])
                a['mostCoins'] = max(a['mostCoins'], g['coins'])
        gl = []
        for a in agg.values():
            gl.append({'id': a['id'], 'plays': a['plays'],
                       'avgCoins': round(sum(a['coins']) / len(a['coins']), 1),
                       'avgPct': round(sum(a['pct']) / len(a['pct']), 4),
                       'avgPlace': round(sum(a['places']) / len(a['places']), 1),
                       'bestPlace': a['bestPlace'], 'bestField': a['bestField'], 'mostCoins': a['mostCoins'],
                       'ranked': a['plays'] >= 2 and a['id'] not in NOT_RANKED})
        gl.sort(key=lambda g: (not g['ranked'], -g['avgPct'], game_names.get(g['id'], g['id'])))
        rk = rated.get(u)
        out.append({'uuid': u, 'name': pr['name'], 'names': pr['names'],
                    'rating': rk[1]['rating'] if rk else None, 'rank': rk[0] if rk else None,
                    'provisional': rk[1]['provisional'] if rk else None,
                    'mccs': pr['mccs'], 'games': gl})
    out.sort(key=lambda p: (p['rank'] is None, p['rank'] or 0, p['name'].lower()))
    return {'events': events, 'gameNames': game_names, 'players': out}


def write_profiles(data):
    """Never lets a profile problem touch the ratings: ratings.json is already written when this runs."""
    try:
        prof = build_profiles(data)
        for path in (os.path.join(HERE, 'profiles.json'), os.path.join(RESULTS, 'profiles.json')):
            with open(path, 'w', encoding='utf-8', newline='\n') as f:
                json.dump(prof, f, separators=(',', ':'), ensure_ascii=False)
        print(f"profiles.json: {len(prof['players'])} players")
    except Exception as e:                                  # noqa: BLE001 - a profile failure must not stop the ratings
        print(f"profiles.json NOT written ({type(e).__name__}: {e}); ratings.json is fine")


def last_teams(ev):
    out = {}
    for u, t in ev['start_teams'].items():
        out.setdefault(t, []).append(ev['names'].get(u, u[:8]))
    return out


# ------------------------------------------------------------------ team cap

def team_cap(field_ratings):
    """Benchmark = field mean. A team may play together if its average is at most mean + MARGIN.
    MARGIN = the edge where the team would be expected to out-place an average team 60% of the time."""
    mean = statistics.mean(field_ratings)
    margin = D * math.log10(0.6 / 0.4)
    return mean, margin, mean + margin


def check_teams(teams, rating_of):
    field = [rating_of(p) for m in teams.values() for p in m]
    mean, margin, cap = team_cap(field)
    rows = []
    for t, m in teams.items():
        avg = statistics.mean(rating_of(p) for p in m)
        rows.append({'team': t, 'players': m, 'avg': round(avg), 'over': round(avg - cap), 'ok': avg <= cap})
    return {'field_mean': round(mean), 'margin': round(margin), 'cap': round(cap), 'teams': rows}


def rebalance(teams, rating_of, cap):
    """Fewest swaps that bring every team under the cap: repeatedly do the single 1-for-1 swap that most reduces the
    total excess over the cap (only swaps that involve an over-cap team)."""
    teams = {t: list(m) for t, m in teams.items()}
    avg = lambda m: statistics.mean(rating_of(p) for p in m)
    excess = lambda ts: sum(max(0.0, avg(m) - cap) for m in ts.values())
    moves = []
    for _ in range(40):
        cur = excess(teams)
        if cur <= 0:
            break
        best = None
        for t, m in teams.items():
            if avg(m) <= cap:
                continue
            for o, n in teams.items():
                if o == t:
                    continue
                for a in m:
                    for b in n:
                        m2 = [x if x != a else b for x in m]
                        n2 = [x if x != b else a for x in n]
                        trial = dict(teams); trial[t] = m2; trial[o] = n2
                        e = excess(trial)
                        if e < cur - 1e-9 and (best is None or e < best[0]):
                            best = (e, t, o, a, b, m2, n2)
        if best is None:
            break
        _, t, o, a, b, m2, n2 = best
        teams[t], teams[o] = m2, n2
        moves.append({'from': t, 'player': a, 'to': o, 'for': b})
    return teams, moves


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--teams', help='json {"Team": ["name", ...]} to check against the cap')
    args = ap.parse_args()
    data = build()
    out = os.path.join(HERE, 'ratings.json')
    json.dump(data, open(out, 'w', encoding='utf-8'), indent=1)
    json.dump(data, open(os.path.join(RESULTS, 'ratings.json'), 'w', encoding='utf-8'), indent=1)   # glenaven.com/elo.html
    by_name = {p['name'].lower(): p['rating'] for p in data['players']}
    field_mean = statistics.mean(by_name.values())
    rating_of = lambda n: by_name.get(n.lower(), NEW_PLAYER)
    write_profiles(data)
    print(f"{len(data['players'])} players rated from events {data['events']} -> {out}")
    for i, p in enumerate(data['players'], 1):
        print(f"{i:>2}. {p['name']:<18} {p['rating']:>5}  games {p['games']:>2}{'  provisional' if p['provisional'] else ''}")
    if args.teams:
        teams = json.load(open(args.teams, encoding='utf-8'))
        rep = check_teams(teams, rating_of)
        print(f"\nfield mean {rep['field_mean']}, cap {rep['cap']} (mean + {rep['margin']})")
        for r in sorted(rep['teams'], key=lambda r: -r['avg']):
            print(f"  {r['team']:<8} avg {r['avg']:>5}  {'OK' if r['ok'] else 'OVER by ' + str(r['over'])}  {', '.join(r['players'])}")
        new, moves = rebalance(teams, rating_of, rep['cap'])
        for mv in moves:
            print(f"  swap: {mv['player']} ({mv['from']}) <-> {mv['for']} ({mv['to']})")


if __name__ == '__main__':
    main()
