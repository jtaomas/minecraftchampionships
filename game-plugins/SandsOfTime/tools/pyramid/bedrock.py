"""Minimal pure-python reader for an uncompacted Bedrock LevelDB (log file only) + LE NBT + subchunks."""
import struct, sys, os, zlib

def read_log(path):
    data = open(path, 'rb').read()
    BLOCK = 32768
    out = {}
    pos = 0
    frag = b''
    while pos + 7 <= len(data):
        boff = pos % BLOCK
        if BLOCK - boff < 7:
            pos += BLOCK - boff
            continue
        crc, ln, typ = struct.unpack_from('<IHB', data, pos)
        if ln == 0 and typ == 0:
            pos += BLOCK - boff
            continue
        rec = data[pos + 7:pos + 7 + ln]
        pos += 7 + ln
        if typ == 1:
            batches = [rec]
        elif typ == 2:
            frag = rec; continue
        elif typ == 3:
            frag += rec; continue
        elif typ == 4:
            frag += rec; batches = [frag]; frag = b''
        else:
            continue
        for b in batches:
            seq, cnt = struct.unpack_from('<QI', b, 0)
            p = 12
            for _ in range(cnt):
                t = b[p]; p += 1
                kl, p = varint(b, p)
                k = b[p:p + kl]; p += kl
                if t == 1:
                    vl, p = varint(b, p)
                    v = b[p:p + vl]; p += vl
                    out[k] = v
                else:
                    out.pop(k, None)
    return out

def varint(b, p):
    r = 0; s = 0
    while True:
        c = b[p]; p += 1
        r |= (c & 0x7f) << s
        if not c & 0x80:
            return r, p
        s += 7

class NBT:
    def __init__(self, b, p=0):
        self.b = b; self.p = p
    def u(self, fmt):
        v = struct.unpack_from('<' + fmt, self.b, self.p); self.p += struct.calcsize('<' + fmt); return v[0]
    def s(self):
        n = self.u('H'); v = self.b[self.p:self.p + n].decode('utf8', 'replace'); self.p += n; return v
    def payload(self, t):
        if t == 1: return self.u('b')
        if t == 2: return self.u('h')
        if t == 3: return self.u('i')
        if t == 4: return self.u('q')
        if t == 5: return self.u('f')
        if t == 6: return self.u('d')
        if t == 7:
            n = self.u('i'); v = self.b[self.p:self.p + n]; self.p += n; return list(v)
        if t == 8: return self.s()
        if t == 9:
            et = self.u('b'); n = self.u('i'); return [self.payload(et) for _ in range(n)]
        if t == 10:
            d = {}
            while True:
                et = self.u('b')
                if et == 0: return d
                k = self.s(); d[k] = self.payload(et)
        if t == 11:
            n = self.u('i'); return [self.u('i') for _ in range(n)]
        if t == 12:
            n = self.u('i'); return [self.u('q') for _ in range(n)]
        raise ValueError('tag %d' % t)
    def root(self):
        t = self.u('b'); self.s(); return self.payload(t)

def read_nbts(b):
    n = NBT(b); out = []
    while n.p < len(b):
        out.append(n.root())
    return out

def subchunk(v):
    """Return (y_index, list of layers (palette, indices[4096]))."""
    ver = v[0]; p = 1
    if ver == 1:
        nl = 1; yi = None
    elif ver == 8:
        nl = v[1]; p = 2; yi = None
    elif ver == 9:
        nl = v[1]; yi = struct.unpack_from('b', v, 2)[0]; p = 3
    else:
        raise ValueError('subchunk version %d' % ver)
    layers = []
    for _ in range(nl):
        hdr = v[p]; p += 1
        bits = hdr >> 1
        if bits == 0:
            idx = [0] * 4096
        else:
            per = 32 // bits
            words = (4096 + per - 1) // per
            arr = struct.unpack_from('<%dI' % words, v, p); p += words * 4
            mask = (1 << bits) - 1
            idx = []
            for w in arr:
                for k in range(per):
                    idx.append((w >> (k * bits)) & mask)
            idx = idx[:4096]
        psize = struct.unpack_from('<i', v, p)[0]; p += 4
        n = NBT(v, p); pal = []
        for _ in range(psize):
            pal.append(n.root())
        p = n.p
        layers.append((pal, idx))
    return yi, layers

def parse_key(k):
    """Chunk keys: x(4) z(4) [dim(4)] tag(1) [subY(1)]."""
    if len(k) in (9, 10, 13, 14):
        if len(k) in (9, 10):
            x, z = struct.unpack_from('<ii', k, 0); dim = 0; rest = k[8:]
        else:
            x, z, dim = struct.unpack_from('<iii', k, 0); rest = k[12:]
        tag = rest[0]
        sy = struct.unpack_from('b', rest, 1)[0] if len(rest) > 1 else None
        return x, z, dim, tag, sy
    return None
