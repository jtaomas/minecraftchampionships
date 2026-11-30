import sys, os, glob, pickle
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bedrock as B, sst

db = sys.argv[1]
latest = {}
for f in sorted(glob.glob(os.path.join(db, '*.ldb'))):
    for k, seq, typ, v in sst.read_sst(f):
        if k not in latest or latest[k][0] < seq:
            latest[k] = (seq, typ, v)
for f in sorted(glob.glob(os.path.join(db, '*.log'))):
    if os.path.getsize(f) == 0: continue
    for k, v in B.read_log(f).items():
        latest[k] = (1 << 60, 1, v)
ents = []
for k, (seq, typ, v) in latest.items():
    if typ == 1 and k.startswith(b'actorprefix'):
        try: ents.extend(B.read_nbts(v))
        except Exception as e: print('bad', e)
print('keys', len(latest), 'ents', len(ents))
want = ('key_podium', 'treasure_chest', 'coin_stack', 'armor_podium', 'sand_blocks', 'sand_timer', 'start_button', 'creator_sands', 'hub_coin', 'floating_text')
sel = []
for e in ents:
    i = e.get('identifier', '')
    if any(i.endswith(w) for w in want):
        p = e['Pos']
        if 2090 < p[0] < 2230 and -10 < p[2] < 130:
            sel.append(e)
            if not i.endswith('coin_stack') and not i.endswith('sand_blocks'):
                print(i, [round(x, 2) for x in p], e.get('Rotation'), e.get('properties'), e.get('CustomName'))
import collections
print(collections.Counter(e['identifier'] for e in sel))
print(collections.Counter((e['identifier'], str(e.get('properties'))) for e in sel if e['identifier'].endswith('coin_stack')))
pickle.dump(sel, open(sys.argv[2], 'wb'))
