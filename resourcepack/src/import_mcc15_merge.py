"""Stage 2: merge into the live zip, validate, write, copy sources, write docs."""
import json, os, sys, zipfile, hashlib, io, copy, shutil, time
sys.path.insert(0, os.path.dirname(__file__))
import import_mcc15 as S

LIVE = r'C:/Users/LeonS/Desktop/Mcc/plugins/MinecraftMondayCore/pack/BlockShowdown_Pack.zip'
REPO = r'C:/Users/LeonS/Desktop/Mcc'
DRY = '--write' not in sys.argv

def J(o): return json.dumps(o, indent=1, ensure_ascii=False).encode('utf-8')

# ---------- read live zip right now
raw0 = open(LIVE, 'rb').read(); h0 = hashlib.sha1(raw0).hexdigest()
zin = zipfile.ZipFile(io.BytesIO(raw0))
old = {i.filename: zin.read(i.filename) for i in zin.infolist()}
infos = {i.filename: i for i in zin.infolist()}
NEW = dict(S.OUT)       # new files
MOD = {}                # modified existing files
assert not (set(NEW) & set(old)), set(NEW) & set(old)

def jload(path):
    return json.loads(MOD[path] if path in MOD else old[path])

# ---------- sounds.json (minecraft ns): add mcc.* keys + mcc15.md.* mirrors
sj = json.loads(old['assets/minecraft/sounds.json'])
for k, v in S.MCC.items():
    assert k not in sj, k
    sj[k] = v
for k, v in S.MD.items():
    mk = 'mcc15.' + k
    assert mk not in sj, mk
    sj[mk] = copy.deepcopy(v)       # files are "mcc15:md/..." so they resolve across namespaces
MOD['assets/minecraft/sounds.json'] = J(sj)
NEW['assets/mcc15/sounds.json'] = J(S.MD)

# ---------- item models / CMD overrides
CMD = {}     # (base) -> list of (cmd, model, extra predicate dict)
def cmd(base, n, model, extra=None): CMD.setdefault(base, []).append((n, model, extra or {}))
ITEMS = []   # registry rows for items
def item_model(path, parent, texture, handheld=False):
    NEW[f'assets/mcc15/models/item/{path}.json'] = J({'parent': parent, 'textures': {'layer0': texture}})

# Meltdown kit
for st_, par in (('', 'minecraft:item/bow'), ('_pulling_0', 'minecraft:item/bow_pulling_0'), ('_pulling_1', 'minecraft:item/bow_pulling_1'), ('_pulling_2', 'minecraft:item/bow_pulling_2')):
    item_model(f'md/frost_bow{st_}', par, 'mcc15:item/md/frost_bow')
item_model('md/heater', 'minecraft:item/generated', 'mcc15:item/md/heater')
item_model('md/telepickaxe', 'minecraft:item/handheld', 'mcc15:item/md/telepickaxe')
item_model('md/telepickaxe_call', 'minecraft:item/handheld', 'mcc15:item/md/telepickaxe_call')
BOW = {}
BOWMODELS = lambda pre: [(pre, {}), (pre + '_pulling_0', {'pulling': 1}), (pre + '_pulling_1', {'pulling': 1, 'pull': 0.65}), (pre + '_pulling_2', {'pulling': 1, 'pull': 0.9})]
for mname, extra in BOWMODELS('md/frost_bow'): cmd('bow', 15101, f'mcc15:item/{mname}', extra)
cmd('campfire', 15102, 'mcc15:item/md/heater')
cmd('diamond_pickaxe', 15103, 'mcc15:item/md/telepickaxe')
cmd('stone_pickaxe', 15104, 'mcc15:item/md/telepickaxe_call')
S.REG += [dict(game='md', kind='item', key='mcc15:item/md/frost_bow', cmd=15101, base='bow', desc='FROST BOW (bow icon; draw states pulling_0/1/2 included). Original Bedrock icon "ft.fake_bow".'),
          dict(game='md', kind='item', key='mcc15:item/md/heater', cmd=15102, base='campfire', desc='HEATER item (ORIGINAL art - the Bedrock pack has no heater; modelled on rules_000204 frames)'),
          dict(game='md', kind='item', key='mcc15:item/md/telepickaxe', cmd=15103, base='diamond_pickaxe', desc='TELEPICKAXE, holder version (ORIGINAL art)'),
          dict(game='md', kind='item', key='mcc15:item/md/telepickaxe_call', cmd=15104, base='stone_pickaxe', desc='TELEPICKAXE, "right-click to call" version (grey, ORIGINAL art)')]
# Grid Runners
for st_, par in (('', 'minecraft:item/bow'), ('_pulling_0', 'minecraft:item/bow_pulling_0'), ('_pulling_1', 'minecraft:item/bow_pulling_1'), ('_pulling_2', 'minecraft:item/bow_pulling_2')):
    src = {'': 'bow_standby', '_pulling_0': 'bow_pulling_0', '_pulling_1': 'bow_pulling_1', '_pulling_2': 'bow_pulling_2'}[st_]
    item_model(f'gr/bow{st_}', par, f'mcc15:item/gr/{src}')
for mname, extra in BOWMODELS('gr/bow'): cmd('bow', 15201, f'mcc15:item/{mname}', extra)
S.REG.append(dict(game='gr', kind='item', key='mcc15:item/gr/bow', cmd=15201, base='bow', desc='target-room bow (same art in Sands of Time pack); draw states included'))
COLS = ['black', 'blue', 'brown', 'green', 'purple', 'red', 'white', 'yellow']
item_model('gr/brush_empty', 'minecraft:item/handheld', 'mcc15:item/gr/brush/empty'); cmd('brush', 15210, 'mcc15:item/gr/brush_empty')
S.REG.append(dict(game='gr', kind='item', key='mcc15:item/gr/brush_empty', cmd=15210, base='brush', desc='empty paintbrush'))
for i, c in enumerate(COLS):
    item_model(f'gr/brush_{c}', 'minecraft:item/handheld', f'mcc15:item/gr/brush/{c}'); cmd('brush', 15211 + i, f'mcc15:item/gr/brush_{c}')
    S.REG.append(dict(game='gr', kind='item', key=f'mcc15:item/gr/brush_{c}', cmd=15211 + i, base='brush', desc=f'{c} paintbrush'))
item_model('gr/egg', 'minecraft:item/generated', 'mcc15:item/gr/egg'); cmd('egg', 15220, 'mcc15:item/gr/egg')
item_model('gr/milk_bucket', 'minecraft:item/generated', 'mcc15:item/gr/milk_bucket'); cmd('milk_bucket', 15221, 'mcc15:item/gr/milk_bucket')
S.REG += [dict(game='gr', kind='item', key='mcc15:item/gr/egg', cmd=15220, base='egg', desc='cake-room egg'), dict(game='gr', kind='item', key='mcc15:item/gr/milk_bucket', cmd=15221, base='milk_bucket', desc='cake-room milk bucket')]
# SoT keys (staged): base trial_key
_tk = json.loads(open(f'{S.STAGED}/mcc15_sandsoftime/assets/minecraft/models/item/trial_key.json', 'rb').read()); _tk['overrides'] = []
NEW['assets/minecraft/models/item/trial_key.json'] = J(_tk)
for n, m in S.CMD_TRIAL_KEY.items(): cmd('trial_key', n, f'mcc15:item/{m}')
# display models (3D) on PAPER
base_n = {'md': 15300, 'gr': 15400, 'sot': 15500}
DISP = []
for m in S.MODELS:
    path = f"assets/mcc15/models/item/{m['name']}.json"
    NEW[path] = J(m['model'])
    n = base_n[m['game']]; base_n[m['game']] += 1
    cmd('paper', n, f"mcc15:item/{m['name']}")
    DISP.append((m, n))
    S.REG.append(dict(game=m['game'], kind='model', key=f"mcc15:item/{m['name']}", cmd=n, base='paper', desc=m['desc'], k=m['k'], notes=m['notes']))

# models/item/<base>.json merge
GEN = {'campfire': 'generated', 'diamond_pickaxe': 'handheld', 'stone_pickaxe': 'handheld', 'brush': 'handheld', 'egg': 'generated', 'milk_bucket': 'generated', 'trial_key': 'generated'}
for base, lst in CMD.items():
    p = f'assets/minecraft/models/item/{base}.json'
    if p in old: d = json.loads(old[p])
    elif p in NEW: d = json.loads(NEW.pop(p))
    else: d = {'parent': f'minecraft:item/{GEN[base]}', 'textures': {'layer0': f'minecraft:item/{base}'}}
    ov = d.setdefault('overrides', [])
    for n, model, extra in lst:
        pred = dict(extra); pred['custom_model_data'] = n
        # bow states: overrides must come after the generic ones (later wins) - appended already
        ov.append({'predicate': pred, 'model': model})
    if p in old: MOD[p] = J(d)
    else: NEW[p] = J(d)

# items/<base>.json (1.21.4+ item definitions) merge
def model_leaf(m): return {'type': 'minecraft:model', 'model': m}
for base, lst in CMD.items():
    p = f'assets/minecraft/items/{base}.json'
    # group by cmd
    groups = {}
    for n, model, extra in lst: groups.setdefault(n, []).append((model, extra))
    if p in old: d = json.loads(old[p])
    else: d = {'model': {'type': 'minecraft:range_dispatch', 'property': 'minecraft:custom_model_data', 'fallback': model_leaf(f'minecraft:item/{base}'), 'entries': []}}
    rd = d['model']
    if rd.get('property') != 'minecraft:custom_model_data': WARN = S.WARN.append('items/' + base + ' unexpected shape'); continue
    for n, ms in groups.items():
        if base == 'bow':
            by = {json.dumps(e, sort_keys=True): m for m, e in ms}
            plain = [m for m, e in ms if not e][0]
            pull = {tuple(sorted(e.items())): m for m, e in ms}
            m0 = pull[(('pulling', 1),)]; m1 = pull[(('pull', 0.65), ('pulling', 1))]; m2 = pull[(('pull', 0.9), ('pulling', 1))]
            leaf = {'type': 'minecraft:condition', 'property': 'minecraft:using_item', 'on_false': model_leaf(plain),
                    'on_true': {'type': 'minecraft:range_dispatch', 'property': 'minecraft:use_duration', 'scale': 0.05,
                                'entries': [{'threshold': 0.65, 'model': model_leaf(m1)}, {'threshold': 0.9, 'model': model_leaf(m2)}], 'fallback': model_leaf(m0)}}
        else:
            leaf = model_leaf(ms[0][0])
        rd.setdefault('entries', []).append({'threshold': float(n), 'model': leaf})
    rd['entries'].sort(key=lambda e: e['threshold'])
    (MOD if p in old else NEW)[p] = J(d)

# ---------- assemble + validate
final = {}
final.update(old); final.update(MOD); final.update(NEW)
errs = []
for n, b in final.items():
    if n.endswith('.json') or n.endswith('.mcmeta'):
        try: json.loads(b)
        except Exception as ex: errs.append(f'bad json {n}: {ex}')
names = set(final)
def tex_exists(ref):
    ns, _, pth = ref.partition(':') if ':' in ref else ('minecraft', '', ref)
    return f'assets/{ns}/textures/{pth}.png' in names
def model_exists(ref):
    ns, _, pth = ref.partition(':') if ':' in ref else ('minecraft', '', ref)
    return f'assets/{ns}/models/{pth}.json' in names
for n in NEW:
    if n.startswith('assets/mcc15/models/item/'):
        d = json.loads(final[n])
        for t in d['textures'].values():
            if not t.startswith('#') and not tex_exists(t): errs.append(f'{n}: missing texture {t}')
for n in list(NEW) + list(MOD):
    if '/models/item/' in n:
        for o in json.loads(final[n]).get('overrides', []):
            if not o['model'].startswith('minecraft:') and not model_exists(o['model']): errs.append(f'{n}: override model missing {o["model"]}')
    if n.startswith('assets/minecraft/items/'):
        pass
for n in ('assets/minecraft/sounds.json', 'assets/mcc15/sounds.json'):
    for k, v in json.loads(final[n]).items():
        for s in v['sounds']:
            nm = s if isinstance(s, str) else s['name']
            ns, _, pth = nm.partition(':') if ':' in nm else ('minecraft', '', nm)
            if f'assets/{ns}/sounds/{pth}.ogg' not in names: errs.append(f'{n}:{k} missing sound file {nm}')
# font
fj = json.loads(final['assets/mcc15/font/hud.json']); seen = set()
for p in fj['providers']:
    if p['type'] == 'bitmap':
        if not tex_exists(p['file'].replace('.png', '')): errs.append('font file missing ' + p['file'])
        for r in p['chars']:
            for c in r:
                if c in seen: errs.append('dup glyph ' + hex(ord(c)))
                seen.add(c)
    else:
        for c in p['advances']:
            if c in seen: errs.append('dup space ' + hex(ord(c)))
            seen.add(c)
used_other = set()
for n in old:
    if '/font/' in n and n.endswith('.json'):
        for p in json.loads(old[n])['providers']:
            for r in p.get('chars', []): used_other |= set(r)
            if p['type'] == 'space': used_other |= set(p['advances'])
clash = [hex(ord(c)) for c in seen if c in used_other and 0xE000 <= ord(c) < 0xF800]
if clash: errs.append('glyph codepoints clash with existing fonts: ' + ','.join(clash))
# existing entries untouched except the declared modified files
for n, b in old.items():
    if n not in MOD and final[n] != b: errs.append('changed ' + n)
if any('terracotta' in n.lower() for n in NEW) or any('terracotta' in n.lower() for n in MOD): errs.append('terracotta entry touched')
mono = sum(len(b) for b in final.values())
print('files', len(final), 'new', len(NEW), 'modified', sorted(MOD))
print('errors:', errs)
for w in S.WARN: print('WARN', w)
if errs: sys.exit(1)

if DRY:
    print('dry run; use --write'); sys.exit(0)

# ---------- write zip (re-check the live file first)
buf = io.BytesIO()
with zipfile.ZipFile(buf, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as zo:
    for i in zin.infolist():
        zi = zipfile.ZipInfo(i.filename, i.date_time); zi.compress_type = i.compress_type; zi.external_attr = i.external_attr; zi.create_system = i.create_system
        zo.writestr(zi, final[i.filename])
    for n in sorted(NEW):
        zi = zipfile.ZipInfo(n, (2026, 12, 1, 20, 0, 0)); zi.compress_type = zipfile.ZIP_DEFLATED; zi.external_attr = 0o644 << 16
        zo.writestr(zi, NEW[n])
data = buf.getvalue()
zipfile.ZipFile(io.BytesIO(data)).testzip()
cur = hashlib.sha1(open(LIVE, 'rb').read()).hexdigest()
if cur != h0:
    print('LIVE ZIP CHANGED during build; aborting. re-run.'); sys.exit(2)
tmp = LIVE + '.tmp_mcc15'
open(tmp, 'wb').write(data)
if hashlib.sha1(open(LIVE, 'rb').read()).hexdigest() != h0:
    os.remove(tmp); print('LIVE ZIP CHANGED; aborting'); sys.exit(2)
os.replace(tmp, LIVE)
print('WROTE', LIVE, len(data), 'bytes', hashlib.sha1(data).hexdigest())

# ---------- copy sources into resourcepack/pack (new files) and merge fragments
for n, b in NEW.items():
    dst = f'{REPO}/resourcepack/pack/{n}'
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    if os.path.exists(dst) and open(dst, 'rb').read() != b:
        dst = f'{REPO}/resourcepack/pack_merge_mcc15/{n}'; os.makedirs(os.path.dirname(dst), exist_ok=True)
    open(dst, 'wb').write(b)
for n, b in MOD.items():
    dst = f'{REPO}/resourcepack/pack_merge_mcc15/{n}'
    os.makedirs(os.path.dirname(dst), exist_ok=True); open(dst, 'wb').write(b)
json.dump({'reg': S.REG, 'missing': S.MISSING, 'warn': S.WARN}, open(os.path.join(os.path.dirname(__file__), 'reg.json'), 'w'), indent=1, default=str)
