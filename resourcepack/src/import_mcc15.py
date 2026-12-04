"""Stage 1: build the NEW files (no merging) into OUT/ (path -> bytes), and a registry for the docs.
Reads only from the Bedrock pack extract (data).  Run with python -I."""
import json, os, sys, glob, random, subprocess, shutil, math
from PIL import Image, ImageDraw

SRC = r'C:/Users/LeonS/Desktop/Mcc/game-plugins/research/mcc_archive/resource_pack/event/downloads'
MAIN = SRC + '/main_rp'
STAGED = r'C:/Users/LeonS/Desktop/Mcc/resourcepack/staged'
SCR = r'C:/Users/LeonS/AppData/Local/Temp/claude/3ce71e194a20101d/adb21d58-93cf-493d-abe5-7c5a160bc899/scratchpad/build'
FFMPEG = shutil.which('ffmpeg')

OUT = {}      # zip path -> bytes (new files)
REG = []      # registry rows
WARN = []

def rd(p): return open(p, 'rb').read()
def put(path, data):
    assert path not in OUT, path
    OUT[path] = data
def png_bytes(im):
    import io
    b = io.BytesIO(); im.save(b, 'PNG', optimize=True); return b.getvalue()

# ---------------------------------------------------------------- textures (copied 1:1)
def tex(game, src_rel, dst_rel, desc, root=MAIN):
    p = f'{root}/{src_rel}'
    if not os.path.exists(p):
        WARN.append('missing texture ' + src_rel); return
    put(f'assets/mcc15/textures/{dst_rel}.png', rd(p))
    REG.append(dict(game=game, kind='texture', key=f'mcc15:{dst_rel}', src=src_rel, desc=desc))

SKIP_WORDS = ('terracotta',)  # coordinator: leave terracotta alone
def tex_dir(game, src_dir, dst_dir, desc, root=MAIN, skip=()):
    for f in sorted(glob.glob(f'{root}/{src_dir}/*.png')):
        n = os.path.basename(f)[:-4]
        if any(w in n for w in SKIP_WORDS) or n in skip:
            WARN.append(f'skipped texture {src_dir}/{n} (terracotta rule or unused)'); continue
        tex(game, f'{src_dir}/{n}.png', f'{dst_dir}/{n}', desc, root)

# Meltdown
tex_dir('md', 'textures/blocks/md', 'block/md', 'Meltdown lab block texture (decor / block-display / item-display skins)')
tex('md', 'textures/entity/n/vanilla_mob/ice.png', 'entity/md/ice', 'frozen-player ice block (entity skin, used by model item/md/ice_*)')
tex('md', 'textures/particles/frozen_shatter.png', 'particle/md/frozen_shatter', 'ice shard sprite sheet (16x80, 5 frames) - reference; no custom particles on Java')
tex('md', 'textures/ui/n/game/meltdown.png', 'gui/game/meltdown', 'Meltdown game icon (16x16)')
tex('md', 'textures/items/fake_bow.png', 'item/md/frost_bow', 'Frost Bow icon')
# Grid Runners
tex_dir('gr', 'textures/blocks/gr', 'block/gr', 'Grid Runners block texture (glass, canvas)')
tex_dir('gr', 'textures/blocks/gr/painting', 'block/gr/painting', 'Painting-room colour block')
tex('gr', 'textures/entity/n/gr/giant_cake.png', 'entity/gr/giant_cake', 'giant cake entity skin')
tex('gr', 'textures/entity/n/gr/lost_pearl.png', 'entity/gr/lost_pearl', 'lost pearl entity skin')
tex('gr', 'textures/blocks/decorations/cake_slice.png', 'block/gr/cake_slice', 'cake slice skin (cake room)')
tex_dir('gr', 'textures/entity/n/gr/paint', 'entity/gr/paint', 'paint projectile skin per colour')
tex_dir('gr', 'textures/entity/n/gr/paint_pot', 'entity/gr/paint_pot', 'paint pot skin per colour')
tex_dir('gr', 'textures/entity/n/gr/paintbrush', 'entity/gr/paintbrush', 'paintbrush entity/held skin per colour (reference)')
tex_dir('gr', 'textures/items/gr/brush', 'item/gr/brush', 'paintbrush item icon per colour')
tex('gr', 'textures/items/gr/egg.png', 'item/gr/egg', 'cake-room egg item icon')
tex('gr', 'textures/items/gr/milk_bucket.png', 'item/gr/milk_bucket', 'cake-room milk bucket icon')
tex('gr', 'textures/ui/n/game/grid_runners.png', 'gui/game/grid_runners', 'Grid Runners game icon (16x16)')
tex('gr', 'textures/entity/arrows.png', 'entity/gr/arrows', 'arrow skin used in the target rooms (reference; arrow entity skin cannot be per-game on Java)', root=SRC + '/grid_runners_rp')
for n in ('bow_standby', 'bow_pulling_0', 'bow_pulling_1', 'bow_pulling_2'):
    tex('gr', f'textures/items/{n}.png', f'item/gr/{n}', 'target-room bow icon (identical in the Sands of Time pack)', root=SRC + '/grid_runners_rp')
# Sands of Time
tex_dir('sot', 'textures/blocks/sot', 'block/sot', 'Sands of Time temple block texture (a..t = wall/floor/pillar variants)')
tex('sot', 'textures/entity/n/sot/armor_podium.png', 'entity/sot/armor_podium', 'armour podium skin')
tex('sot', 'textures/entity/n/sot/coin_stack.png', 'entity/sot/coin_stack', 'coin (small/medium/large) skin')
tex('sot', 'textures/entity/n/sot/key_podium.png', 'entity/sot/key_podium', 'key podium skin')
tex('sot', 'textures/entity/n/sot/sand_blocks.png', 'entity/sot/sand_blocks', 'sand block pile skin')
tex('sot', 'textures/entity/n/sot/sand_timer.png', 'entity/sot/sand_timer', 'hourglass skin (512x512)')
tex('sot', 'textures/entity/n/sot/treasure_chest.png', 'entity/sot/treasure_chest', 'treasure chest skin (iron/gold/diamond/netherite)')
tex('sot', 'textures/particles/sandtimer_up.png', 'particle/sot/sandtimer_up', 'hourglass sand-up particle sprite (24x24) - reference')
tex('sot', 'textures/ui/n/game/sands_of_time.png', 'gui/game/sands_of_time', 'Sands of Time game icon (16x16)')
tex('sot', 'textures/ui/n/sand_timer.png', 'gui/sand_timer', 'hourglass HUD icon (16x16)')

# SoT keys: reuse the already-staged converted models/textures (same names the staged code expects)
st = f'{STAGED}/mcc15_sandsoftime/assets/mcc15'
for k in ('iron', 'gold', 'diamond', 'netherite'):
    put(f'assets/mcc15/textures/item/sot/key_{k}.png', rd(f'{st}/textures/item/sot/key_{k}.png'))
    put(f'assets/mcc15/models/item/sot_key_{k}.json', rd(f'{st}/models/item/sot_key_{k}.json'))
    REG.append(dict(game='sot', kind='item', key=f'mcc15:item/sot_key_{k}', cmd=15001 + ['iron', 'gold', 'diamond', 'netherite'].index(k), base='trial_key',
                    desc=f'{k} key (from staged conversion mcc15_sandsoftime)'))
CMD_TRIAL_KEY = {15001: 'sot_key_iron', 15002: 'sot_key_gold', 15003: 'sot_key_diamond', 15004: 'sot_key_netherite'}

# ---------------------------------------------------------------- geo -> Java model converter
def snap(a):
    a = max(-45, min(45, round(a / 22.5) * 22.5)); return a

def face_uvs(u, v, sx, sy, sz, tw, th, mirror):
    def uv(x, y, w, h, flipv=False):
        x1, y1, x2, y2 = x, y, x + w, y + h
        if flipv: y1, y2 = y2, y1
        if mirror: x1, x2 = x2, x1
        return [x1 * 16 / tw, y1 * 16 / th, x2 * 16 / tw, y2 * 16 / th]
    f = {
        'east': uv(u, v + sz, sz, sy), 'north': uv(u + sz, v + sz, sx, sy),
        'west': uv(u + sz + sx, v + sz, sz, sy), 'south': uv(u + 2 * sz + sx, v + sz, sx, sy),
        'up': uv(u + sz, v, sx, sz), 'down': uv(u + sz + sx, v, sx, sz, True)}
    if mirror: f['east'], f['west'] = f['west'], f['east']
    return f

def convert_geo(geo, texref, name):
    d = geo['description']; tw = d.get('texture_width', 16); th = d.get('texture_height', 16)
    els = []; notes = []
    for b in geo['bones']:
        bpiv = b.get('pivot', [0, 0, 0]); brot = b.get('rotation')
        for c in b.get('cubes', []):
            o = c['origin']; s = c['size']; inf = c.get('inflate', b.get('inflate', 0))
            fr = [o[0] - inf, o[1] - inf, o[2] - inf]; to = [o[0] + s[0] + inf, o[1] + s[1] + inf, o[2] + s[2] + inf]
            e = {'from': fr, 'to': to}
            rot = c.get('rotation'); piv = c.get('pivot', bpiv)
            if not rot and brot: rot, piv = brot, bpiv
            exact = None
            if rot and any(abs(x) > 0.01 for x in rot):
                nz = [i for i in range(3) if abs(rot[i]) > 0.01]
                ax = max(range(3), key=lambda i: abs(rot[i]))
                if len(nz) > 1: notes.append('multi-axis rotation reduced to one axis')
                a_raw = rot[ax]
                a_j = a_raw if ax == 2 else -a_raw   # bedrock x/y rotations are negated vs Java
                if len(nz) == 1 and abs(a_raw) >= 67.5 and abs(a_raw / 90 - round(a_raw / 90)) < 0.02:
                    exact = (ax, a_j, piv)
                else:
                    ang = snap(a_j)
                    if abs(ang) < 1: notes.append(f'rotation {rot} dropped (<11 deg)')
                    else:
                        e['rotation'] = {'angle': ang, 'axis': 'xyz'[ax], 'origin': list(piv)}
                        if ang != a_j: notes.append(f'rotation {a_raw} approximated as {ang}')
            uv = c.get('uv', [0, 0])
            if isinstance(uv, dict):
                faces = {}
                for fn, fd in uv.items():
                    ux, uy = fd['uv']; w, h = fd.get('uv_size', [0, 0])
                    faces[fn] = [ux * 16 / tw, uy * 16 / th, (ux + w) * 16 / tw, (uy + h) * 16 / th]
            else:
                faces = face_uvs(uv[0], uv[1], int(s[0]), int(s[1]), int(s[2]), tw, th, c.get('mirror', b.get('mirror', False)))
            e['faces'] = {k: {'uv': [round(x, 4) for x in v], 'texture': '#0'} for k, v in faces.items()}
            if exact:
                ax, a_j, piv = exact
                th_ = math.radians(a_j); cs, sn = round(math.cos(th_)), round(math.sin(th_))
                def rp(p):
                    q = [p[0] - piv[0], p[1] - piv[1], p[2] - piv[2]]; i1, i2 = [(1, 2), (2, 0), (0, 1)][ax]
                    r = list(q); r[i1] = q[i1] * cs - q[i2] * sn; r[i2] = q[i1] * sn + q[i2] * cs
                    return [r[0] + piv[0], r[1] + piv[1], r[2] + piv[2]]
                p1 = rp(e['from']); p2 = rp(e['to'])
                e['from'] = [min(p1[i], p2[i]) for i in range(3)]; e['to'] = [max(p1[i], p2[i]) for i in range(3)]
                NRM = {'east': (1, 0, 0), 'west': (-1, 0, 0), 'up': (0, 1, 0), 'down': (0, -1, 0), 'north': (0, 0, -1), 'south': (0, 0, 1)}
                INV = {v: k for k, v in NRM.items()}
                nf = {}
                for fn, fv in e['faces'].items():
                    n0 = NRM[fn]; i1, i2 = [(1, 2), (2, 0), (0, 1)][ax]; r = list(n0)
                    r[i1] = n0[i1] * cs - n0[i2] * sn; r[i2] = n0[i1] * sn + n0[i2] * cs
                    nf[INV[tuple(round(x) for x in r)]] = fv
                e['faces'] = nf
                notes.append('90/180 deg part rotated exactly; its texture may be turned (check in game)')
            els.append(e)
    # shift to Java block space (+8 on x,z) and fit into -16..32
    for e in els:
        for k in ('from', 'to'):
            e[k][0] += 8; e[k][2] += 8
        if 'rotation' in e:
            e['rotation']['origin'][0] += 8; e['rotation']['origin'][2] += 8
    lo = [min(min(e['from'][i], e['to'][i]) for e in els) for i in range(3)]
    hi = [max(max(e['from'][i], e['to'][i]) for e in els) for i in range(3)]
    k = 1.0
    for i in range(3):
        for val in (lo[i], hi[i]):
            if val < -16 or val > 32:
                # scale about (8,0,8)
                c0 = 0 if i == 1 else 8
                lim = -16 if val < -16 else 32
                k = min(k, abs(lim - c0) / abs(val - c0))
    if k < 1.0:
        k = math.floor(k * 1000) / 1000
        for e in els:
            for kk in ('from', 'to'):
                for i in range(3):
                    c0 = 0 if i == 1 else 8
                    e[kk][i] = c0 + (e[kk][i] - c0) * k
            if 'rotation' in e:
                for i in range(3):
                    c0 = 0 if i == 1 else 8
                    e['rotation']['origin'][i] = c0 + (e['rotation']['origin'][i] - c0) * k
        notes.append(f'model shrunk by factor {k} to fit the 48-unit limit; scale the ItemDisplay by {round(1 / k, 3)} to restore real size')
    for e in els:
        for kk in ('from', 'to'):
            e[kk] = [round(x, 4) for x in e[kk]]
        if 'rotation' in e: e['rotation']['origin'] = [round(x, 4) for x in e['rotation']['origin']]
        # from must be <= to
        for i in range(3):
            if e['from'][i] > e['to'][i]: e['from'][i], e['to'][i] = e['to'][i], e['from'][i]
    model = {'textures': {'0': texref, 'particle': texref}, 'elements': els,
             'display': {'gui': {'rotation': [30, 225, 0], 'scale': [0.6, 0.6, 0.6]}, 'fixed': {'scale': [1, 1, 1]},
                         'head': {'translation': [0, -8, 0]}}}
    return model, k, sorted(set(notes))

MODELS = []   # (game, name, model json, notes, k, desc)
def geo_model(game, geo_rel, ident_filter, name, texdst, desc, root=MAIN, expect_png=None):
    p = f'{root}/{geo_rel}'
    if not os.path.exists(p): WARN.append('missing geo ' + geo_rel); return
    d = json.load(open(p))
    geos = d['minecraft:geometry']
    g = [x for x in geos if ident_filter is None or x['description']['identifier'].endswith(ident_filter)]
    if not g: WARN.append(f'no geo {ident_filter} in {geo_rel}'); return
    m, k, notes = convert_geo(g[0], f'mcc15:{texdst}', name)
    MODELS.append(dict(game=game, name=name, model=m, k=k, notes=notes, desc=desc, geo=geo_rel))

M = 'models/blocks/md/'
geo_model('md', M + 'wood_crate.geo.json', None, 'md/coin_crate', 'block/md/wood_crate', 'COIN CRATE (wooden crate; 10-coin crate, capture/core crate skin)')
geo_model('md', M + 'md_barrel.geo.json', None, 'md/barrel', 'block/md/md_barrel', 'lab barrel decor')
geo_model('md', M + 'melt_spawner.geo.json', None, 'md/melt_spawner', 'block/md/melt_spawner', 'melting-machine decor (spawner)')
geo_model('md', M + 'rotating_light_off.geo.json', None, 'md/alarm_light_off', 'block/md/rotating_light_off', 'rotating alarm light (idle)')
geo_model('md', M + 'rotating_light.geo.json', None, 'md/alarm_light_on', 'block/md/rotating_light_off', 'rotating alarm light geometry (the "on" art is a 128x1152 animation strip - see textures/block/md/rotating_light_on.png)')
geo_model('md', M + 'exit_a.geo.json', None, 'md/exit_a', 'block/md/exit_a', 'EXIT sign A (doors / girders)')
geo_model('md', M + 'exit_b.geo.json', None, 'md/exit_b', 'block/md/exit_b', 'EXIT sign B')
geo_model('md', M + 'exit_small.geo.json', None, 'md/exit_small', 'block/md/exit_small', 'small exit sign')
geo_model('md', M + 'office_chair.geo.json', None, 'md/office_chair', 'block/md/office_chair', 'office chair decor')
geo_model('md', 'models/entity/vanilla_mob/ice.geo.json', 'tall_ice', 'md/ice_tall', 'entity/md/ice', 'FROZEN PLAYER ICE BLOCK (1x2 tall shell, 16x27x16) - put on an ItemDisplay over the frozen player')
geo_model('md', 'models/entity/vanilla_mob/ice.geo.json', 'wide_ice', 'md/ice_wide', 'entity/md/ice', 'wide ice block (frozen mobs)')
geo_model('gr', 'models/entity/gr/giant_cake.geo.json', None, 'gr/giant_cake', 'entity/gr/giant_cake', 'giant cake')
geo_model('gr', 'models/entity/gr/lost_pearl.geo.json', None, 'gr/lost_pearl', 'entity/gr/lost_pearl', 'lost pearl')
geo_model('gr', 'models/blocks/decorations/cake_slice.geo.json', None, 'gr/cake_slice', 'block/gr/cake_slice', 'cake slice')
for c in ('black', 'blue', 'brown', 'green', 'purple', 'red', 'white', 'yellow'):
    geo_model('gr', 'models/entity/gr/paint_pot.geo.json', None, f'gr/paint_pot_{c}', f'entity/gr/paint_pot/{c}', f'{c} paint pot')
    geo_model('gr', 'models/entity/gr/paint_projectile.geo.json', None, f'gr/paint_blob_{c}', f'entity/gr/paint/proj_{c}', f'{c} paint blob (projectile)')
E_ = 'models/entity/sot/'
for m_ in ('iron', 'gold', 'diamond', 'netherite'):
    geo_model('sot', E_ + f'treasure_chest/{m_}.geo.json', None, f'sot/chest_{m_}', 'entity/sot/treasure_chest', f'{m_} treasure chest')
    geo_model('sot', E_ + f'key_podium/{m_}.geo.json', None, f'sot/key_podium_{m_}', 'entity/sot/key_podium', f'{m_} key podium')
for p_ in ('boots', 'chestplate', 'leggings'):
    geo_model('sot', E_ + f'armor/{p_}.geo.json', None, f'sot/armor_{p_}', 'entity/sot/armor_podium', f'armour podium piece: {p_}')
for s_ in ('small', 'medium', 'large'):
    geo_model('sot', E_ + f'{s_}_coin.geo.json', None, f'sot/coin_{s_}', 'entity/sot/coin_stack', f'{s_} gold coin pile')
geo_model('sot', E_ + 'sand_blocks.geo.json', None, 'sot/sand_blocks', 'entity/sot/sand_blocks', 'sand block pile')
geo_model('sot', E_ + 'sand_timer.geo.json', None, 'sot/hourglass', 'entity/sot/sand_timer', 'HOURGLASS (sand timer), 67 cubes')
geo_model('sot', 'models/blocks/sot_flower.geo.json', None, 'sot/flower', 'block/sot/flower', 'temple flower decor')

# ---------------------------------------------------------------- sounds
def ff(args):
    r = subprocess.run([FFMPEG, '-v', 'error', '-y'] + args, capture_output=True, text=True)
    if r.returncode: WARN.append('ffmpeg: ' + r.stderr[:200])

SND = {}  # sound event data fragments
def snd_copy(src_rel, dst):
    p = f'{MAIN}/sounds/{src_rel}.ogg'
    if not os.path.exists(p): WARN.append('missing sound ' + src_rel); return False
    put(dst, rd(p)); return True

# --- Meltdown : namespace mcc15, keys md.*
MD = {}  # key -> dict(files=[names], stream)
def md_sound(key, src_list, desc, stream=False, vol=None):
    names = []
    for s in src_list:
        n = os.path.basename(s)
        if snd_copy(s, f'assets/mcc15/sounds/md/{n}.ogg'): names.append(f'mcc15:md/{n}')
    entry = {'sounds': [({'name': n, 'stream': True, 'volume': vol or 1.0} if stream else n) for n in names]}
    MD[key] = entry
    REG.append(dict(game='md', kind='sound', key=f'mcc15:{key}', files=names, desc=desc, stream=stream))

md_sound('md.meltdown_entrance', ['md/meltdown_entrance'], 'team entrance / round-release sting (8.5 s, stereo, UI-style)')
md_sound('md.meltdown_alarm_start', ['md/meltdown_alarm_start'], 'alarm start when a room begins to melt (8 s)')
md_sound('md.meltdown_alarm_loop', ['md/meltdown_alarm_loop'], 'looping meltdown alarm bed (7 s; replay every 7 s)')
md_sound('md.meltdown_frozen', ['md/meltdown_frozen'], 'you were frozen / team lockout sting (4.75 s)')
md_sound('md.freeze_bow_hit', ['md/freeze_bow_hit'], 'frost-arrow hit freezes a target (2.5 s)')
md_sound('md.freeze_bow_fire', ['md/freeze_bow_fire1', 'md/freeze_bow_fire2', 'md/freeze_bow_fire3'], 'frost bow shot (3 random variants, mono)')
md_sound('md.enemy_shatter', ['md/enemy_shatter'], 'frozen target shatters (2.6 s)')
md_sound('md.enemy_spawn', ['md/enemy_spawn'], 'mob spawn (PvE meltdown only)')
md_sound('md.room_clear', ['md/room_clear'], 'room cleared / survived stinger (6.8 s)')
md_sound('md.music', ['md/music/music_md'], 'Meltdown game music (300 s, streamed)', stream=True, vol=0.8)
# mono downmixes for positional playback (stereo files ignore distance on Java)
for n in ('freeze_bow_hit', 'enemy_shatter'):
    tmp = f'{SCR}/{n}_mono.ogg'
    ff(['-i', f'{MAIN}/sounds/md/{n}.ogg', '-ac', '1', '-c:a', 'libvorbis', '-q:a', '5', tmp])
    put(f'assets/mcc15/sounds/md/{n}_mono.ogg', rd(tmp))
MD['md.freeze_hit_3d'] = {'sounds': ['mcc15:md/freeze_bow_hit_mono']}
MD['md.shatter_3d'] = {'sounds': ['mcc15:md/enemy_shatter_mono']}
REG.append(dict(game='md', kind='sound', key='mcc15:md.freeze_hit_3d', files=['mcc15:md/freeze_bow_hit_mono'], desc='mono version of freeze_bow_hit: use with world.playSound(location) so other players hear it from the right place'))
REG.append(dict(game='md', kind='sound', key='mcc15:md.shatter_3d', files=['mcc15:md/enemy_shatter_mono'], desc='mono version of enemy_shatter for positional playback'))
# friendly aliases (same files, no extra bytes)
for al, tgt, d in (('md.freeze', 'md.freeze_bow_hit', 'alias of md.freeze_bow_hit'), ('md.shatter', 'md.enemy_shatter', 'alias of md.enemy_shatter'),
                   ('md.alarm', 'md.meltdown_alarm_start', 'alias of md.meltdown_alarm_start'), ('md.frozen', 'md.meltdown_frozen', 'alias of md.meltdown_frozen'),
                   ('md.entrance', 'md.meltdown_entrance', 'alias of md.meltdown_entrance')):
    MD[al] = json.loads(json.dumps(MD[tgt]))
    REG.append(dict(game='md', kind='sound', key=f'mcc15:{al}', files=MD[tgt]['sounds'], desc=d))

# --- Grid Runners / Sands of Time : namespace minecraft, keys mcc.gr.* / mcc.sot.* / mcc.music.* (matches existing live pack + game code)
MCC = {}
def mcc_sound(game, key, files, desc, stream=False, vol=None):
    names = []
    for src_rel, dst in files:
        if snd_copy(src_rel, f'assets/minecraft/sounds/{dst}.ogg'): names.append(dst)
    ent = {'sounds': [({'name': n, 'stream': True, 'volume': vol or 1.0} if stream else (n if vol is None else {'name': n, 'volume': vol})) for n in names]}
    MCC[key] = ent
    REG.append(dict(game=game, kind='sound', key=key, files=names, desc=desc, stream=stream))

mcc_sound('gr', 'mcc.gr.room_beast', [('gr/room_beast', 'mcc/gr/room_beast')], 'banner sting when the Beasts room is entered/started (1.7 s)')
mcc_sound('gr', 'mcc.gr.room_cake', [('gr/room_cake', 'mcc/gr/room_cake')], 'sting for the Cake room')
mcc_sound('gr', 'mcc.gr.room_copy', [('gr/room_copy', 'mcc/gr/room_copy')], 'sting for the Copy/Painting room')
mcc_sound('gr', 'mcc.music.grid_runners_full', [('gr/music/music_gr', 'mcc/music/grid_runners_full')], 'full Grid Runners game music (139 s). The live mcc.music.grid_runners is a 30 s clip.', stream=True, vol=0.8)
mcc_sound('sot', 'mcc.music.sands_of_time_full', [('sot/music/music_sot', 'mcc/music/sands_of_time_full')], 'full Sands of Time game music (253 s). The live mcc.music.sands_of_time is a 30 s clip.', stream=True, vol=0.8)
sp = [('sot/sparkle2', 'mcc/sot/sparkle_2'), ('sot/sparkle3', 'mcc/sot/sparkle_3'), ('sot/sparkle4', 'mcc/sot/sparkle_4'),
      ('sot/sparkle5', 'mcc/sot/sparkle_5'), ('sot/sparkle6', 'mcc/sot/sparkle_6'), ('sot/sparkle8', 'mcc/sot/sparkle_8')]
mcc_sound('sot', 'mcc.sot.sparkle_set', sp, 'six extra sparkle variants (coin/treasure sparkle); the original sparkle1 is mcc.sot.sparkle. Play a random one for variety.', vol=0.7)
MCC['mcc.sot.sparkle_set']['sounds'].insert(0, {'name': 'mcc/gameplay/sparkle', 'volume': 0.7})  # sparkle1 already in the pack

# sound definitions in the Bedrock pack whose .ogg is NOT shipped in the pack
sd = json.load(open(f'{MAIN}/sounds/sound_definitions.json'))
sd = sd.get('sound_definitions', sd)
MISSING = {}
for k, v in sd.items():
    for s in v['sounds']:
        nm = s if isinstance(s, str) else s['name']
        if (nm.startswith('sounds/gr/') or nm.startswith('sounds/sot/') or nm.startswith('sounds/md/')) and not os.path.exists(f'{MAIN}/{nm}.ogg'):
            MISSING.setdefault(k, []).append(nm.split('/', 1)[1])

# ---------------------------------------------------------------- original art (NOT from the Bedrock pack)
def art(rows, pal):
    h = len(rows); w = len(rows[0]); im = Image.new('RGBA', (w, h), (0, 0, 0, 0)); px = im.load()
    for y, r in enumerate(rows):
        for x, ch in enumerate(r):
            if ch in pal: px[x, y] = pal[ch]
    return im

HEATER = ["................", "................", "......ssss......", ".....s....s.....", "..oooooooooooo..", ".oYYYYYYYYYYYYo.",
          ".oYkkkkkkkkkkYo.", ".oYkRRRRRRRRkYo.", ".oYkROOOOOORkYo.", ".oYkROYYYYORkYo.", ".oYkROOOOOORkYo.", ".oYkRRRRRRRRkYo.",
          ".oYkkkkkkkkkkYo.", ".oYYYYYYYYYYYYo.", "..oooooooooooo..", "................"]
HP = {'o': (110, 50, 10, 255), 'Y': (255, 150, 40, 255), 'k': (60, 30, 10, 255), 'R': (200, 60, 20, 255), 'O': (255, 190, 60, 255), 's': (170, 170, 175, 255)}
heater = art(HEATER, HP)
PICK = ["................", "......hhhhh.....", "....hhHHHHHhh...", "...hHHooooHHHh..", "..hHo.....oHHh..", "..hH.......oHh..", "......s..s..hH..", ".....sS...sS.h..",
        "....sS.....sS...", "...sS...........", "..sS............", ".sS.............", "sS..............", "S...............", "................", "................"]
# handle runs diagonal from bottom-left to the head
PICK = ["................", "......hhhhh.....", "....hhHHHHHhh...", "...hHHHHHHHHHh..", "..hHHooooooHHh..", "..hHo.....ooHh..", "..hh...ss..hhH..", ".......sSs..hH..",
        "......sSs.......", ".....sSs........", "....sSs.........", "...sSs..........", "..sSs...........", ".sSs............", "sSs.............", "................"]
PP = {'h': (140, 80, 20, 255), 'H': (255, 190, 40, 255), 'o': (255, 235, 140, 255), 's': (110, 70, 30, 255), 'S': (160, 105, 45, 255)}
pick = art(PICK, PP)
def gray(im):
    im = im.convert('RGBA'); px = im.load()
    for y in range(im.height):
        for x in range(im.width):
            r, g, b, a = px[x, y]; l = int(0.3 * r + 0.59 * g + 0.11 * b); px[x, y] = (int(l * 0.8), int(l * 0.85), int(l * 0.95), a)
    return im
put('assets/mcc15/textures/item/md/heater.png', png_bytes(heater))
put('assets/mcc15/textures/item/md/telepickaxe.png', png_bytes(pick))
put('assets/mcc15/textures/item/md/telepickaxe_call.png', png_bytes(gray(pick)))

# frozen full-screen vignette (480x270 = 16:9, stretched to the screen by the vanilla powder-snow overlay)
random.seed(15)
W, H = 480, 270
vig = Image.new('RGBA', (W, H), (0, 0, 0, 0)); vp = vig.load()
FL = {5: ["..#..", ".###.", "#####", ".###.", "..#.."],
      7: ["...#...", "#..#..#", ".#.#.#.", "#######", ".#.#.#.", "#..#..#", "...#..."],
      9: ["....#....", "#...#...#", ".#..#..#.", "..#.#.#..", "#########", "..#.#.#..", ".#..#..#.", "#...#...#", "....#...."]}
def stamp(cx, cy, size, col):
    for y, r in enumerate(FL[size]):
        for x, ch in enumerate(r):
            if ch == '#':
                px_, py_ = cx - size // 2 + x, cy - size // 2 + y
                if 0 <= px_ < W and 0 <= py_ < H: vp[px_, py_] = col
# base frost band: alpha falls off with distance from the nearest edge (edge distance measured in 16:9 pixels)
for y in range(H):
    for x in range(W):
        d = min(x * 270 / 480 * 1.0 if False else x * 0.5625, (W - 1 - x) * 0.5625, y, H - 1 - y)  # normalise horizontal to vertical scale
        a = max(0.0, 1 - d / 34.0) ** 1.6
        if a > 0:
            n = random.random()
            vp[x, y] = (int(120 + 80 * n), int(215 + 30 * n), 255, int(170 * a))
for _ in range(900):
    x = random.randrange(W); y = random.randrange(H)
    d = min(x * 0.5625, (W - 1 - x) * 0.5625, y, H - 1 - y)
    if random.random() < max(0, 1 - d / 60.0) ** 2.2:
        size = random.choice([5, 5, 7, 9]) if d < 40 else 5
        stamp(x, y, size, random.choice([(255, 255, 255, 255), (200, 245, 255, 255), (120, 225, 255, 255)]))
put('assets/minecraft/textures/misc/powder_snow_outline.png', png_bytes(vig))
REG.append(dict(game='md', kind='overlay', key='minecraft:textures/misc/powder_snow_outline.png', desc='FROZEN screen vignette (snowflake frame, 480x270). Shown by vanilla whenever player.setFreezeTicks(...) is high; ORIGINAL art modelled on frame rules_000155.'))

# HUD font glyphs ------------------------------------------------------
GL = {}   # codepoint -> dict(file, h, asc, w, desc)
def glyph_png(name, im, cp, asc, desc):
    put(f'assets/mcc15/textures/font/{name}.png', png_bytes(im))
    GL[cp] = dict(file=f'mcc15:font/{name}.png', w=im.width, h=im.height, asc=asc, desc=desc, name=name)

# heat bar: 21 levels in one sheet 82x9 per row
BAR_BORDER = (24, 40, 56, 255); BAR_BG = (10, 20, 30, 200); BAR_FILL = (60, 220, 245, 255); BAR_HI = (170, 245, 255, 255)
sheet = Image.new('RGBA', (82, 9 * 21), (0, 0, 0, 0)); sp_ = sheet.load()
for lv in range(21):
    y0 = lv * 9
    for y in range(9):
        for x in range(82):
            edge = x in (0, 81) or y in (0, 8)
            sp_[x, y0 + y] = BAR_BORDER if edge else BAR_BG
    fillw = round(lv / 20 * 80)
    for x in range(fillw):
        gap = (x % 8 == 7)
        for y in range(1, 8):
            if gap: continue
            sp_[1 + x, y0 + y] = BAR_HI if y == 1 else BAR_FILL
put('assets/mcc15/textures/font/heat_bar.png', png_bytes(sheet))
HEAT_CP0 = 0xEA00
# FROZEN banner (pixel letters, 4x)
LET = {'F': ["#####", "#....", "####.", "#....", "#....", "#....", "#...."], 'R': ["####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"],
       'O': [".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."], 'Z': ["#####", "....#", "...#.", "..#..", ".#...", "#....", "#####"],
       'E': ["#####", "#....", "#....", "####.", "#....", "#....", "#####"], 'N': ["#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#", "#...#"]}
S = 3; word = 'FROZEN'; ban = Image.new('RGBA', (len(word) * (5 * S + S) + S, 7 * S + S), (0, 0, 0, 0)); bp = ban.load()
for i, ch in enumerate(word):
    for y, r in enumerate(LET[ch]):
        for x, c in enumerate(r):
            if c == '#':
                for dy in range(S):
                    for dx in range(S):
                        X = i * (6 * S) + x * S + dx; Y = y * S + dy
                        bp[X + S, Y + S] = (20, 60, 110, 255)   # shadow
                        bp[X, Y] = (170, 240, 255, 255) if y < 3 else (90, 205, 245, 255)
glyph_png('frozen_banner', ban, 0xEA20, ban.height - 4, 'big FROZEN word (title)')
fl = Image.new('RGBA', (9, 9), (0, 0, 0, 0)); fp = fl.load()
for y, r in enumerate(FL[9]):
    for x, c in enumerate(r):
        if c == '#': fp[x, y] = (150, 235, 255, 255)
glyph_png('flake', fl, 0xEA21, 8, 'snowflake icon 9x9 (frozen marker in chat/sidebar)')
heat_icon = Image.new('RGBA', (9, 9), (0, 0, 0, 0)); hp_ = heat_icon.load()
for y, r in enumerate(["....#....", "...###...", "..#####..", ".#######.", ".#######.", "..#####..", "...###...", "....#....", "........."]):
    for x, c in enumerate(r):
        if c == '#': hp_[x, y] = (255, 150, 40, 255) if y > 2 else (255, 200, 70, 255)
glyph_png('heat_icon', heat_icon, 0xEA22, 8, 'flame / heat icon 9x9 (thaw progress, heater)')
for nm, cp, srcp in (('md_icon', 0xEA30, 'textures/ui/n/game/meltdown.png'), ('gr_icon', 0xEA31, 'textures/ui/n/game/grid_runners.png'),
                     ('sot_icon', 0xEA32, 'textures/ui/n/game/sands_of_time.png'), ('hourglass', 0xEA33, 'textures/ui/n/sand_timer.png')):
    im = Image.open(f'{MAIN}/{srcp}').convert('RGBA')
    glyph_png(nm, im, cp, 12, {'md_icon': 'Meltdown game tile', 'gr_icon': 'Grid Runners game tile', 'sot_icon': 'Sands of Time game tile', 'hourglass': 'hourglass HUD icon'}[nm])

def esc(c): return chr(c)
providers = [{'type': 'space', 'advances': {chr(0xF801): -1, chr(0xF821): 1, chr(0xF802): -2, chr(0xF822): 2, chr(0xF803): -4, chr(0xF823): 4, chr(0xF804): -8, chr(0xF824): 8,
                                            chr(0xF805): -16, chr(0xF825): 16, chr(0xF806): -32, chr(0xF826): 32, chr(0xF807): -64, chr(0xF827): 64, chr(0xF808): -128, chr(0xF828): 128,
                                            chr(0xF809): -256, chr(0xF829): 256, ' ': 4}},
             {'type': 'bitmap', 'file': 'mcc15:font/heat_bar.png', 'ascent': 8, 'height': 9, 'chars': [chr(HEAT_CP0 + i) for i in range(21)]}]
for cp, g in sorted(GL.items()):
    providers.append({'type': 'bitmap', 'file': g['file'], 'ascent': g['asc'], 'height': g['h'], 'chars': [chr(cp)]})
put('assets/mcc15/font/hud.json', json.dumps({'providers': providers}, indent=1).encode())
REG.append(dict(game='md', kind='glyph', key='mcc15:hud U+EA00..EA14', desc='heat bar 82x9, 21 levels (0..20 = 0..100%)'))
for cp, g in sorted(GL.items()):
    REG.append(dict(game={'md_icon': 'md', 'gr_icon': 'gr', 'sot_icon': 'sot', 'hourglass': 'sot'}.get(g['name'], 'md'), kind='glyph', key=f'mcc15:hud U+{cp:04X}', desc=g['desc'], w=g['w'], h=g['h'], asc=g['asc'], name=g['name']))

if __name__ == '__main__':
    print(len(OUT), 'new files', sum(len(v) for v in OUT.values()) / 1e6, 'MB')
    for w in WARN: print('WARN', w)
    for m in MODELS: print(m['name'], m['k'], m['notes'])
    print({k: v for k, v in MISSING.items()})
