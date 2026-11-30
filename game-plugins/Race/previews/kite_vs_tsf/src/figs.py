import sys, os, csv
import numpy as np
from PIL import Image, ImageDraw, ImageFont
S = sys.argv[1]; O = sys.argv[2]
def F(n):
    try: return ImageFont.truetype("arialbd.ttf", n)
    except Exception: return ImageFont.load_default()
def tile(f, w=480, h=270): return Image.open(os.path.join(S, f)).convert("RGB").resize((w, h))
def lab(im, xy, t, n=18):
    d = ImageDraw.Draw(im); x, y = xy
    bb = d.textbbox((x, y), t, font=F(n)); d.rectangle((bb[0]-4, bb[1]-3, bb[2]+4, bb[3]+3), fill=(0,0,0)); d.text((x, y), t, font=F(n), fill=(255,255,255))
# 1 POV comparison
W, H = 480, 270
im = Image.new("RGB", (3*W, 2*H + 60), (25,25,25))
top = [("t1_pov_z720.png", "TSF tunnel 1, s~10: tube ~30 wide, light ahead"), ("t1_pov_z900.png", "TSF t1, s~190: waterfalls = hazards, bright exit"), ("t3_pov_z5900.png", "TSF t3, s~200: one opening, framed by rock")]
bot = [("kite_pov_slalom.png", "Kite, 20 b before slalom 1: 3 frames + E/M/H"), ("kite_pov_needle3.png", "Kite, 26 b before needle 3: wall fills view"), ("kite_pov_lift2.png", "Kite, 24 b before lift 2: no view past gate")]
for i, (f, t) in enumerate(top): im.paste(tile(f), (i*W, 30)); lab(im, (i*W+8, 38), t, 15)
for i, (f, t) in enumerate(bot): im.paste(tile(f), (i*W, 60+H)); lab(im, (i*W+8, 68+H), t, 15)
d = ImageDraw.Draw(im); d.text((8, 5), "TERRA SWOOP FORCE (top) vs KITE FESTIVAL (bottom): what the pilot sees", font=F(18), fill=(255,230,120))
d.text((8, 35+H), "Kite: every 25-30 blocks a full-width painted wall; the next opening is the only exit and nothing behind it is visible", font=F(15), fill=(255,230,120))
im.save(os.path.join(O, "01_pov_tsf_vs_kite.png"))
# 2 rhythm profile
rows = [r for r in csv.DictReader(open(sys.argv[3], encoding="utf-8")) if r["kind"] == "plan"]
ks = np.array([float(r["s"]) for r in rows]); kh = np.array([float(r["b"]) - float(r["a"]) for r in rows])
Wd, Hd = 1400, 620; im = Image.new("RGB", (Wd, Hd), (250,250,248)); d = ImageDraw.Draw(im)
def series(k, a, b, dirn):
    A = np.load(os.path.join(S, k+"_xsec.npy")); m = (A[:,0]>=a)&(A[:,0]<=b)&(A[:,1]>50); B = A[m]
    s = (B[:,0]-a) if dirn > 0 else (b-B[:,0])
    o = np.argsort(s); s = s[o]; w = (B[:,3]-B[:,2]+1)[o]; h = (B[:,5]-B[:,4]+1)[o]
    sm = lambda v: np.convolve(v, np.ones(9)/9, "same")
    return s, sm(w), sm(h)
panels = [("TSF tunnel 1 (easiest)", series("t1", 708, 2027, 1)), ("TSF tunnel 3 (hardest)", series("t3", 5697, 7077, 1)), ("Kite Festival", (ks, np.full_like(ks, 37.0), kh))]
ph = 180; x0 = 70; sx = (Wd-100)/1430.0; ymax = 110
for pi, (name, (s, w, h)) in enumerate(panels):
    y0 = 40 + pi*(ph+15)
    d.rectangle((x0, y0, x0+1430*sx, y0+ph), outline=(160,160,160))
    for v in (20, 40, 60, 80, 100):
        yy = y0+ph-v/ymax*ph; d.line((x0, yy, x0+1430*sx, yy), fill=(225,225,225)); d.text((x0-30, yy-7), str(v), font=F(11), fill=(120,120,120))
    def poly(vals, col):
        pts = [(x0+si*sx, y0+ph-min(v, ymax)/ymax*ph) for si, v in zip(s, vals) if si <= 1430]
        d.line(pts, fill=col, width=2)
    poly(w, (40,110,200)); poly(h, (220,110,30))
    d.text((x0+6, y0+4), name, font=F(15), fill=(0,0,0))
d.text((x0, 8), "Free width (blue) and height (orange) of the flight space along the course, blocks; x = distance flown (0..1430)", font=F(15), fill=(0,0,0))
d.text((x0, Hd-28), "TSF breathes: 17-25 wide squeezes and 60-100 wide chambers every 150-300 blocks. Kite is a constant 37-wide trench (gate walls not shown).", font=F(14), fill=(0,0,0))
im.save(os.path.join(O, "02_rhythm_width_height.png"))
# 3,4 top+side
for k, n in (("t1", "03_tsf_t1_top_and_side.png"), ("t3", "04_tsf_t3_top_and_side.png")):
    a = Image.open(os.path.join(S, k+"_ts.png")); a = a.resize((a.width*2, a.height*2), Image.NEAREST)
    c = Image.new("RGB", (a.width, a.height+30), (25,25,25)); c.paste(a, (0, 30))
    ImageDraw.Draw(c).text((6, 6), "TSF %s: top (roof) and side (from -x). Course runs left->right, ~1360 blocks, ~190 blocks of drop" % ("tunnel 1" if k=="t1" else "tunnel 3"), font=F(15), fill=(255,230,120))
    c.save(os.path.join(O, n))
# 5 sheets
for k, n in (("t2_sheet.png", "05_tsf_t2_pov_sheet.png"), ("t3_sheet.png", "06_tsf_t3_pov_sheet.png"), ("t1_pov_sheet.png", "07_tsf_t1_pov_sheet.png")):
    Image.open(os.path.join(S, k)).save(os.path.join(O, n))
# 8 opening sizes to scale
im = Image.new("RGB", (1300, 330), (250,250,248)); d = ImageDraw.Draw(im); u = 6
items = [("TSF t1 tightest", 17, 19, (120,120,120)), ("TSF t2 tightest", 13, 15, (120,120,120)), ("TSF t3 tightest", 11, 11, (120,120,120)),
         ("Kite lime (easy)", 9, 9, (90,190,50)), ("Kite orange", 6, 6, (240,140,30)), ("Kite red", 3, 3, (210,40,40)), ("Kite finish slit", 1, 12, (0,0,0)),
         ("NEW lime", 15, 15, (90,190,50)), ("NEW orange", 9, 9, (240,140,30))]
x = 20
for name, w, h, c in items:
    d.rectangle((x, 280-h*u, x+w*u, 280), fill=c); d.text((x, 285), name, font=F(12), fill=(0,0,0)); d.text((x, 300), "%dx%d" % (w, h), font=F(12), fill=(0,0,0))
    x += max(w*u, 95) + 22
d.text((20, 8), "Openings to scale (1 block = 6 px). TSF's tightest squeeze in its HARDEST tunnel is wider than Kite's easy line.", font=F(15), fill=(0,0,0))
im.save(os.path.join(O, "08_opening_sizes_to_scale.png"))
print("ok")
