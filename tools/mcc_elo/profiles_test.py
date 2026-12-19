"""Checks results/profiles.json (written by elo.py) against the results files. Run after elo.py:

    python tools/mcc_elo/elo.py
    python tools/mcc_elo/profiles_test.py

Hand-checked values (2026-12-19, base coins: no game multiplier, team boost or ELO nerf, the same way the results
page's individual standings rank):
  aFein  MCC 5: 11th of 38, 3004 coins, Red 3rd of 9;  MCC 1: 5th of 37, 3642 coins, Red 2nd of 10
  cwign  MCC 3: 1st of 33, 3968 coins, Yellow 2nd of 9
  LarkeyReal (one MCC): MCC 5 36th of 38, 427 coins, Pink 5th of 9, three games, none ranked
"""
import io
import json
import os
import sys
from contextlib import redirect_stdout

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import elo  # noqa: E402

RESULTS = elo.RESULTS
fails = []


def check(ok, msg):
    if not ok:
        fails.append(msg)


prof = json.load(open(os.path.join(RESULTS, 'profiles.json'), encoding='utf-8'))
by = {p['name'].lower(): p for p in prof['players']}


def mcc(name, ev):
    return [m for m in by[name.lower()]['mccs'] if m['event'] == ev][0]


# 1. hand-checked players
for name, ev, place, field, coins, team, tp, tc in [
        ('aFein', 5, 11, 38, 3004, 'Red', 3, 9), ('aFein', 1, 5, 37, 3642, 'Red', 2, 10),
        ('cwign', 3, 1, 33, 3968, 'Yellow', 2, 9), ('LarkeyReal', 5, 36, 38, 427, 'Pink', 5, 9)]:
    m = mcc(name, ev)
    got = (m['place'], m['field'], m['coins'], m['team'], m['teamPlace'], m['teamCount'])
    check(got == (place, field, coins, team, tp, tc), f'{name} MCC {ev}: {got} != {(place, field, coins, team, tp, tc)}')
lk = by['larkeyreal']
check(len(lk['mccs']) == 1 and len(lk['games']) == 3 and not any(g['ranked'] for g in lk['games']),
      'LarkeyReal: one MCC, three unranked games')
check(all(g['id'] != 'dodgebolt' or not g['ranked'] for p in prof['players'] for g in p['games']), 'Dodgebolt is never ranked')

# 2. every player of every MCC is there, and coins/places are base coins (no multiplier, boost or nerf)
ratings = json.load(open(os.path.join(RESULTS, 'ratings.json'), encoding='utf-8'))
hist = {p['uuid']: {h['event']: h for h in p['history']} for p in ratings['players']}
uu = {p['uuid']: p for p in prof['players']}
for e in prof['events']:
    d = json.load(open(os.path.join(RESULTS, f"mcc{e['number']}.json"), encoding='utf-8'))
    gbase = {}
    for g in d['games']:
        bc = elo.base_game_coins(d, g)
        if bc:
            gbase[g['id'] + str(g.get('map'))] = bc
    totals = {p['uuid']: sum(bc.get(p['uuid'], 0) for bc in gbase.values()) for p in d['players']}
    for p in d['players']:
        pr = uu.get(p['uuid'])
        if not pr:
            fails.append(f"MCC {e['number']}: {p['name']} missing")
            continue
        m = [x for x in pr['mccs'] if x['event'] == e['number']][0]
        check(m['coins'] == totals[p['uuid']], f"{p['name']} MCC {e['number']} coins: {m['coins']} != {totals[p['uuid']]}")
        check(m['place'] == elo.ordinal_place(totals, p['uuid']), f"{p['name']} MCC {e['number']} place: {m['place']} != {elo.ordinal_place(totals, p['uuid'])}")
        played = {g['id'] + str(g.get('map')): g['coins'] for g in m['games']}
        for k, bc in gbase.items():
            if p['uuid'] in bc:
                check(played.get(k) == bc[p['uuid']], f"{p['name']} MCC {e['number']} {k}: {played.get(k)} != {bc[p['uuid']]}")
        h = hist.get(p['uuid'], {}).get(e['number'])
        if h:
            check((m['rating'], m['change']) == (h['rating'], h['change']), f"{p['name']} MCC {e['number']} rating history")

# 3. order of games = average percentile, ranked first; every aggregate carries avgCoins (base coins)
for p in prof['players']:
    r = [g for g in p['games'] if g['ranked']]
    check(r == sorted(r, key=lambda g: -g['avgPct']), f"{p['name']}: games out of order")
    check(p['games'][:len(r)] == r, f"{p['name']}: an unranked game sits above a ranked one")
    check(all('avgCoins' in g and g['avgCoins'] >= 0 for g in p['games']), f"{p['name']}: avgCoins missing")
    check(all(g['mostCoins'] >= 0 and float(g['mostCoins']).is_integer() for g in p['games']), f"{p['name']}: mostCoins not base coins")

# 4. a profile failure is caught and printed, never raised
buf = io.StringIO()
with redirect_stdout(buf):
    elo.write_profiles({'players': None})
check('NOT written' in buf.getvalue(), 'write_profiles did not catch a failure')

size = os.path.getsize(os.path.join(RESULTS, 'profiles.json'))
check(size < 300_000, f'profiles.json is {size} bytes')

if fails:
    print('FAILED:\n  ' + '\n  '.join(fails[:40]))
    sys.exit(1)
print(f"profiles_test: OK ({len(prof['players'])} players, {size // 1024} KB)")
