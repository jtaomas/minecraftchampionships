"""Pre-upgrade sanitise of a LEGACY (pre-1.13) Anvil world copy, in place. Data only.
- puts every chunk into the region slot of its stored xPos/zPos (some legacy worlds hold stray copies in wrong slots,
  which Paper otherwise treats as corrupt and regenerates); a copy in its own slot wins
- drops all Entities (mobs, item frames, ...) and TileTicks
- removes command blocks / spawners (blocks -> air, tile entity removed)
- level.dat: no player, safe gamerules (no fire tick, no random tick, no mobs, spawn chunk radius 0)
python -I legacy_prep.py <copy of the legacy world>   (then: Paper 1.21.1 --forceUpgrade --eraseCache on that copy, in a
throwaway server folder with no plugins; the upgraded copy becomes <SCR>/src/<map> for build_<map>.py)
"""
import sys, os, io, struct, zlib, gzip, collections
sys.path.append(os.path.expanduser(r"~\AppData\Roaming\Python\Python313\site-packages"))
import numpy as np, nbtlib
from nbtlib import List, Compound, String

W = sys.argv[1]
BAD_BLOCKS = {137, 52, 210, 211, 46, 90, 119, 209, 255}  # command, spawner, chain/repeating cmd, tnt, portal, end portal, end gateway, structure
BAD_TE = {"Control", "MobSpawner", "minecraft:command_block", "minecraft:mob_spawner"}
st = collections.Counter()
# pass 1: every chunk by its STORED position (xPos/zPos); a copy in the matching slot wins over stray copies
byp = {}
for fn in sorted(os.listdir(os.path.join(W, "region"))):
    if not fn.endswith(".mca"):
        continue
    rx, rz = int(fn.split(".")[1]), int(fn.split(".")[2])
    b = open(os.path.join(W, "region", fn), "rb").read()
    for i in range(1024):
        o = struct.unpack(">I", b"\0" + b[i * 4:i * 4 + 3])[0]
        if not o:
            continue
        off = o * 4096
        ln, ct = struct.unpack(">IB", b[off:off + 5])
        raw = b[off + 5:off + 4 + ln]
        data = zlib.decompress(raw) if ct == 2 else gzip.decompress(raw)
        nb = nbtlib.File.parse(io.BytesIO(data))
        L = nb["Level"]
        px, pz = int(L["xPos"]), int(L["zPos"])
        good = (px, pz) == (rx * 32 + (i & 31), rz * 32 + (i >> 5))
        if good:
            st["slot_ok"] += 1
        else:
            st["slot_stray"] += 1
        if (px, pz) not in byp or (good and not byp[(px, pz)][0]):
            byp[(px, pz)] = (good, nb)
regs = {}
for (px, pz), (good, nb) in byp.items():
    regs.setdefault((px >> 5, pz >> 5), {})[(pz & 31) * 32 + (px & 31)] = nb
for fn in list(os.listdir(os.path.join(W, "region"))):
    os.remove(os.path.join(W, "region", fn))
for (rx, rz), m in regs.items():
    p = os.path.join(W, "region", "r.%d.%d.mca" % (rx, rz))
    chunks = {}
    for i, nb in m.items():
        bio = io.BytesIO(); nb.write(bio); chunks[i] = zlib.compress(bio.getvalue(), 6)
    header = bytearray(8192); body = bytearray(); sector = 2
    for i, payload in sorted(chunks.items()):
        rec = struct.pack(">IB", len(payload) + 1, 2) + payload
        n = -(-len(rec) // 4096); rec += b"\0" * (n * 4096 - len(rec))
        header[i * 4:i * 4 + 4] = struct.pack(">I", (sector << 8) | n)
        body += rec; sector += n
    open(p, "wb").write(header + body)
for fn in sorted(os.listdir(os.path.join(W, "region"))):
    p = os.path.join(W, "region", fn)
    b = bytearray(open(p, "rb").read())
    chunks = {}
    for i in range(1024):
        o = struct.unpack(">I", b"\0" + bytes(b[i * 4:i * 4 + 3]))[0]
        if not o:
            continue
        off = o * 4096
        ln, ct = struct.unpack(">IB", b[off:off + 5])
        raw = b[off + 5:off + 4 + ln]
        data = zlib.decompress(raw) if ct == 2 else gzip.decompress(raw)
        nb = nbtlib.File.parse(io.BytesIO(data))
        L = nb["Level"]
        st["entities"] += len(L.get("Entities", []))
        L["Entities"] = List[Compound]([])
        if "TileTicks" in L:
            st["tileticks"] += len(L["TileTicks"])
            L["TileTicks"] = List[Compound]([])
        tes = []
        for t in L.get("TileEntities", []):
            if str(t.get("id")) in BAD_TE:
                st["te:" + str(t["id"])] += 1
                continue
            tes.append(t)
        L["TileEntities"] = List[Compound](tes)
        for s in L["Sections"]:
            bl = np.array(s["Blocks"], dtype=np.uint8)
            if "Add" in s:
                ad = np.array(s["Add"], dtype=np.uint8)
                if ad.any():
                    st["add_nonzero"] += 1
            m = np.isin(bl, list(BAD_BLOCKS))
            if m.any():
                for v, c in zip(*np.unique(bl[m], return_counts=True)):
                    st["blk:%d" % v] += int(c)
                bl[m] = 0
                s["Blocks"] = nbtlib.ByteArray(bl.astype(np.int8))
        bio = io.BytesIO()
        nb.write(bio)
        chunks[i] = zlib.compress(bio.getvalue(), 6)
    header = bytearray(8192)
    body = bytearray()
    sector = 2
    for i, payload in sorted(chunks.items()):
        rec = struct.pack(">IB", len(payload) + 1, 2) + payload
        n = -(-len(rec) // 4096)
        rec += b"\0" * (n * 4096 - len(rec))
        header[i * 4:i * 4 + 4] = struct.pack(">I", (sector << 8) | n)
        
        body += rec
        sector += n
    open(p, "wb").write(header + body)
    st["chunks"] += len(chunks)
f = nbtlib.load(os.path.join(W, "level.dat"))
d = f["Data"]
for k in ("Player",):
    if k in d:
        del d[k]
gr = d.setdefault("GameRules", Compound())
for k, v in {"doFireTick": "false", "randomTickSpeed": "0", "doMobSpawning": "false", "spawnChunkRadius": "0",
             "doDaylightCycle": "false", "doWeatherCycle": "false", "commandBlockOutput": "false"}.items():
    gr[k] = String(v)
f.save()
print(dict(st))
print("DataVersion", d.get("DataVersion"), "version", d.get("Version"), "gen", d.get("generatorName"), d.get("generatorOptions"))
