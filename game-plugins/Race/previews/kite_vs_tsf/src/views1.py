import sys, os
import sys, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, r"C:\Users\LeonS\Desktop\Mcc\tools"); sys.path.insert(0, r"C:\Users\LeonS\Desktop\Mcc\game-plugins\Race\tools\b")
import numpy as np
from PIL import Image
import render_preview as rp
from common import load
D = sys.argv[1]
for k in sys.argv[2:]:
    g, pal, lut, org, graw, praw = load(D, k)

    X,Y,Z = g.shape
    # top: highest solid per column
    solid = g > 0
    hy = np.where(solid.any(1), Y-1-np.argmax(solid[:, ::-1, :], axis=1), -1)
    ids = np.take_along_axis(g, np.clip(hy,0,Y-1)[:,None,:], 1)[:,0,:]
    col = lut["top"][ids] * (0.5 + 0.5*np.clip(hy/ Y,0,1))[...,None]
    col[hy<0] = 0.1
    im = Image.fromarray((np.clip(col.transpose(1,0,2),0,1)*255).astype(np.uint8))  # rows=z, cols=x
    im.save(os.path.join(D, k+"_top.png"))
    # side: look from -x, nearest solid
    fx = np.where(solid.any(0), np.argmax(solid, axis=0), -1)  # (Y,Z)
    ids = np.take_along_axis(g, np.clip(fx,0,X-1)[None], 0)[0]
    col = lut["side"][ids] * (1 - 0.5*np.clip(fx/X,0,1))[...,None]; col[fx<0] = (0.6,0.75,0.9)
    Image.fromarray((np.clip(col[::-1],0,1)*255).astype(np.uint8)).save(os.path.join(D, k+"_sideX.png"))
    # air map along z: for each z, which (x,y) columns are air bounded? print min solid y per z (floor) median
    floor = np.where(solid.any(1), np.argmax(solid,axis=1), -1)  # (X,Z) lowest solid
    print(k, lut.keys() if k=="t1" else "")
