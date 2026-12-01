"""Switch the server between the EVENT map lineup and the TESTING lineup (every imported map and every game).

    python tools/map_profile.py status
    python tools/map_profile.py testing     # every imported map + every game in the menus
    python tools/map_profile.py event       # back to the lineup we play at the MCC (see tools/map_profiles/EVENT.md)

Restart the server after switching. What changes (owner 2026-12-01):
  * Ace Race / Race / TGTTOS maps parked in a `disabled/` folder are moved in (testing) or back out (event).
  * Core `hidden-games`: testing hides only the Decision Dome, so Wizard Battle, Sky Battle, Grid Runners, Sands of
    Time, Dodgebolt and the MCC 15 variants are all in the menus and map picker.
  * Parkour Warrior pool: testing = every imported course.
  * Core short-team-bonus: off in testing (solo testers would get x4), restored for the event.
  * Hunger Games keeps the 3 chosen maps in both profiles; Battle Box always rotates every arena (procedural + imported).
The event values are restored exactly from tools/map_profiles/event_state.json (written when switching to testing).
"""
import json, os, re, shutil, sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
P = os.path.join(ROOT, 'plugins')
STATE = os.path.join(ROOT, 'tools', 'map_profiles', 'event_state.json')

PARKED = [  # (folder with the active maps, its disabled sub-folder)
    ('McmAceRace/worlds', 'McmAceRace/worlds/disabled'),
    ('McmRace/imported', 'McmRace/imported/disabled'),
    ('McmTgttos/imported', 'McmTgttos/imported/disabled'),
]
CORE = 'MinecraftMondayCore/config.yml'
PW = 'McmParkourWarrior/config.yml'
TEST_HIDDEN = ['decisiondome']
HIDDEN_RE = re.compile(r'(?m)^hidden-games:[^\n]*\n((?:  - [^\n]*\n)*)')
POOL_RE = re.compile(r'(?m)^(  pool: )([^\n]*)$')
STB_RE = re.compile(r'(?m)^(  short-team-bonus: )(true|false)')


def rd(rel):
    return open(os.path.join(P, rel), encoding='utf-8').read()


def wr(rel, s):
    open(os.path.join(P, rel), 'w', encoding='utf-8', newline='').write(s)


def current():
    try:
        return json.load(open(STATE, encoding='utf-8')).get('profile', 'event')
    except FileNotFoundError:
        return 'event'


def to_testing():
    if current() == 'testing':
        print('already testing'); return
    state = {'profile': 'testing', 'moved': [], 'hidden': None, 'pool': None}
    for active, parked in PARKED:
        pd = os.path.join(P, parked)
        if not os.path.isdir(pd): continue
        for name in sorted(os.listdir(pd)):
            src, dst = os.path.join(pd, name), os.path.join(P, active, name)
            if os.path.exists(dst):
                print('skip (already active):', active + '/' + name); continue
            shutil.move(src, dst)
            state['moved'].append([active + '/' + name, parked + '/' + name])
            print('enabled', active + '/' + name)
    s = rd(CORE)
    m = HIDDEN_RE.search(s)
    state['hidden'] = m.group(1)
    s = s[:m.start(1)] + ''.join('  - %s\n' % g for g in TEST_HIDDEN) + s[m.end(1):]
    wr(CORE, s)
    print('hidden-games:', TEST_HIDDEN)
    s = rd(PW)
    m = POOL_RE.search(s)
    state['pool'] = m.group(2)
    maps = sorted(d for d in os.listdir(os.path.join(P, 'McmParkourWarrior/maps'))
                  if os.path.isfile(os.path.join(P, 'McmParkourWarrior/maps', d, 'course.txt')))
    s = s[:m.start(2)] + '[' + ', '.join(maps) + ']   # TESTING profile (tools/map_profile.py event restores the event pool)' + s[m.end(2):]
    wr(PW, s)
    print('Parkour Warrior pool:', maps)
    s = rd(CORE)  # owner 2026-12-01: no short-team bonus while testing (a solo tester would get x4)
    m = STB_RE.search(s)
    if m:
        state['short_team_bonus'] = m.group(2)
        wr(CORE, s[:m.start(2)] + 'false' + s[m.end(2):])
        print('short-team-bonus: false')
    os.makedirs(os.path.dirname(STATE), exist_ok=True)
    json.dump(state, open(STATE, 'w', encoding='utf-8'), indent=1)
    print('TESTING profile on. Restart the server.')


def to_event():
    if current() != 'testing':
        print('already event'); return
    state = json.load(open(STATE, encoding='utf-8'))
    for active, parked in state['moved']:
        src, dst = os.path.join(P, active), os.path.join(P, parked)
        if os.path.exists(src):
            os.makedirs(os.path.dirname(dst), exist_ok=True)
            shutil.move(src, dst)
            print('parked', parked)
    s = rd(CORE)
    m = HIDDEN_RE.search(s)
    wr(CORE, s[:m.start(1)] + state['hidden'] + s[m.end(1):])
    s = rd(PW)
    m = POOL_RE.search(s)
    wr(PW, s[:m.start(2)] + state['pool'] + s[m.end(2):])
    if state.get('short_team_bonus'):
        s = rd(CORE)
        m = STB_RE.search(s)
        if m: wr(CORE, s[:m.start(2)] + state['short_team_bonus'] + s[m.end(2):])
    json.dump({'profile': 'event'}, open(STATE, 'w', encoding='utf-8'), indent=1)
    print('EVENT profile on. Restart the server.')


if __name__ == '__main__':
    cmd = sys.argv[1] if len(sys.argv) > 1 else 'status'
    if cmd == 'testing': to_testing()
    elif cmd == 'event': to_event()
    else: print('profile:', current())
