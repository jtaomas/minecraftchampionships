"""Owner 2026-12-04: (1) Dodgebolt bow drawing frames were hand-made placeholders (string/arrow in the wrong place):
rebuilt from vanilla 1.21.1 bow_pulling_0/1/2 geometry with the Dodgebolt palette. (2) Meltdown Frost Bow is the vanilla
bow, but its pulling models showed the idle texture: they now use vanilla bow_pulling_N. (3) Heater: 3D model (orange
drum with dark bands, glowing top, grey handle and feet, after meltdown/frames/rules_000204) for the item and the placed
heater (ItemDisplay). Usage: python resourcepack/src/fix_bows_heater.py [--write]"""
import io, json, os, sys, zipfile
from PIL import Image

ROOT = 'C:/Users/LeonS/Desktop/Mcc'
LIVE = ROOT + '/plugins/MinecraftMondayCore/pack/BlockShowdown_Pack.zip'
JAR = 'C:/Users/LeonS/AppData/Roaming/.minecraft/versions/1.21.1/1.21.1.jar'
SRC = ROOT + '/resourcepack/pack'

zin = zipfile.ZipFile(LIVE)
jar = zipfile.ZipFile(JAR)
img = lambda zz, n: Image.open(io.BytesIO(zz.read(n))).convert('RGBA')
def png(im):
    b = io.BytesIO(); im.save(b, 'PNG'); return b.getvalue()
def jd(o): return (json.dumps(o, indent=1) + '\n').encode()
NEW = {}

# (1) Dodgebolt drawing frames: vanilla geometry, palette taken pixel-by-pixel from the Dodgebolt idle bow
van = [img(jar, f'assets/minecraft/textures/item/bow{s}.png') for s in ('', '_pulling_0', '_pulling_1', '_pulling_2')]
dbi = img(zin, 'assets/mcc/textures/item/dodgebolt/bow.png')
pal = {}
for a, b in zip(van[0].getdata(), dbi.getdata()):
    if a[3] and b[3]: pal.setdefault(a, b)
for k, s in enumerate(('_pulling_0', '_pulling_1', '_pulling_2'), 1):
    im = van[k].copy(); px = im.load()
    for y in range(16):
        for x in range(16):
            p = px[x, y]
            if p[3] and p in pal: px[x, y] = pal[p]
    NEW[f'assets/mcc/textures/item/dodgebolt/bow{s}.png'] = png(im)
for s in ('_pulling_0', '_pulling_1', '_pulling_2'):
    NEW[f'assets/mcc/models/item/dodgebolt/bow{s}.json'] = jd({'parent': f'minecraft:item/bow{s}',
        'textures': {'layer0': f'mcc:item/dodgebolt/bow{s}'}})

# (2) Frost Bow drawing frames = vanilla drawing frames
for s in ('_pulling_0', '_pulling_1', '_pulling_2'):
    NEW[f'assets/mcc15/models/item/md/frost_bow{s}.json'] = jd({'parent': f'minecraft:item/bow{s}',
        'textures': {'layer0': f'minecraft:item/bow{s}'}})

# (3) Heater texture sheet + 3D model
H = lambda s: tuple(int(s[i:i + 2], 16) for i in (1, 3, 5)) + (255,)
t = Image.new('RGBA', (16, 16), (0, 0, 0, 0)); px = t.load()
rows = ['#f2b440', '#e48c2a', '#3a2410', '#c4501c', '#e27a24', '#3a2410', '#c4501c', '#e27a24', '#3a2410', '#c8902c']
for y, c in enumerate(rows):
    for x in range(10):
        r, g, b, a = H(c)
        f = 0.8 if x in (0, 9) else (0.9 if x in (1, 8) else 1.0)
        px[x, y] = (int(r * f), int(g * f), int(b * f), 255)
for y in range(6):          # top: gold rim, dark inside, glowing element
    for x in range(10, 16):
        edge = y in (0, 5) or x in (10, 15)
        inner = 1 <= y <= 4 and 11 <= x <= 14
        hot = 2 <= y <= 3 and 12 <= x <= 13
        px[x, y] = H('#f2b440') if edge else (H('#ffb84a') if hot else (H('#2a1a0c') if inner else H('#2a1a0c')))
for y in range(6, 10):      # metal
    for x in range(10, 16):
        px[x, y] = H('#b0b0b6') if (y == 6 or x == 10) else (H('#6e6e74') if (y == 9 or x == 15) else H('#8e8e94'))
NEW['assets/mcc15/textures/item/md/heater.png'] = png(t)

TEX = '#t'
def cube(a, b, side, up, down):
    return {'from': a, 'to': b, 'faces': {
        'north': {'uv': side, 'texture': TEX}, 'south': {'uv': side, 'texture': TEX},
        'east': {'uv': side, 'texture': TEX}, 'west': {'uv': side, 'texture': TEX},
        'up': {'uv': up, 'texture': TEX}, 'down': {'uv': down, 'texture': TEX}}}
BODY, TOP, METAL, GOLD = [0, 0, 10, 10], [10, 0, 16, 6], [11, 7, 15, 9], [0, 0, 10, 1]
els = [cube([3, 2, 3], [13, 12, 13], BODY, TOP, METAL),
       cube([2.5, 11, 2.5], [13.5, 12, 13.5], GOLD, TOP, GOLD),
       cube([7, 12, 4.5], [9, 14, 5.5], METAL, METAL, METAL),
       cube([7, 12, 10.5], [9, 14, 11.5], METAL, METAL, METAL),
       cube([7, 14, 4.5], [9, 15, 11.5], METAL, METAL, METAL)]
for fx, fz in ((2, 2), (11, 2), (2, 11), (11, 11)):
    els.append(cube([fx, 0, fz], [fx + 3, 2, fz + 3], METAL, METAL, METAL))
NEW['assets/mcc15/models/item/md/heater.json'] = jd({'parent': 'minecraft:block/block',
    'textures': {'t': 'mcc15:item/md/heater', 'particle': 'mcc15:item/md/heater'}, 'elements': els})

for n, b in NEW.items():
    if n not in zin.namelist(): print('new file', n)
print('files:', len(NEW))
if '--write' not in sys.argv: print('dry run; use --write'); sys.exit(0)
buf = io.BytesIO()
with zipfile.ZipFile(buf, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as zo:
    for i in zin.infolist():
        data = NEW.get(i.filename, zin.read(i.filename))
        zi = zipfile.ZipInfo(i.filename, i.date_time); zi.compress_type = zipfile.ZIP_DEFLATED; zi.external_attr = i.external_attr
        zo.writestr(zi, data)
    for n in NEW:
        if n not in zin.namelist():
            zi = zipfile.ZipInfo(n, (2026, 12, 4, 12, 0, 0)); zi.compress_type = zipfile.ZIP_DEFLATED; zi.external_attr = 0o644 << 16
            zo.writestr(zi, NEW[n])
data = buf.getvalue(); zipfile.ZipFile(io.BytesIO(data)).testzip(); zin.close()
open(LIVE + '.tmp', 'wb').write(data); os.replace(LIVE + '.tmp', LIVE)
for n, b in NEW.items():   # versioned sources
    d = os.path.join(SRC, n); os.makedirs(os.path.dirname(d), exist_ok=True); open(d, 'wb').write(b)
print('written', LIVE, len(data))
