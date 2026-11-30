"""Rewrite noxcrew.ft:* palette entries in a Java region folder to vanilla block states (in place on a COPY).
Usage: python -I remap.py <regiondir> <report.json>
Typed big-endian NBT round trip; only palettes are changed. Block entities of removed blocks are dropped."""
import sys, os, re, struct, zlib, json, collections

# ---------- typed NBT ----------
def rd(b, p, t):
    if t == 1: return struct.unpack_from('>b', b, p)[0], p + 1
    if t == 2: return struct.unpack_from('>h', b, p)[0], p + 2
    if t == 3: return struct.unpack_from('>i', b, p)[0], p + 4
    if t == 4: return struct.unpack_from('>q', b, p)[0], p + 8
    if t == 5: return struct.unpack_from('>f', b, p)[0], p + 4
    if t == 6: return struct.unpack_from('>d', b, p)[0], p + 8
    if t == 7:
        n = struct.unpack_from('>i', b, p)[0]; return b[p + 4:p + 4 + n], p + 4 + n
    if t == 8:
        n = struct.unpack_from('>H', b, p)[0]; return b[p + 2:p + 2 + n].decode('utf8'), p + 2 + n
    if t == 9:
        et = b[p]; n = struct.unpack_from('>i', b, p + 1)[0]; p += 5; out = []
        for _ in range(max(n, 0)):
            v, p = rd(b, p, et); out.append(v)
        return (et, out), p
    if t == 10:
        d = {}
        while True:
            tt = b[p]; p += 1
            if tt == 0: return d, p
            n = struct.unpack_from('>H', b, p)[0]; k = b[p + 2:p + 2 + n].decode('utf8'); p += 2 + n
            v, p = rd(b, p, tt); d[k] = (tt, v)
    if t == 11:
        n = struct.unpack_from('>i', b, p)[0]; return list(struct.unpack_from('>%di' % n, b, p + 4)), p + 4 + 4 * n
    if t == 12:
        n = struct.unpack_from('>i', b, p)[0]; return list(struct.unpack_from('>%dq' % n, b, p + 4)), p + 4 + 8 * n
    raise ValueError(t)

def wr(out, t, v):
    if t == 1: out += struct.pack('>b', v)
    elif t == 2: out += struct.pack('>h', v)
    elif t == 3: out += struct.pack('>i', v)
    elif t == 4: out += struct.pack('>q', v)
    elif t == 5: out += struct.pack('>f', v)
    elif t == 6: out += struct.pack('>d', v)
    elif t == 7: out += struct.pack('>i', len(v)) + bytes(v)
    elif t == 8:
        e = v.encode('utf8'); out += struct.pack('>H', len(e)) + e
    elif t == 9:
        et, items = v
        if not items: et = et or 0
        out += struct.pack('>bi', et, len(items))
        for it in items: wr(out, et, it)
    elif t == 10:
        for k, (tt, vv) in v.items():
            e = k.encode('utf8'); out += struct.pack('>bH', tt, len(e)) + e; wr(out, tt, vv)
        out += b'\x00'
    elif t == 11: out += struct.pack('>i%di' % len(v), len(v), *v)
    elif t == 12: out += struct.pack('>i%dq' % len(v), len(v), *v)
    else: raise ValueError(t)

def load(b):
    t = b[0]; n = struct.unpack_from('>H', b, 1)[0]
    v, _ = rd(b, 3 + n, t); return v

def dump(v):
    out = bytearray(b'\x0a\x00\x00'); wr(out, 10, v); return bytes(out)

# ---------- mapping ----------
FACE = {'north': 'north', 'south': 'south', 'east': 'east', 'west': 'west'}
SIMPLE = {
    'sot_a': 'chiseled_red_sandstone', 'sot_b': 'chiseled_red_sandstone', 'sot_c': 'chiseled_red_sandstone',
    'sot_d': 'chiseled_red_sandstone', 'sot_e': 'cut_red_sandstone', 'sot_f': 'smooth_red_sandstone',
    'sot_g': 'gilded_blackstone', 'sot_h': 'chiseled_sandstone', 'sot_i': 'orange_glazed_terracotta',
    'sot_j': 'diamond_block', 'sot_k': 'cut_sandstone', 'sot_l': 'sandstone', 'sot_m': 'smooth_sandstone',
    'sot_n': 'smooth_sandstone', 'sot_o': 'cut_sandstone', 'sot_p': 'dark_prismarine', 'sot_q': 'chiseled_sandstone',
    'sot_r': 'cracked_polished_blackstone_bricks', 'sot_s': 'terracotta', 'sot_t': 'terracotta',
    'sot_portal': 'crying_obsidian', 'sot_flower': 'torchflower',
    'fake_pot': 'decorated_pot', 'modern_light': 'sea_lantern', 'md_white_border': 'white_concrete',
    'fan_vent': 'waxed_weathered_copper_grate', 'rotating_light_off': 'redstone_lamp',
    'floor_panel_a': 'light_blue_stained_glass', 'floor_panel_b': 'light_blue_stained_glass',
    'floor_panel_c': 'light_blue_stained_glass', 'floor_panel_d': 'light_blue_stained_glass',
    'window_spruce': 'brown_stained_glass', 'hub_net': 'black_stained_glass_pane',
    'wood_crate': 'barrel', 'md_barrel': 'barrel',
    'metal_rigging_v': 'chain', 'metal_rigging_h': 'chain',
    'bigcake_bottom': 'cake', 'bigcake_top': 'air', 'cake_cherry': 'cake', 'cake_edge': 'cake', 'cake_slice': 'cake',
    'decoration_present': 'red_wool', 'md_barrel_x': 'barrel',
    'plush_orange': 'orange_carpet', 'plush_yellow': 'yellow_carpet', 'plush_red': 'red_carpet',
    'plush_green': 'green_carpet', 'plush_purple': 'purple_carpet', 'plush_lime': 'lime_carpet',
    'plush_blue': 'blue_carpet', 'plush_cyan': 'cyan_carpet', 'plush_aqua': 'light_blue_carpet', 'plush_pink': 'pink_carpet',
}
AIR = ('decoration_bunting_', 'decoration_banner_', 'ace_banner_', 'decoration_pennon_', 'cup_poster', 'audience_member_')

def remap(name, props):
    short = name.split(':', 1)[1]
    d = props.get('minecraft:cardinal_direction') if props else None
    if short == 'fake_portal':
        # thin purple doorway; axis along the wall (cardinal south -> wall runs east-west -> axis x)
        return 'minecraft:nether_portal', {'axis': 'z' if d in ('east', 'west') else 'x'}
    if short.startswith(AIR):
        return 'minecraft:air', {}
    if short not in SIMPLE:
        return None
    tgt = SIMPLE[short]
    p = {}
    if tgt == 'chain':
        if short == 'metal_rigging_h': p = {'axis': 'z' if d in ('north', 'south') else 'x', 'waterlogged': 'false'}
        else: p = {'axis': 'y', 'waterlogged': 'false'}
    elif tgt == 'barrel':
        p = {'facing': 'up', 'open': 'false'}
    elif tgt == 'decorated_pot':
        p = {'facing': 'north', 'cracked': 'false', 'waterlogged': 'false'}
    elif tgt == 'redstone_lamp':
        p = {'lit': 'false'}
    elif tgt == 'cake':
        p = {'bites': '0'}
    elif tgt == 'black_stained_glass_pane':
        p = {'east': 'true', 'west': 'true', 'north': 'false', 'south': 'false', 'waterlogged': 'false'}
    elif tgt == 'waxed_weathered_copper_grate':
        p = {'waterlogged': 'false'}
    return 'minecraft:' + tgt, p

def main(regiondir, report):
    stats = collections.Counter(); unknown = collections.Counter(); be_drop = 0
    for fn in sorted(os.listdir(regiondir)):
        if not re.match(r'r\.-?\d+\.-?\d+\.mca$', fn): continue
        path = os.path.join(regiondir, fn)
        data = bytearray(open(path, 'rb').read())
        chunks = {}
        for i in range(1024):
            off = int.from_bytes(data[i * 4:i * 4 + 3], 'big'); cnt = data[i * 4 + 3]
            if off == 0 or cnt == 0: continue
            p = off * 4096
            ln = int.from_bytes(data[p:p + 4], 'big'); comp = data[p + 4]
            raw = bytes(data[p + 5:p + 4 + ln])
            assert comp == 2, comp
            chunks[i] = load(zlib.decompress(raw))
        for i, ch in chunks.items():
            custom_pos = set()
            for s in ch['sections'][1][1]:
                bs = s.get('block_states')
                if not bs: continue
                pal = bs[1]['palette'][1][1]
                for e in pal:
                    nm = e['Name'][1]
                    if nm.startswith('minecraft:'): continue
                    props = {k: v[1] for k, v in e['Properties'][1].items()} if 'Properties' in e else {}
                    r = remap(nm, props)
                    if r is None:
                        unknown[nm] += 1; r = ('minecraft:air', {})
                    stats[nm + ' -> ' + r[0]] += 1
                    e['Name'] = (8, r[0])
                    if r[1]: e['Properties'] = (10, {k: (8, v) for k, v in r[1].items()})
                    else: e.pop('Properties', None)
            # drop block entities whose block is not a vanilla container we keep (Chunker may leave custom ids)
            if 'block_entities' in ch:
                et, lst = ch['block_entities'][1]
                keep = [b for b in lst if b.get('id', (8, ''))[1].startswith('minecraft:')]
                be_drop += len(lst) - len(keep)
                ch['block_entities'] = (9, (10 if keep else et, keep))
        # rewrite region
        out = bytearray(8192)
        sector = 2
        for i in range(1024):
            if i not in chunks: continue
            comp = zlib.compress(dump(chunks[i]))
            body = struct.pack('>IB', len(comp) + 1, 2) + comp
            n = (len(body) + 4095) // 4096
            body += b'\x00' * (n * 4096 - len(body))
            out[i * 4:i * 4 + 4] = ((sector << 8) | n).to_bytes(4, 'big')
            out[4096 + i * 4:4096 + i * 4 + 4] = data[4096 + i * 4:4096 + i * 4 + 4]
            out += body; sector += n
        open(path, 'wb').write(out)
    json.dump({'remapped_palette_entries': stats, 'unknown_to_air': unknown, 'block_entities_dropped': be_drop},
              open(report, 'w'), indent=1, sort_keys=True)
    print('palette entries remapped', sum(stats.values()), 'unknown', dict(unknown), 'be dropped', be_drop)

if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
