import sys, json; sys.path.insert(0, '.')
import ll_forks as F, ll_routes as RT, numpy as np, math
from PIL import Image, ImageDraw
o = F.build(); HL = o['hard']; land = o['land']; org = o['org']
SP = r'C:/Users/LeonS/AppData/Local/Temp/claude/3ce71e194a20101d/adb21d58-93cf-493d-abe5-7c5a160bc899/scratchpad/'

def tan(i, k=8): t = HL[min(len(HL) - 1, i + k)] - HL[max(0, i - k)]; return t / np.hypot(*t)

def build(spec):
    e0, e1 = spec['e0'], spec['e1']; E, X = HL[e0], HL[e1]
    tE = HL[e0 + 8] - HL[e0]; tE /= np.hypot(*tE); tX = HL[e1] - HL[e1 - 8]; tX /= np.hypot(*tX)
    pts = [E, E + tE * spec['d1']] + [np.array(c, float) for c in spec['c']] + [X - tX * spec['dk'], X]
    # the first and last 'corners' (lead / tail ends) are fillet corners too, so give them the radius
    R = spec['R']; ncorner = len(pts) - 2
    if not isinstance(R, list): R = [R] * ncorner
    return RT.fillet(pts, R)

def minr(P, k=8):
    P = F.resample(P, 1.0); r = 1e9
    for i in range(k, len(P) - k):
        a, b, c = P[i - k], P[i], P[i + k]
        ab, bc, ca = np.hypot(*(a - b)), np.hypot(*(b - c)), np.hypot(*(c - a))
        area = abs((b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])) / 2
        if area > 1e-6: r = min(r, ab * bc * ca / (4 * area))
    return r

def land_frac(P):
    ix = np.clip(np.round(P[:, 0]).astype(int) - org[0], 0, land.shape[0] - 1); iz = np.clip(np.round(P[:, 1]).astype(int) - org[1], 0, land.shape[1] - 1); return land[ix, iz].mean()

def clear(P, e0, e1, skip=60):
    # distance from the middle of P to the hard line, excluding hard points within `skip` of the section ends
    Q = P[skip:-skip:2]; H = HL[::2]
    return np.sqrt(((Q[:, None] - H[None]) ** 2).sum(-1)).min()

def report(name, spec, ratio=1.75):
    P = build(spec); Lh = F.length(HL[spec['e0']:spec['e1'] + 1]); L = F.length(P)
    print(name, 'Lh', round(Lh), 'L', round(L), 'ratio', round(L / Lh, 2), 'minR', round(minr(P)), 'land', round(land_frac(P), 2), 'clear', round(clear(P, spec['e0'], spec['e1'])))
    return P

def draw(paths, fname, box=None):
    sc = 3; im = Image.fromarray(np.where(land.T, np.uint8(90), np.uint8(20))).convert('RGB').resize((land.shape[0] * sc, land.shape[1] * sc), Image.NEAREST)
    d = ImageDraw.Draw(im); px = lambda p: ((p[0] - org[0]) * sc, (p[1] - org[1]) * sc)
    d.line([px(p) for p in HL], fill=(255, 60, 60), width=3)
    cols = [(80, 255, 120), (80, 200, 255), (255, 200, 0), (255, 100, 255), (200, 255, 255), (255, 160, 80)]
    for k, P in enumerate(paths): d.line([px(p) for p in P], fill=cols[k % 6], width=3)
    for x in range(-260, 180, 20): d.text(px((x, 102)), str(x), fill=(255, 255, 0))
    for z in range(100, 520, 20): d.text(px((-270, z)), str(z), fill=(255, 255, 0))
    if box: im = im.crop((int((box[0] - org[0]) * sc), int((box[1] - org[1]) * sc), int((box[2] - org[0]) * sc), int((box[3] - org[1]) * sc)))
    im.save(SP + fname)
