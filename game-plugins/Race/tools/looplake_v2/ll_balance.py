"""Time balance of the Loop Lake shortcut design: clean times from the boat speed model, hit penalties from a tick simulation,
expected times for three skill levels, lap and race totals. Writes 03_time_balance.png and balance.json."""
import sys, os, json, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
import numpy as np
from PIL import Image, ImageDraw, ImageFont
import ll_forks as F

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "previews", "looplake_v2", "schematics")
CRUISE = 0.93          # a decent player drives ~93 % of the model's ideal speed (line wobble, small wall scrapes)

# ---- hit penalties: tick simulation of a boat on packed ice (accel 0.04, friction 0.98) -------------------------------
def sim_hit(kind, v0=1.15, sf=0.93, sn=25):
    """Seconds lost versus carrying on at v0 b/tick (the clean cruise on a trap cut)."""
    v = v0; lost_dist = 0.0; t = 0
    if kind == "shove":   # engine: velocity = push (0.7 b/tick sideways) + 25 % of old; then 25 ticks of x0.93 damping
        v = 0.25 * v0; slow = sn
    elif kind == "slow":  # velocity halved, then 25 ticks of x0.93
        v = 0.5 * v0; slow = sn
    elif kind == "kill":  # back to the checkpoint (avg 60 blocks behind), boat at rest, 1 s of respawn
        lost_dist = 60.0; v = 0.0; slow = 0; t0 = 20
    ticks = 0
    if kind == "kill": ticks = 20
    dist = 0.0
    # wall clock until the boat has regained v0 (within 3 %), travelled distance compared with v0 * time
    while True:
        if kind != "kill" and ticks < slow: v *= sf
        v = (v + 0.04) * 0.98 if v < v0 * 0.99 + 0 else v0
        v = min(v, v0)
        dist += v; ticks += 1
        if v >= v0 * 0.97 or ticks > 600: break
    lost = (ticks * v0 - dist + lost_dist) / v0 / 20.0
    return lost + {"slow": 0.3, "shove": 0.8, "kill": 1.5}[kind]       # + steering recovery / respawn countdown

PEN_DEFAULT = {k: sim_hit(k) for k in ("slow", "shove", "kill")}
PEN = {k: sim_hit(k, sf=0.90, sn=50) for k in ("slow", "shove")}; PEN["kill"] = sim_hit("kill")    # proposed hit tuning: x0.90 for 2.5 s
MIX_HARD = (0.55, 0.35, 0.10)      # shove / slow / kill share of hits on a hard cut ("kill is rare")
MIX_MED = (0.60, 0.40, 0.0)
def mix_pen(m): return m[0] * PEN["shove"] + m[1] * PEN["slow"] + m[2] * PEN["kill"]

# traps per line (hits are attempted per trap) and chance to hit a trap, per skill
TRAPS = {"F1": (5, 2, 0), "F2": (4, 2, 0), "F3": (4, 2, 0), "F4": (4, 2, 0), "F5": (5, 2, 0)}   # hard, medium, easy traps
PHIT = {"skilled": {"hard": 0.12, "med": 0.05, "easy": 0.02}, "decent": {"hard": 0.28, "med": 0.13, "easy": 0.05}, "novice": {"hard": 0.48, "med": 0.25, "easy": 0.10}}

def main():
    o = F.build(); HL = o["hard"]; scale = 1530.0 / F.length(HL)    # report lengths on the map note's 1,530 (smoothing shortens the line)
    clo = F.closure()
    rows = []
    for f in o["forks"]:
        tH, vH = F.line_time(HL[f["i0"]:f["i1"] + 1], 12)
        r = dict(id=f["id"], kind=f["kind"], LH=F.length(HL[f["i0"]:f["i1"] + 1]) * scale, tH=tH / CRUISE)
        for key, nm, w in (("med_line", "med", 17), ("easy_line", "easy", 19)):
            L = f.get(key)
            if L is None: r["L" + nm] = None; r["t" + nm] = None; continue
            t, v = F.line_time(L, w); r["L" + nm] = F.length(L) * scale; r["t" + nm] = t / CRUISE
        r["traps"] = TRAPS[f["id"]]
        rows.append(r)
    # shared course time: everything outside the forks + closure
    shared = []; prev = 36
    for f in o["forks"]: shared.append(HL[prev:f["i0"] + 1]); prev = f["i1"]
    shared.append(HL[prev:]); shared.append(clo)
    t_shared = sum(F.line_time(S, 17)[0] for S in shared if len(S) > 20) / CRUISE
    L_shared = sum(F.length(S) for S in shared) * 1.0
    for r in rows: r["pen_h"] = mix_pen(MIX_HARD); r["pen_m"] = mix_pen(MIX_MED)
    def exp_time(r, line, skill):
        n = r["traps"][{"hard": 0, "med": 1, "easy": 2}[line]]
        base = r["t" + {"hard": "H", "med": "med", "easy": "easy"}[line]]
        if base is None: return None
        pen = mix_pen(MIX_HARD) if line == "hard" else mix_pen(MIX_MED)
        return base + n * PHIT[skill][line] * pen
    res = dict(pen=PEN, pen_default=PEN_DEFAULT, mixpen=dict(hard=mix_pen(MIX_HARD), med=mix_pen(MIX_MED)), shared_t=t_shared, shared_L=L_shared, rows=rows)
    # lap totals
    def lap(sel, skill=None):
        t = t_shared; Lt = L_shared
        for r in rows:
            line = sel(r)
            if line == "med" and r["tmed"] is None: line = "hard"
            base = r["t" + {"hard": "H", "med": "med", "easy": "easy"}[line]]
            t += (exp_time(r, line, skill) if skill else base)
            Lt += r["L" + {"hard": "H", "med": "med", "easy": "easy"}[line]]
        return t, Lt
    for nm in ("hard", "med", "easy"):
        res["lap_" + nm] = lap(lambda r, nm=nm: nm)
        for sk in PHIT: res["lap_%s_%s" % (nm, sk)] = lap(lambda r, nm=nm: nm, sk)[0]
    # best mix per skill: the line with the smaller expected time at each fork
    for sk in PHIT:
        t = t_shared; picks = []
        for r in rows:
            c = {ln: exp_time(r, ln, sk) for ln in ("hard", "med", "easy") if exp_time(r, ln, sk) is not None}
            ln = min(c, key=c.get); picks.append(ln); t += c[ln]
        res["mix_" + sk] = (t, picks)
    start = 5.0   # standing start: 5 s to cruise
    res["race"] = {nm: 2 * res["lap_" + nm][0] + start for nm in ("hard", "med", "easy")}
    for sk in PHIT:
        res["race_" + sk] = {nm: 2 * res["lap_%s_%s" % (nm, sk)] + start for nm in ("hard", "med", "easy")}
        res["race_mix_" + sk] = 2 * res["mix_" + sk][0] + start
    json.dump(res, open(os.path.join(OUT, "balance.json"), "w"), indent=1, default=float)
    render(res)
    return res

def fmt(t): return "%d:%04.1f" % (int(t // 60), t % 60)

def render(R):
    try:
        fb = ImageFont.truetype("C:/Windows/Fonts/arialbd.ttf", 22); fm = ImageFont.truetype("C:/Windows/Fonts/arial.ttf", 17); fs = ImageFont.truetype("C:/Windows/Fonts/arial.ttf", 14); ft = ImageFont.truetype("C:/Windows/Fonts/arialbd.ttf", 30)
    except Exception: fb = fm = fs = ft = ImageFont.load_default()
    W = 1500; im = Image.new("RGB", (W, 1130), (20, 24, 36)); d = ImageDraw.Draw(im)
    d.text((20, 14), "LOOP LAKE - TIME BALANCE PER FORK AND PER LAP (model, not measured in game)", font=ft, fill=(255, 255, 255))
    d.text((20, 54), "Boat model: accel 0.04 b/tick^2, packed ice friction 0.98 (39 b/s terminal), corner cap sqrt(0.04 R); a decent player drives 93 % of it. Lengths on the 1,530 block map-note scale.", font=fs, fill=(190, 200, 220))
    d.text((20, 74), "Hit = engine shove (0.7 b/tick push, 25 % of speed kept, 25 ticks of x0.93) / slow (half speed, 25 ticks of x0.93) / kill (back ~60 blocks, standing restart).", font=fs, fill=(190, 200, 220))
    # --- penalties
    y = 108
    d.text((20, y), "Cost of one hit (seconds lost against a clean run) - PROPOSED tuning: slow-factor 0.90 for 50 ticks", font=fb, fill=(255, 205, 60)); y += 32
    for i, (k, tx) in enumerate((("slow", "SLOW"), ("shove", "SHOVE"), ("kill", "KILL"))):
        d.text((30 + i * 300, y), "%s  %.1f s" % (tx, R["pen"][k]), font=fm, fill=(235, 235, 240))
    d.text((20, y + 24), "engine defaults (x0.93 for 25 ticks) would cost: slow %.1f s, shove %.1f s, kill %.1f s" % (R["pen_default"]["slow"], R["pen_default"]["shove"], R["pen_default"]["kill"]), font=fs, fill=(190, 200, 220))
    d.text((930, y), "hard-cut mix 55/35/10 -> %.1f s per hit | medium mix 60/40/0 -> %.1f s" % (R["mixpen"]["hard"], R["mixpen"]["med"]), font=fm, fill=(235, 235, 240)); y += 62
    # --- fork table
    d.text((20, y), "Per fork (clean time, then expected time with typical mistakes for a decent player)", font=fb, fill=(255, 205, 60)); y += 34
    cols = [20, 120, 330, 520, 720, 930, 1130, 1320]
    hdr = ["fork", "kind", "HARD  len / clean / decent", "MEDIUM  len / clean / decent", "EASY  len / clean / decent", "traps H/M/E", "easy costs extra (clean)", "hits to break even"]
    for c, h in zip(cols, hdr): d.text((c, y), h, font=fs, fill=(150, 170, 210))
    y += 24
    for r in R["rows"]:
        def cell(ln, L, t):
            if L is None: return "-"
            n = r["traps"][{"hard": 0, "med": 1, "easy": 2}[ln]]
            e = t + n * PHIT["decent"][ln] * (R["mixpen"]["hard"] if ln == "hard" else R["mixpen"]["med"])
            return "%d / %.1f s / %.1f s" % (round(L), t, e)
        eh = r["tH"] + r["traps"][0] * PHIT["decent"]["hard"] * R["mixpen"]["hard"]
        ee = r["teasy"] + r["traps"][2] * PHIT["decent"]["easy"] * R["mixpen"]["med"]
        vals = [r["id"], r["kind"], cell("hard", r["LH"], r["tH"]), cell("med", r["Lmed"], r["tmed"] if r["tmed"] else 0), cell("easy", r["Leasy"], r["teasy"]),
                "%d / %d / %d" % r["traps"], "+%.1f s" % (r["teasy"] - r["tH"]), "%.1f hits (%.1f s each)" % ((r["teasy"] - r["tH"]) / R["mixpen"]["hard"], R["mixpen"]["hard"])]
        for c, v in zip(cols, vals): d.text((c, y), v, font=fm, fill=(235, 235, 240))
        y += 28
    y += 18
    # --- lap table
    d.text((20, y), "Whole lap and the 2-lap race (shared course %.0f blocks incl. the loop back, %.0f s)" % (R["shared_L"], R["shared_t"]), font=fb, fill=(255, 205, 60)); y += 34
    cols2 = [20, 300, 560, 800, 1060, 1280]
    hdr2 = ["pick at every fork", "lap length", "lap clean", "2 laps clean", "2 laps, skilled", "2 laps, decent / novice"]
    for c, h in zip(cols2, hdr2): d.text((c, y), h, font=fs, fill=(150, 170, 210))
    y += 24
    for nm, lab in (("hard", "always HARD"), ("med", "always MEDIUM*"), ("easy", "always EASY")):
        t, L = R["lap_" + nm]
        vals = [lab, "%d blocks" % round(L), fmt(t), fmt(R["race"][nm]), fmt(R["race_skilled"][nm]), "%s / %s" % (fmt(R["race_decent"][nm]), fmt(R["race_novice"][nm]))]
        for c, v in zip(cols2, vals): d.text((c, y), v, font=fm, fill=(235, 235, 240))
        y += 28
    for sk in ("skilled", "decent", "novice"):
        t, picks = R["mix_" + sk]
        d.text((20, y), "best pick for a %s player: %s -> 2 laps %s" % (sk, " ".join(p[0].upper() for p in picks), fmt(R["race_mix_" + sk])), font=fm, fill=(120, 230, 150)); y += 26
    d.text((20, y), "* forks F1 and F4 have no medium line, they stay hard.", font=fs, fill=(150, 170, 210)); y += 28
    d.text((20, y), "Reading it: a clean hard run beats a clean easy run at every fork, by design. But easy costs 14-16 s extra per fork while a hard cut costs a decent player ~4 s", font=fm, fill=(235, 235, 240)); y += 22
    d.text((20, y), "in expected hits, so at 2x length nobody should ever pick easy. To make easy fair: shrink the gap (easy ~1.5x, gentle wide curves) and/or raise hit cost (SHORTCUTS_DESIGN.md).", font=fm, fill=(235, 235, 240))
    im.crop((0, 0, W, y + 50)).save(os.path.join(OUT, "03_time_balance.png"))

if __name__ == "__main__":
    R = main()
    print(json.dumps({k: v for k, v in R.items() if k != "rows"}, indent=1, default=float))
    for r in R["rows"]: print(r)
