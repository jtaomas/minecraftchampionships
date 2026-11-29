import re
def load(path):
    pads, chests = [], []
    for ln in open(path):
        m = re.match(r"\s*- \{ slot: \d+, center: \[(-?\d+), (-?\d+), (-?\d+)\]", ln)
        if m: pads.append(tuple(int(v) for v in m.groups()))
        m = re.match(r"\s*- \{ pos: \[(-?\d+), (-?\d+), (-?\d+)\], tier: (\w+) \}", ln)
        if m: chests.append((int(m[1]), int(m[2]), int(m[3]), m[4]))
    return pads, chests
