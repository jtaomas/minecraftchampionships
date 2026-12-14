"""Rebuild the per-round results detail of Sky Battle and Meltdown for an event that ran before those games reported it
(MCC 4, 2026-12-14), from the coin payment log in mcc<N>.json. Owner 2026-12-15: "fill in whatever's recoverable".

    python tools/mcc_results/recover_detail.py plugins/MinecraftMondayCore/results/mcc4.json [--write]

Without --write it only prints what it found. The detail gets "recovered": true; stats the log cannot tell
(damage, heaters, shatters, time alive, thaws) are left out instead of guessed.

Recoverable from the log:
- Meltdown: round ends (each round's "Placed #1"), team places per round, freezes per player ("You froze X!" paid to the
  freezer), times frozen (the X in it), coin crates per team ("Coin crate" pays the whole team, so not per player).
- Sky Battle: round ends (the "team placement" payout), team places, round winner, survivors ("round survived"), kills
  ("You eliminated X" paid to the killer), deaths and void deaths (each death pays every survivor once with the same
  reason and time, so a death is one distinct (time, reason)), void kills ("... fell out of the world whilst fighting Y").
"""
import json, re, sys
from datetime import datetime


def ms(t):
    return int(datetime.fromisoformat(t.replace('Z', '+00:00')).timestamp() * 1000)


def game(d, gid):
    return next((g for g in d['games'] if g['id'] == gid), None)


def player_rec(players, name, team):
    return players.setdefault(name, {'team': team})


def meltdown(d, names, team_of):
    g = game(d, 'meltdown15')
    if not g:
        return None
    pays = sorted((p for p in d['payments'] if p['game'] == g['index']), key=lambda p: p['t'])
    ends = [ms(p['t']) for p in pays if p['reason'] == 'Placed #1']
    ends = sorted(set(ends))
    if not ends:
        return None
    rounds, start = [], ms(g['start'])
    for i, end in enumerate(ends):
        inr = [p for p in pays if start <= ms(p['t']) <= end + 999]
        places, players = {}, {}
        for p in inr:
            m = re.match(r'Placed #(\d+)$', p['reason'])
            if m and p.get('team'):
                places[p['team']] = int(m.group(1))
        for p in inr:
            who = names.get(p['uuid'])
            if not who:
                continue
            r = player_rec(players, who, p.get('team') or team_of.get(who))
            m = re.match(r'You froze (\S+)!$', p['reason'])
            if m:
                r['freezes'] = r.get('freezes', 0) + 1
                v = player_rec(players, m.group(1), team_of.get(m.group(1)))
                v['frozen'] = v.get('frozen', 0) + 1
        for n, t in team_of.items():           # everyone who played shows, zeros included
            if t in places:
                r = player_rec(players, n, t)
                for k in ('freezes', 'frozen'):
                    r.setdefault(k, 0)
        # a crate pays every member of the team at the same moment, so the log only tells crates per TEAM (who mined it is unknown)
        crates = {}
        for t, team in {(p['t'], p.get('team')) for p in inr if p['reason'] == 'Coin crate' and p.get('team')}:
            crates[team] = crates.get(team, 0) + 1
        rounds.append({'start': start, 'map': 'Round %d' % (i + 1), 'places': places, 'players': players,
                       'teamStats': {t: {'crates': n} for t, n in crates.items()}})
        start = end + 1000
    return {'recovered': True, 'rounds': rounds}


DEATH = re.compile(r'^(\S+) (was slain by|was blown up|fell out of the world|fell from a high place|was caught by)')


def skybattle(d, names, team_of):
    g = game(d, 'mccskybattle')
    if not g:
        return None
    pays = sorted((p for p in d['payments'] if p['game'] == g['index']), key=lambda p: p['t'])
    ends = sorted(set(ms(p['t']) for p in pays if p['reason'].startswith('Sky Battle team placement')))
    if not ends:
        return None
    rounds, start = [], ms(g['start'])
    for i, end in enumerate(ends):
        inr = [p for p in pays if start <= ms(p['t']) <= end + 999]
        places, players, survivors = {}, {}, []
        for p in inr:
            m = re.match(r'Sky Battle team placement \((\d+)', p['reason'])
            if m and p.get('team'):
                places[p['team']] = int(m.group(1))
        for p in inr:
            who = names.get(p['uuid'])
            if who and p['reason'] == 'Sky Battle round survived' and who not in survivors:
                survivors.append(who)
            m = re.match(r'You eliminated (\S+)$', p['reason'])
            if who and m:
                r = player_rec(players, who, p.get('team') or team_of.get(who))
                r['kills'] = r.get('kills', 0) + 1
        deaths = sorted({(ms(p['t']), p['reason']) for p in inr if DEATH.match(p['reason'])})
        order = 0
        for _, reason in deaths:
            m = DEATH.match(reason)
            victim = m.group(1)
            order += 1
            v = player_rec(players, victim, team_of.get(victim))
            v['deaths'] = v.get('deaths', 0) + 1
            v.setdefault('elimOrder', order)
            if 'fell out of the world' in reason:
                v['voidDeaths'] = v.get('voidDeaths', 0) + 1
                k = re.search(r'whilst fighting (\S+)$', reason)
                if k:
                    r = player_rec(players, k.group(1), team_of.get(k.group(1)))
                    r['voidKills'] = r.get('voidKills', 0) + 1
        for n, t in team_of.items():
            if t in places:
                r = player_rec(players, n, t)
                for k in ('kills', 'deaths', 'voidDeaths', 'voidKills'):
                    r.setdefault(k, 0)
                r['survived'] = n in survivors
        winner = min(places, key=places.get) if places else None
        rounds.append({'start': start, 'map': 'Round %d' % (i + 1), 'places': places, 'winner': winner,
                       'survivors': survivors, 'players': players})
        start = end + 1000
    return {'recovered': True, 'rounds': rounds}


def main():
    path = sys.argv[1]
    d = json.load(open(path, encoding='utf-8'))
    names = {p['uuid']: p['name'] for p in d.get('players', [])}
    team_of = {p['name']: p.get('team') for p in d.get('players', []) if p.get('team')}
    out = {'meltdown15': meltdown(d, names, team_of), 'mccskybattle': skybattle(d, names, team_of)}
    changed = []
    for gid, det in out.items():
        if not det:
            print(gid, 'nothing recoverable'); continue
        g = game(d, gid)
        if g.get('detail') and not g['detail'].get('recovered'):
            print(gid, 'already has real detail - left alone'); continue
        print(gid, len(det['rounds']), 'rounds:', [(r['map'], sorted(r['places'].items(), key=lambda x: x[1])[:3]) for r in det['rounds']])
        g['detail'] = det
        changed.append(g)
    if '--write' in sys.argv and changed:
        # the core writes one game per line: replace only those lines so the rest of the file stays byte for byte
        lines = open(path, encoding='utf-8', newline='').read().split('\n')
        for g in changed:
            tag = '{"index":%d,"id":"%s"' % (g['index'], g['id'])
            i = next(i for i, l in enumerate(lines) if l.lstrip().startswith(tag))
            old = lines[i]
            end = old.rstrip('\r')
            comma = ',' if end.endswith(',') else ''
            lines[i] = old[:len(old) - len(old.lstrip())] + json.dumps(g, ensure_ascii=False, separators=(',', ':')) + comma \
                + ('\r' if old.endswith('\r') else '')
        open(path, 'w', encoding='utf-8', newline='').write('\n'.join(lines))
        print('written', path)


if __name__ == '__main__':
    main()
