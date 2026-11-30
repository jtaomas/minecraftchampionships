import sys, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np
from common import load
D = sys.argv[1]
for k in sys.argv[2:]:
    g, names, lut, org, graw, praw = load(D, k)
    solid = (graw > 0)
    # treat water/lava as non-air for flying? keep as solid-ish (death on liquid) -> solid
    X,Y,Z = solid.shape
    # interior: air with solid somewhere above and below in column, and somewhere to -x and +x
    above = np.flip(np.maximum.accumulate(np.flip(solid,1),1),1)  # any solid at >= y
    below = np.maximum.accumulate(solid,1)
    left = np.maximum.accumulate(solid,0); right = np.flip(np.maximum.accumulate(np.flip(solid,0),0),0)
    inside = (~solid) & above & below & left & right
    rows = []
    for z in range(Z):
        sl = inside[:,:,z]
        n = sl.sum()
        if n == 0: rows.append((z+org[2], 0,0,0,0,0,0,0)); continue
        xs, ys = np.nonzero(sl)
        # biggest connected component
        yc = int(np.median(ys)); row = sl[:, yc].astype(int); comps = int(((np.diff(np.r_[0,row,0]))==1).sum())
        rows.append((z+org[2], len(xs), xs.min()+org[0], xs.max()+org[0], ys.min()+org[1], ys.max()+org[1], xs.mean()+org[0], ys.mean()+org[1], comps))
    np.save(os.path.join(D, k+"_xsec.npy"), np.array([r if len(r)==9 else r+(0,) for r in rows], float))
    A = np.array([r if len(r)==9 else r+(0,) for r in rows], float)
    print(k)
    for i in range(0, Z, 40):
        r = A[i]; print("  z%5d area%5d x%4d-%4d (w%3d) y%4d-%4d (h%3d) c(%.0f,%.0f) comps%d" % (r[0], r[1], r[2], r[3], r[3]-r[2]+1, r[4], r[5], r[5]-r[4]+1, r[6], r[7], r[8]))
