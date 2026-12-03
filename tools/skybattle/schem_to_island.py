"""WorldEdit .schem (Sponge v3) -> Sky Battle island block list (game-plugins/SkyBattle/src/main/resources/islands/<name>.txt).

Usage: python tools/skybattle/schem_to_island.py plugins/WorldEdit/schematics/<file>.schem <island_id> "<one-line description>"
The island is centred on its x/z bounding box; y 0 = the builder's feet height when they ran //copy. Chests are left
out of the file and printed, so Islands.java can place them with loot tables (t.chest(x, y, z, facing, table)).
"""
import gzip, struct, sys

def read_nbt(path):
    b = gzip.open(path).read(); p = [0]
    def u(fmt, n):
        v = struct.unpack_from(fmt, b, p[0]); p[0] += n; return v[0]
    def s():
        n = u('>H', 2); v = b[p[0]:p[0] + n].decode('utf-8', 'replace'); p[0] += n; return v
    def pl(t):
        if t == 1: return u('>b', 1)
        if t == 2: return u('>h', 2)
        if t == 3: return u('>i', 4)
        if t == 4: return u('>q', 8)
        if t == 5: return u('>f', 4)
        if t == 6: return u('>d', 8)
        if t == 7: n = u('>i', 4); v = b[p[0]:p[0] + n]; p[0] += n; return v
        if t == 8: return s()
        if t == 9: et = u('>b', 1); n = u('>i', 4); return [pl(et) for _ in range(n)]
        if t == 10:
            d = {}
            while True:
                tt = u('>b', 1)
                if tt == 0: return d
                k = s(); d[k] = pl(tt)
        if t == 11: n = u('>i', 4); return [u('>i', 4) for _ in range(n)]
        if t == 12: n = u('>i', 4); return [u('>q', 8) for _ in range(n)]
        raise ValueError(t)
    t = u('>b', 1); s(); return pl(t)

def main(path, name, desc=""):
    r = read_nbt(path); r = r.get('Schematic', r)
    W, H, L, off = r['Width'], r['Height'], r['Length'], r['Offset']
    bl = r['Blocks']; inv = {v: k for k, v in bl['Palette'].items()}; data = bl['Data']
    vals, i = [], 0
    while i < len(data):
        v = sh = 0
        while True:
            c = data[i] & 0xff; i += 1; v |= (c & 0x7f) << sh; sh += 7
            if not c & 0x80: break
        vals.append(v)
    blocks = []
    for idx, v in enumerate(vals):
        name_b = inv[v]
        if name_b == 'minecraft:air': continue
        y = idx // (W * L); z = (idx % (W * L)) // W; x = idx % W
        blocks.append((x + off[0], y + off[1], z + off[2], name_b.replace('minecraft:', '')))
    xs = [b[0] for b in blocks]; zs = [b[2] for b in blocks]
    cx, cz = (min(xs) + max(xs)) // 2, (min(zs) + max(zs)) // 2
    blocks = [(x - cx, y, z - cz, b) for x, y, z, b in blocks]
    radius = max(max(abs(b[0]) for b in blocks), max(abs(b[2]) for b in blocks))
    lines = [f"{x} {y} {z} {b}" for x, y, z, b in blocks if not b.startswith('chest[')]
    chests = [(x, y, z, b.split('facing=')[1].split(',')[0]) for x, y, z, b in blocks if b.startswith('chest[')]
    src = path.replace(chr(92), '/').split('/')[-1].rsplit('.', 1)[0]
    hdr = [f"# Sky Battle island '{name}': player-built in the islands view, WorldEdit schematic {src}.",
           "# Frame: x z centred on the build, y 0 = the builder's feet height." + (" " + desc if desc else "")
           + " One block per line: x y z block (chests are set in Islands.java)."]
    lines.sort(key=lambda l: (int(l.split()[1]), int(l.split()[2]), int(l.split()[0])))
    out = f"game-plugins/SkyBattle/src/main/resources/islands/{name}.txt"
    open(out, 'w', newline='\n').write('\n'.join(hdr + lines) + '\n')
    print(f"{out}: {len(lines)} blocks, radius {radius}, y {min(b[1] for b in blocks)}..{max(b[1] for b in blocks)}")
    for c in chests: print(f'  t.chest({c[0]}, {c[1]}, {c[2]}, "{c[3]}", table);')
    odd = sorted({b for *_, b in blocks if any(k in b for k in ('spawner', 'command', 'tnt', 'structure', 'barrier', 'lava'))})
    if odd: print("  special blocks:", odd)

if __name__ == '__main__':
    main(*sys.argv[1:])
