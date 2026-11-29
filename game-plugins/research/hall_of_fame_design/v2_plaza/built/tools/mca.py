"""Minimal Anvil reader: block names (and a few properties) from a region folder. Pure python + numpy + nbtlib."""
import io, math, os, struct, zlib
import numpy as np
import nbtlib


class World:
    def __init__(self, folder):
        self.folder = folder
        self.regions = {}
        self.chunks = {}

    def _region(self, rx, rz):
        k = (rx, rz)
        if k not in self.regions:
            p = os.path.join(self.folder, f"r.{rx}.{rz}.mca")
            self.regions[k] = open(p, "rb").read() if os.path.exists(p) else None
        return self.regions[k]

    def chunk(self, cx, cz):
        k = (cx, cz)
        if k in self.chunks:
            return self.chunks[k]
        data = self._region(cx >> 5, cz >> 5)
        out = None
        if data:
            i = 4 * ((cx & 31) + (cz & 31) * 32)
            off = int.from_bytes(data[i:i + 3], "big") * 4096
            if off:
                ln = struct.unpack(">I", data[off:off + 4])[0]
                comp = data[off + 4]
                raw = data[off + 5:off + 4 + ln]
                raw = zlib.decompress(raw) if comp == 2 else raw
                nbt = nbtlib.File.parse(io.BytesIO(raw))
                out = self._decode(nbt)
        self.chunks[k] = out
        return out

    @staticmethod
    def _decode(nbt):
        secs = {}
        for s in nbt["sections"]:
            y = int(s["Y"])
            bs = s.get("block_states")
            if bs is None:
                continue
            pal = []
            for e in bs["palette"]:
                name = str(e["Name"]).replace("minecraft:", "")
                props = {str(a): str(b) for a, b in e.get("Properties", {}).items()}
                pal.append((name, props))
            if "data" not in bs or len(pal) == 1:
                secs[y] = (pal, None)
                continue
            bits = max(4, math.ceil(math.log2(len(pal))))
            per = 64 // bits
            longs = np.array([int(v) & 0xFFFFFFFFFFFFFFFF for v in bs["data"]], dtype=np.uint64)
            idx = np.zeros(4096, dtype=np.int32)
            mask = (1 << bits) - 1
            for j in range(4096):
                li, off = divmod(j, per)
                idx[j] = (int(longs[li]) >> (off * bits)) & mask
            secs[y] = (pal, idx)
        return secs

    def block(self, x, y, z):
        c = self.chunk(x >> 4, z >> 4)
        if not c:
            return ("air", {})
        s = c.get(y >> 4)
        if not s:
            return ("air", {})
        pal, idx = s
        if idx is None:
            return pal[0]
        return pal[idx[((y & 15) << 8) | ((z & 15) << 4) | (x & 15)]]

    def box(self, x0, x1, y0, y1, z0, z1):
        """dict (x,y,z) -> (name, props) for non-air blocks"""
        out = {}
        for cx in range(x0 >> 4, (x1 >> 4) + 1):
            for cz in range(z0 >> 4, (z1 >> 4) + 1):
                c = self.chunk(cx, cz)
                if not c:
                    continue
                for sy, (pal, idx) in c.items():
                    if (sy << 4) + 15 < y0 or (sy << 4) > y1:
                        continue
                    for j in range(4096):
                        name, props = pal[0] if idx is None else pal[idx[j]]
                        if name in ("air", "cave_air", "void_air"):
                            continue
                        x = (cx << 4) | (j & 15)
                        z = (cz << 4) | ((j >> 4) & 15)
                        y = (sy << 4) | (j >> 8)
                        if x0 <= x <= x1 and y0 <= y <= y1 and z0 <= z <= z1:
                            out[(x, y, z)] = (name, props)
        return out
