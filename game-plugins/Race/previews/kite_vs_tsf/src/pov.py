import sys, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np
from common import load
import views
D = sys.argv[1]; k = sys.argv[2]; direction = int(sys.argv[3]); zs = [int(v) for v in sys.argv[4:]]
g, names, lut, org, graw, praw = load(D, k)
A = np.load(os.path.join(D, k+"_xsec.npy"))
valid = A[:,1] > 50
zz = A[:,0]; cx = A[:,6].copy(); cy = A[:,7].copy()
# fill invalid with interpolation then smooth
idx = np.arange(len(zz))
cx = np.interp(idx, idx[valid], cx[valid]); cy = np.interp(idx, idx[valid], cy[valid])
ker = np.ones(31)/31
cx = np.convolve(np.pad(cx,15,mode='edge'), ker, 'valid'); cy = np.convolve(np.pad(cy,15,mode='edge'), ker, 'valid')
for zw in zs:
    i = int(zw - org[2]); j = i + direction*45
    j = max(0, min(len(zz)-1, j))
    cam = (cx[i]-org[0], cy[i]-org[1]+2, i, cx[j]-org[0], cy[j]-org[1], j)
    out = os.path.join(D, "%s_pov_z%d.png" % (k, zw))
    views.perspective(g, lut, cam, out, w=800, h=450, fov=80, far=220)
    print(out, "eye world", round(cx[i]),round(cy[i]),zw, flush=True)
