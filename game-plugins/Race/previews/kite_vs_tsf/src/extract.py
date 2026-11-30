import sys, os, collections
sys.path.insert(0, r"C:\Users\LeonS\Desktop\Mcc\_candidates\tools")
import numpy as np, mca2tg
RD = sys.argv[1]; OUT = sys.argv[2]
T = {"t1": (260,0,668,407,225,2095), "t2": (246,0,3114,396,255,4624), "t3": (231,0,5625,396,255,7138), "t4": (246,0,9816,411,191,11259)}
for k in sys.argv[3:]:
    x1,y1,z1,x2,y2,z2 = T[k]
    g, pal, st = mca2tg.read_box(RD, x1,y1,z1,x2,y2,z2)
    np.savez_compressed(os.path.join(OUT, k+".npz"), g=g, pal=np.array(pal), org=np.array([x1,y1,z1]))
    cnt = collections.Counter(); u, c = np.unique(g, return_counts=True)
    print(k, g.shape, "solid", int((g>0).sum()), st["chunk_data_versions"])
    for i in np.argsort(-c)[:30]: print("  ", pal[u[i]], c[i])
