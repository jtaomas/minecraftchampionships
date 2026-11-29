"""Minimal Anvil (1.21) world reader/editor used to build the Survival Games maps.

Run with `python -P -E` from this folder (never from inside an untrusted map folder).
Blocks are addressed as world x, y, z. A global palette maps block-state strings ("minecraft:chest[facing=north]")
to small ints so whole regions can be edited with numpy.
"""
import io
import os
import struct
import zlib

import nbtlib
import numpy as np
from nbtlib import Compound, List, String, Int, Byte, Long, LongArray, IntArray

MIN_Y = -64
SECTIONS = 24


class Palette:
    def __init__(self):
        self.names = []
        self.ids = {}
        self.add("minecraft:air")

    def add(self, s):
        i = self.ids.get(s)
        if i is None:
            i = len(self.names)
            self.names.append(s)
            self.ids[s] = i
        return i

    def __getitem__(self, s):
        return self.add(s)


def state_to_str(c):
    name = str(c["Name"])
    props = c.get("Properties")
    if props:
        return name + "[" + ",".join(f"{k}={str(v)}" for k, v in sorted(props.items())) + "]"
    return name


def str_to_state(s):
    if "[" in s:
        name, rest = s.split("[", 1)
        props = Compound({k: String(v) for k, v in (p.split("=") for p in rest.rstrip("]").split(","))})
        return Compound({"Name": String(name), "Properties": props})
    return Compound({"Name": String(s)})


def base(s):
    """Block name without namespace/state: 'minecraft:oak_stairs[..]' -> 'oak_stairs'."""
    s = s.split("[", 1)[0]
    return s[10:] if s.startswith("minecraft:") else s


class Chunk:
    def __init__(self, nbt, pal):
        self.nbt = nbt
        self.pal = pal
        self.secs = {}  # sy -> np.uint16 (4096,)  index = y*256+z*16+x
        self.dirty = False
        for s in nbt["sections"]:
            sy = int(s["Y"])
            self.secs[sy] = self._decode(s["block_states"])
        self.be = {}  # (x,y,z) -> Compound
        for b in nbt.get("block_entities", []):
            self.be[(int(b["x"]), int(b["y"]), int(b["z"]))] = b

    def _decode(self, bs):
        pal = bs["palette"]
        ids = np.array([self.pal.add(state_to_str(c)) for c in pal], dtype=np.uint16)
        if len(ids) == 1 or "data" not in bs:
            return np.full(4096, ids[0], dtype=np.uint16)
        bits = max(4, (len(ids) - 1).bit_length())
        per = 64 // bits
        data = np.asarray(bs["data"], dtype=np.int64).astype(np.uint64)
        mask = np.uint64((1 << bits) - 1)
        shifts = (np.arange(per, dtype=np.uint64) * np.uint64(bits))
        idx = ((data[:, None] >> shifts[None, :]) & mask).reshape(-1)[:4096]
        return ids[idx.astype(np.int64)]

    def _encode(self, arr):
        uniq, inv = np.unique(arr, return_inverse=True)
        palette = List[Compound]([str_to_state(self.pal.names[int(u)]) for u in uniq])
        if len(uniq) == 1:
            return Compound({"palette": palette})
        bits = max(4, (len(uniq) - 1).bit_length())
        per = 64 // bits
        n = -(-4096 // per)
        pad = np.zeros(n * per, dtype=np.uint64)
        pad[:4096] = inv.astype(np.uint64)
        shifts = (np.arange(per, dtype=np.uint64) * np.uint64(bits))
        words = (pad.reshape(n, per) << shifts[None, :]).sum(axis=1, dtype=np.uint64)
        return Compound({"palette": palette, "data": LongArray(words.astype(np.int64))})

    def to_nbt(self):
        nbt = self.nbt
        old = {int(s["Y"]): s for s in nbt["sections"]}
        out = []
        for sy in sorted(self.secs):
            arr = self.secs[sy]
            if sy in old:
                s = old[sy]
            else:
                s = Compound({"Y": Byte(sy)})
                s["biomes"] = Compound({"palette": List[String](["minecraft:plains"])})
            s["block_states"] = self._encode(arr)
            for k in ("BlockLight", "SkyLight"):
                if k in s:
                    del s[k]
            out.append(s)
        nbt["sections"] = List[Compound](out)
        nbt["block_entities"] = List[Compound](list(self.be.values()))
        nbt["Status"] = String("minecraft:full")
        for k in ("Heightmaps", "HeightMap", "isLightOn", "LightPopulated"):
            if k in nbt:
                del nbt[k]
        return nbt


class World:
    def __init__(self, folder):
        self.folder = folder
        self.pal = Palette()
        self.chunks = {}  # (cx,cz) -> Chunk
        self.region_files = {}
        rd = os.path.join(folder, "region")
        for f in os.listdir(rd):
            if f.endswith(".mca"):
                p = f.split(".")
                self.region_files[(int(p[1]), int(p[2]))] = os.path.join(rd, f)
        for (rx, rz), path in self.region_files.items():
            self._load_region(rx, rz, path)

    def _load_region(self, rx, rz, path):
        data = open(path, "rb").read()
        offs = struct.unpack(">1024I", data[:4096])
        for i, o in enumerate(offs):
            if not o:
                continue
            sec = o >> 8
            ln = struct.unpack(">I", data[sec * 4096:sec * 4096 + 4])[0]
            comp = data[sec * 4096 + 4]
            payload = data[sec * 4096 + 5:sec * 4096 + 4 + ln]
            raw = zlib.decompress(payload) if comp == 2 else payload
            nbt = nbtlib.File.parse(io.BytesIO(raw))
            if "sections" not in nbt:
                continue
            cx, cz = int(nbt["xPos"]), int(nbt["zPos"])
            self.chunks[(cx, cz)] = Chunk(nbt, self.pal)

    # ---- block access -------------------------------------------------
    def chunk(self, x, z, create=False):
        return self.chunks.get((x >> 4, z >> 4))

    def get(self, x, y, z):
        ch = self.chunks.get((x >> 4, z >> 4))
        if ch is None:
            return 0
        sy = y >> 4
        a = ch.secs.get(sy)
        if a is None:
            return 0
        return int(a[((y & 15) << 8) | ((z & 15) << 4) | (x & 15)])

    def name(self, x, y, z):
        return self.pal.names[self.get(x, y, z)]

    def set(self, x, y, z, state):
        """state: palette id or string."""
        if isinstance(state, str):
            state = self.pal.add(state)
        ch = self.chunks.get((x >> 4, z >> 4))
        if ch is None:
            raise KeyError(f"no chunk at {x},{z}")
        sy = y >> 4
        a = ch.secs.get(sy)
        if a is None:
            a = np.zeros(4096, dtype=np.uint16)
            ch.secs[sy] = a
        a[((y & 15) << 8) | ((z & 15) << 4) | (x & 15)] = state
        ch.dirty = True
        k = (x, y, z)
        if k in ch.be:
            del ch.be[k]

    def get_box(self, x0, y0, z0, x1, y1, z1):
        """Inclusive box -> array [y,z,x] of palette ids."""
        out = np.zeros((y1 - y0 + 1, z1 - z0 + 1, x1 - x0 + 1), dtype=np.uint16)
        for cx in range(x0 >> 4, (x1 >> 4) + 1):
            for cz in range(z0 >> 4, (z1 >> 4) + 1):
                ch = self.chunks.get((cx, cz))
                if ch is None:
                    continue
                for sy in range(y0 >> 4, (y1 >> 4) + 1):
                    a = ch.secs.get(sy)
                    if a is None:
                        continue
                    a = a.reshape(16, 16, 16)
                    xa, xb = max(x0, cx * 16), min(x1, cx * 16 + 15)
                    za, zb = max(z0, cz * 16), min(z1, cz * 16 + 15)
                    ya, yb = max(y0, sy * 16), min(y1, sy * 16 + 15)
                    out[ya - y0:yb - y0 + 1, za - z0:zb - z0 + 1, xa - x0:xb - x0 + 1] = \
                        a[ya - sy * 16:yb - sy * 16 + 1, za - cz * 16:zb - cz * 16 + 1, xa - cx * 16:xb - cx * 16 + 1]
        return out

    def set_box(self, x0, y0, z0, arr):
        """Write array [y,z,x] of palette ids with corner (x0,y0,z0). Missing chunks are skipped."""
        ny, nz, nx = arr.shape
        x1, y1, z1 = x0 + nx - 1, y0 + ny - 1, z0 + nz - 1
        for cx in range(x0 >> 4, (x1 >> 4) + 1):
            for cz in range(z0 >> 4, (z1 >> 4) + 1):
                ch = self.chunks.get((cx, cz))
                if ch is None:
                    continue
                for sy in range(y0 >> 4, (y1 >> 4) + 1):
                    a = ch.secs.get(sy)
                    if a is None:
                        a = np.zeros(4096, dtype=np.uint16)
                        ch.secs[sy] = a
                    v = a.reshape(16, 16, 16)
                    xa, xb = max(x0, cx * 16), min(x1, cx * 16 + 15)
                    za, zb = max(z0, cz * 16), min(z1, cz * 16 + 15)
                    ya, yb = max(y0, sy * 16), min(y1, sy * 16 + 15)
                    v[ya - sy * 16:yb - sy * 16 + 1, za - cz * 16:zb - cz * 16 + 1, xa - cx * 16:xb - cx * 16 + 1] = \
                        arr[ya - y0:yb - y0 + 1, za - z0:zb - z0 + 1, xa - x0:xb - x0 + 1]
                    ch.dirty = True
                # drop block entities of overwritten positions (callers re-add chests)
                for k in [k for k in ch.be if x0 <= k[0] <= x1 and y0 <= k[1] <= y1 and z0 <= k[2] <= z1]:
                    del ch.be[k]

    def bounds(self):
        xs = [c[0] for c in self.chunks]
        zs = [c[1] for c in self.chunks]
        return min(xs) * 16, min(zs) * 16, max(xs) * 16 + 15, max(zs) * 16 + 15

    # ---- block entities ------------------------------------------------
    def add_chest(self, x, y, z, facing="north"):
        self.set(x, y, z, f"minecraft:chest[facing={facing},type=single,waterlogged=false]")
        ch = self.chunks[(x >> 4, z >> 4)]
        ch.be[(x, y, z)] = Compound({"id": String("minecraft:chest"), "x": Int(x), "y": Int(y), "z": Int(z),
                                     "Items": List[Compound]([])})

    def block_entities(self):
        for ch in self.chunks.values():
            for k, b in ch.be.items():
                yield k, b

    # ---- saving ----------------------------------------------------------
    def save(self, out_folder, level_dat_src=None):
        os.makedirs(os.path.join(out_folder, "region"), exist_ok=True)
        by_region = {}
        for (cx, cz), ch in self.chunks.items():
            by_region.setdefault((cx >> 5, cz >> 5), {})[(cx & 31, cz & 31)] = ch
        for (rx, rz), chs in by_region.items():
            header = bytearray(8192)
            body = bytearray()
            sector = 2
            for (lx, lz), ch in sorted(chs.items(), key=lambda t: t[0][1] * 32 + t[0][0]):
                nbt = ch.to_nbt()
                f = nbtlib.File(nbt)
                bio = io.BytesIO()
                f.write(bio)
                payload = zlib.compress(bio.getvalue(), 6)
                rec = struct.pack(">IB", len(payload) + 1, 2) + payload
                nsec = -(-len(rec) // 4096)
                rec = rec + b"\0" * (nsec * 4096 - len(rec))
                i = lz * 32 + lx
                header[i * 4:i * 4 + 4] = struct.pack(">I", (sector << 8) | nsec)
                header[4096 + i * 4:4096 + i * 4 + 4] = struct.pack(">I", 1)
                body += rec
                sector += nsec
            with open(os.path.join(out_folder, "region", f"r.{rx}.{rz}.mca"), "wb") as fo:
                fo.write(header + body)
        if level_dat_src:
            f = nbtlib.load(level_dat_src)
            d = f["Data"]
            if getattr(self, "spawn", None):
                d["SpawnX"], d["SpawnY"], d["SpawnZ"] = Int(self.spawn[0]), Int(self.spawn[1]), Int(self.spawn[2])
            if "Player" in d:
                del d["Player"]
            d["LevelName"] = String(os.path.basename(out_folder.rstrip("/\\")))
            f.save(os.path.join(out_folder, "level.dat"), gzipped=True)
