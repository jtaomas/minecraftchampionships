import sys, os
sys.path.insert(0, r"C:\Users\LeonS\Desktop\Mcc\tools"); sys.path.insert(0, r"C:\Users\LeonS\Desktop\Mcc\game-plugins\Race\tools\b")
import numpy as np
import render_preview as rp
def load(D, k):
    z = np.load(os.path.join(D, k+".npz")); g = z["g"]; pal = [str(p) for p in z["pal"]]
    names = ["air"]; canon = {}; remap = np.zeros(len(pal), np.uint16)
    for i, p in enumerate(pal):
        if i == 0: continue
        n = p.split("[")[0]
        if rp.resolve_block(n) is None: continue
        if n not in canon: canon[n] = len(names); names.append(n)
        remap[i] = canon[n]
    g2 = remap[g]
    lut = rp.build_luts(names)
    lut["glass"] = np.array([("glass" in nm) for nm in names], bool)
    return g2, names, lut, z["org"], g, pal
