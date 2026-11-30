import sys, os, re
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np
from common import load
D = sys.argv[1]
pat = re.compile(r"wool|concrete$|glazed|lantern|glowstone|shroomlight|end_rod|lamp|froglight|beacon|torch|iron_block|gold_block|emerald_block|diamond_block|banner|sign|redstone_block|magma|crying|stained_glass|light$|campfire|candle|chain|bars|fence")
for k in sys.argv[2:]:
    g, names, lut, org, graw, praw = load(D, k)
    xs = np.load(os.path.join(D, k+"_xsec.npy"))
    print(k)
    for i, p in enumerate(praw):
        b = p.split("[")[0].split(":")[-1]
        if not pat.search(b): continue
        m = np.nonzero(graw == i)
        if len(m[0]) < 20: continue
        z = m[2] + org[2]; y = m[1]+org[1]
        h, e = np.histogram(z, bins=12, range=(org[2], org[2]+g.shape[2]))
        print("  %-45s %6d  y%d-%d  zbins %s" % (p[:45], len(z), y.min(), y.max(), " ".join(str(v) for v in h)))
