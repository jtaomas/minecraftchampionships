import sys, os, collections, pickle, struct
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bedrock as B

db = sys.argv[1]; out = sys.argv[2]
kv = B.read_log(os.path.join(db, '000001.log'))
tags = collections.Counter(); chunks = set(); names = collections.Counter(); other = []
blocks = {}  # (x,y,z) -> (name, states) for non-air, layer0 ; layer1 separately
water = {}
bes = []; ents = []
for k, v in kv.items():
    pk = B.parse_key(k)
    if pk is None:
        other.append((k, len(v)))
        continue
    x, z, dim, tag, sy = pk
    tags[(dim, tag)] += 1
    chunks.add((dim, x, z))
    if dim != 0: continue
    if tag == 47:
        yi, layers = B.subchunk(v)
        if yi is None: yi = sy
        for li, (pal, idx) in enumerate(layers):
            for i, pi in enumerate(idx):
                e = pal[pi]; n = e['name']
                if n == 'minecraft:air': continue
                bx = (i >> 8) & 15; bz = (i >> 4) & 15; by = i & 15
                pos = (x * 16 + bx, yi * 16 + by, z * 16 + bz)
                names[n] += 1
                if li == 0: blocks[pos] = (n, e.get('states', {}))
                else: water[pos] = (n, e.get('states', {}))
    elif tag == 49:
        bes.extend(B.read_nbts(v))
    elif tag == 50:
        ents.extend(B.read_nbts(v))
for k, v in kv.items():
    if k.startswith(b'actorprefix'):
        ents.extend(B.read_nbts(v))
print('keys', len(kv), 'chunks', len(chunks))
print('tags', sorted(tags.items()))
print('other keys', [(k[:40], l) for k, l in other][:40])
xs = [p[0] for p in blocks]; ys = [p[1] for p in blocks]; zs = [p[2] for p in blocks]
print('bbox', min(xs), max(xs), min(ys), max(ys), min(zs), max(zs), 'nblocks', len(blocks))
for n, c in names.most_common(): print(c, n)
print('block entities', len(bes), collections.Counter(b.get('id') for b in bes))
print('entities', len(ents), collections.Counter(e.get('identifier') for e in ents))
pickle.dump({'blocks': blocks, 'layer1': water, 'bes': bes, 'ents': ents, 'kv_other': other}, open(out, 'wb'))
