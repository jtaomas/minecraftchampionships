import struct, zlib, sys, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from bedrock import varint

def handle(b, p):
    off, p = varint(b, p); sz, p = varint(b, p); return (off, sz), p

def block(data, h):
    off, sz = h
    raw = data[off:off + sz]; t = data[off + sz]
    if t == 0: return raw
    if t == 2: return zlib.decompress(raw)
    if t == 4: return zlib.decompress(raw, -15)
    if t == 1:
        raise ValueError('snappy')
    raise ValueError('comp %d' % t)

def entries(b):
    nres = struct.unpack_from('<I', b, len(b) - 4)[0]
    end = len(b) - 4 - 4 * nres
    p = 0; key = b''
    while p < end:
        sh, p = varint(b, p); ns, p = varint(b, p); vl, p = varint(b, p)
        key = key[:sh] + b[p:p + ns]; p += ns
        v = b[p:p + vl]; p += vl
        yield key, v

def read_sst(path):
    data = open(path, 'rb').read()
    foot = data[-48:]
    _, p = handle(foot, 0); idx, p = handle(foot, p)
    out = []
    for k, v in entries(block(data, idx)):
        h, _ = handle(v, 0)
        for kk, vv in entries(block(data, h)):
            tag = struct.unpack_from('<Q', kk, len(kk) - 8)[0]
            out.append((kk[:-8], tag >> 8, tag & 0xff, vv))
    return out
