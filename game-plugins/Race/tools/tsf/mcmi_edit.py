"""Small MCMI (blocks.mcmi.gz) editor for post-processing the TSF maps: load, set / remove cells, save.
Format: gzip("MCMI", int version, int palette count, palette (UTF), int n, n * (short x, short y, short z, int palette idx))."""
import gzip, struct
AIR = "minecraft:air"

class Mcmi:
    def __init__(self, path):
        self.path = path
        d = gzip.open(path, "rb").read()
        assert d[:4] == b"MCMI"
        self.version, = struct.unpack(">i", d[4:8]); o = 8
        n, = struct.unpack(">i", d[o:o + 4]); o += 4
        self.pal = []
        for _ in range(n):
            l, = struct.unpack(">H", d[o:o + 2]); o += 2
            self.pal.append(d[o:o + l].decode()); o += l
        n, = struct.unpack(">i", d[o:o + 4]); o += 4
        self.cells = {}
        for i in range(n):
            x, y, z, p = struct.unpack(">hhhi", d[o + i * 10:o + i * 10 + 10])
            self.cells[(x, y, z)] = self.pal[p]

    def get(self, x, y, z):
        n = self.cells.get((x, y, z))
        return None if n is None or n.split("[")[0] in (AIR, "minecraft:cave_air", "minecraft:void_air") else n

    def set(self, x, y, z, name): self.cells[(x, y, z)] = name

    def save(self, path=None):
        names = sorted(set(self.cells.values()) | {AIR}, key=lambda n: (n != AIR, n))
        idx = {n: i for i, n in enumerate(names)}
        out = bytearray(b"MCMI") + struct.pack(">i", self.version) + struct.pack(">i", len(names))
        for n in names:
            b = n.encode(); out += struct.pack(">H", len(b)) + b
        out += struct.pack(">i", len(self.cells))
        for (x, y, z), n in sorted(self.cells.items()):
            out += struct.pack(">hhhi", x, y, z, idx[n])
        with gzip.open(path or self.path, "wb") as f: f.write(bytes(out))
