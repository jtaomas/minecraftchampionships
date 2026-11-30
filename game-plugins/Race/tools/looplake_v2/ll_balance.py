"""Loop Lake revision 2 time balance. Clean times come from the boat speed model on the real drawn lines (smooth easy arcs lose little speed in
corners, the hard line's tight turns lose a lot). Traps on the hard / medium cuts cost time per hit (tick simulation of the hit modes) and a small
clean-pass delay. Three skill levels. Writes 03_time_balance.png and balance.json."""
import sys, os, json, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
import numpy as np
from PIL import Image, ImageDraw
import ll_forks as F
from ll_plan import font

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "previews", "looplake_v2", "schematics")
SKILLS = ("skilled", "decent", "novice")

# ---- how well each skill drives each kind of line (share of the model's ideal speed) -----------------------------------------
EFF = {"skilled": {"hard": 0.97, "med": 0.98, "easy": 0.99, "shared": 0.98},
       "decent":  {"hard": 0.92, "med": 0.94, "easy": 0.96, "shared": 0.94},
       "novice":  {"hard": 0.84, "med": 0.88, "easy": 0.93, "shared": 0.90}}
BASEP = {"skilled": 0.08, "decent": 0.20, "novice": 0.40}      # chance to take a hit from one trap on the hard cut (times the trap's weight)
MEDF = 0.5                                                      # medium traps are half as nasty
DELAY = {"skilled": 0.05, "decent": 0.18, "novice": 0.40}      # seconds lost per trap even when you dodge (line jogs, throttle lifts)
WIDTH = {"hard": 12, "med": 17, "easy": 19}
START = 5.0
CHIC_T = 0.7      # clean seconds lost per built chicane (slalom of +-5 blocks, radius about 12, at cruise speed)

# trap table: letter -> (name, hit mode, weight = how likely a given player is to be caught)
TRAP = {"S": ("shutter chicane", "slow", 0.8), "L": ("rolling log", "shove", 0.9), "T": ("falling timber", "kill", 1.0), "C": ("crusher pair", "shove", 1.2),
        "B": ("sweeping boom", "shove", 0.9), "P": ("paddle wheel", "shove", 1.3), "G": ("drifting barge", "slow", 0.7),
        "V": ("pit (steer round)", "slow", 0.35), "K": ("pinch gate", "slow", 0.2)}   # rev 3 F4: pits / pinch are driving, not traps


def sim_hit(kind, v0=1.15, sf=0.90, sn=50):
    """Seconds lost against carrying on at v0 b/tick (clean cruise on a trap cut), boat on packed ice (accel 0.04, friction 0.98)."""
    v = v0; lost_dist = 0.0; ticks = 0; dist = 0.0
    if kind == "shove": v = 0.25 * v0; slow = sn
    elif kind == "slow": v = 0.5 * v0; slow = sn
    else: lost_dist = 60.0; v = 0.0; slow = 0; ticks = 20
    while True:
        if kind != "kill" and ticks < slow: v *= sf
        v = (v + 0.04) * 0.98 if v < v0 * 0.99 else v0
        v = min(v, v0); dist += v; ticks += 1
        if v >= v0 * 0.97 or ticks > 600: break
    return (ticks * v0 - dist + lost_dist) / v0 / 20.0 + {"slow": 0.3, "shove": 0.8, "kill": 1.5}[kind]

PEN = {k: sim_hit(k) for k in ("slow", "shove", "kill")}
PEN_DEFAULT = {k: sim_hit(k, sf=0.93, sn=25) for k in ("slow", "shove", "kill")}


def cut_cost(traps, skill, factor=1.0):
    """expected seconds lost on a cut: hits (p x penalty) plus the clean-pass delay per trap"""
    t = 0.0
    for c in traps:
        nm, mode, w = TRAP[c]
        p = min(0.9, BASEP[skill] * w * factor)
        t += p * PEN[mode] + DELAY[skill] * factor
    return t


def mix_of(traps):
    n = len(traps); c = {"slow": 0, "shove": 0, "kill": 0}
    for t in traps: c[TRAP[t][1]] += 1
    return {k: v / n for k, v in c.items()} if n else c


def main():
    o = F.build(); HL = o["hard"]; clo = F.closure(); scale = 1530.0 / F.length(HL)
    rows = []
    for f in o["forks"]:
        i0, i1 = f["i0"], f["i1"]
        r = dict(id=f["id"], name=f["name"], where=f["where"], i0=i0, i1=i1, traps_hard=f["traps_hard"], traps_med=f["traps_med"], easy_R=f["easy_R"], easy_land=f["easy_land"])
        tH, _ = F.line_time(HL[i0:i1 + 1], WIDTH["hard"]); r["LH"] = F.length(HL[i0:i1 + 1]); r["chicanes"] = f["chicanes"]; r["tH0"] = tH; r["tH"] = tH + CHIC_T * f["chicanes"]
        if f["med_line"] is not None:
            tm, _ = F.line_time(f["med_line"], WIDTH["med"]); r["Lmed"] = F.length(f["med_line"]); r["tmed"] = tm
        else: r["Lmed"] = None; r["tmed"] = None
        te, _ = F.line_time(f["easy_line"], WIDTH["easy"]); r["Leasy"] = F.length(f["easy_line"]); r["teasy"] = te
        rows.append(r)
    shared = []; prev = 36
    for f in o["forks"]: shared.append(HL[prev:f["i0"] + 1]); prev = f["i1"]
    shared.append(HL[prev:]); shared.append(clo)
    t_shared = sum(F.line_time(S, 17)[0] for S in shared if len(S) > 20); L_shared = sum(F.length(S) for S in shared)
    res = dict(pen=PEN, pen_default=PEN_DEFAULT, shared_t=t_shared, shared_L=L_shared, scale=scale, eff=EFF, basep=BASEP, delay=DELAY, rows=rows)

    def line_time_s(r, line, skill, expected=True):
        base = r["t" + {"hard": "H", "med": "med", "easy": "easy"}[line]]
        if base is None: return None
        t = base / EFF[skill][line]
        if expected:
            if line == "hard": t += cut_cost(r["traps_hard"], skill)
            if line == "med": t += cut_cost(r["traps_med"], skill, MEDF)
        return t

    def lap(pick, skill, expected=True):
        t = t_shared / EFF[skill]["shared"]; Lt = L_shared
        for r in rows:
            ln = pick(r)
            if ln == "med" and r["tmed"] is None: ln = "hard"
            t += line_time_s(r, ln, skill, expected); Lt += r["L" + {"hard": "H", "med": "med", "easy": "easy"}[ln]]
        return t, Lt

    for nm in ("hard", "med", "easy"):
        res["lap_" + nm] = lap(lambda r, nm=nm: nm, "skilled", expected=False)            # ideal driving, no hits: "clean"
        res["clean_lap_" + nm] = res["lap_" + nm][0]
        for sk in SKILLS: res["lap_%s_%s" % (nm, sk)] = lap(lambda r, nm=nm: nm, sk)[0]
    # ideal clean (100 % of the model speed, no traps) times for the plan table
    def ideal(nm):
        t = t_shared
        for r in rows:
            ln = nm if not (nm == "med" and r["tmed"] is None) else "hard"
            t += r["t" + {"hard": "H", "med": "med", "easy": "easy"}[ln]]
        return t
    for nm in ("hard", "med", "easy"): res["ideal_lap_" + nm] = ideal(nm); res["ideal_race_" + nm] = 2 * ideal(nm) + START
    for sk in SKILLS:
        picks = []; t = t_shared / EFF[sk]["shared"]; detail = []
        for r in rows:
            c = {ln: line_time_s(r, ln, sk) for ln in ("hard", "med", "easy") if line_time_s(r, ln, sk) is not None}
            ln = min(c, key=c.get); picks.append(ln); t += c[ln]; detail.append({k: round(v, 2) for k, v in c.items()})
        res["mix_" + sk] = (t, picks, detail); res["race_mix_" + sk] = 2 * t + START
        for nm in ("hard", "med", "easy"): res["race_%s_%s" % (nm, sk)] = 2 * res["lap_%s_%s" % (nm, sk)] + START
    json.dump(res, open(os.path.join(OUT, "balance.json"), "w"), indent=1, default=float)
    render(res)
    return res


def fmt(t): return "%d:%04.1f" % (int(t // 60), t % 60)


def render(R):
    ft = font(30, True); fb = font(21, True); fm = font(17); fs = font(14)
    W = 1700; im = Image.new("RGB", (W, 1500), (20, 24, 36)); d = ImageDraw.Draw(im)
    WH = (235, 235, 240); GR = (190, 200, 220); YE = (255, 205, 60); BL = (150, 170, 210)
    d.text((20, 12), "LOOP LAKE, revision 2 - TIME BALANCE (model, not measured in game)", font=ft, fill=(255, 255, 255))
    d.text((20, 54), "Boat: accel 0.04 b/tick^2, packed ice friction 0.98 (39 b/s top), corner cap sqrt(0.04 R_eff). Lengths are drawn centre-line blocks (the map note's 1,530 is x%.2f of the drawn hard line)." % R["scale"], font=fs, fill=GR)
    rr = [r["easy_R"] for r in R["rows"]]
    d.text((20, 74), "Easy lines: arcs of one radius, R %d to %d, nothing tricky. Hard: F1's S-bend is R 14, but F2 to F4 are gentle curves (R 40 to 50), so they get 1 to 3 built chicanes (slalom, R about 12, %.1f s each). Traps cost delay + hits." % (round(min(rr)), round(max(rr)), CHIC_T), font=fs, fill=GR)
    y = 106
    d.text((20, y), "Cost of one hit (seconds lost) - tuning: slow-factor 0.90 for 50 ticks (was 0.93 for 25)", font=fb, fill=YE); y += 32
    d.text((30, y), "SLOW (shutters, barge)  %.1f s     SHOVE (log, boom, crusher, paddle)  %.1f s     KILL (falling timber: back to the branch checkpoint)  %.1f s" % (R["pen"]["slow"], R["pen"]["shove"], R["pen"]["kill"]), font=fm, fill=WH); y += 26
    d.text((30, y), "engine defaults (x0.93, 25 ticks) would cost slow %.1f, shove %.1f s: far too cheap. Chance of being caught by one trap: skilled %d %%, decent %d %%, novice %d %% (x trap weight); plus %.2f / %.2f / %.2f s clean-pass delay per trap." % (R["pen_default"]["slow"], R["pen_default"]["shove"], round(100 * R["basep"]["skilled"]), round(100 * R["basep"]["decent"]), round(100 * R["basep"]["novice"]), R["delay"]["skilled"], R["delay"]["decent"], R["delay"]["novice"]), font=fs, fill=GR); y += 40
    d.text((20, y), "Per fork: length and time (seconds). 'exp' = expected with typical hits and delays for that skill", font=fb, fill=YE); y += 34
    cols = [20, 90, 330, 800, 1130, 1450]
    hdr = ["fork", "traps on hard cut", "HARD  len | clean | exp skilled / decent / novice", "(no medium lines in rev 2)", "EASY  len | clean | exp s / d / n", "easy minus hard, clean"]
    for c, h in zip(cols, hdr): d.text((c, y), h, font=fs, fill=BL)
    y += 24
    for r in R["rows"]:
        eh = {sk: r["tH"] / EFF[sk]["hard"] + cut_cost(r["traps_hard"], sk) for sk in SKILLS}
        em = {sk: (r["tmed"] / EFF[sk]["med"] + cut_cost(r["traps_med"], sk, MEDF)) if r["tmed"] else None for sk in SKILLS}
        ee = {sk: r["teasy"] / EFF[sk]["easy"] for sk in SKILLS}
        vals = [r["id"], "".join(r["traps_hard"]) + "  (%d)" % len(r["traps_hard"]) + (" +%d chic." % r["chicanes"] if r["chicanes"] else ""),
                "%d | %.1f | %.1f / %.1f / %.1f" % (round(r["LH"]), r["tH"], eh["skilled"], eh["decent"], eh["novice"]),
                "-" if r["tmed"] is None else "%d | %.1f | %.1f / %.1f / %.1f" % (round(r["Lmed"]), r["tmed"], em["skilled"], em["decent"], em["novice"]),
                "%d | %.1f | %.1f / %.1f / %.1f" % (round(r["Leasy"]), r["teasy"], ee["skilled"], ee["decent"], ee["novice"]),
                "+%.1f s  (%.2fx length)" % (r["teasy"] - r["tH"], r["Leasy"] / r["LH"])]
        for c, v in zip(cols, vals): d.text((c, y), v, font=fm, fill=WH)
        y += 30
    d.text((20, y + 2), "trap letters: S shutter chicane, L rolling log, T falling timber (kill), C crusher pair, B sweeping boom, P paddle wheel, G drifting barge", font=fs, fill=GR); y += 38
    d.text((20, y), "Whole lap and the 2-lap race (shared course %.0f blocks incl. the loop back, %.0f s at ideal speed)" % (R["shared_L"], R["shared_t"]), font=fb, fill=YE); y += 34
    cols2 = [20, 330, 560, 800, 1050, 1300]
    hdr2 = ["pick at every fork", "lap length", "2 laps, ideal line, no traps", "2 laps skilled", "2 laps decent", "2 laps novice"]
    for c, h in zip(cols2, hdr2): d.text((c, y), h, font=fs, fill=BL)
    y += 24
    for nm, lab in (("hard", "always HARD"), ("easy", "always EASY")):
        vals = [lab, "%d blocks" % round(R["lap_" + nm][1]), fmt(R["ideal_race_" + nm]), fmt(R["race_%s_skilled" % nm]), fmt(R["race_%s_decent" % nm]), fmt(R["race_%s_novice" % nm])]
        for c, v in zip(cols2, vals): d.text((c, y), v, font=fm, fill=WH)
        y += 30
    y += 8
    for sk in SKILLS:
        t, picks, det = R["mix_" + sk]
        d.text((20, y), "best picks for a %s player: %s  ->  2 laps %s   (lap %s)" % (sk, "  ".join("%s:%s" % (r["id"], p[0].upper()) for r, p in zip(R["rows"], picks)), fmt(R["race_mix_" + sk]), fmt(t)), font=fb, fill=(120, 230, 150)); y += 32
    y += 8
    for ln in ("Reading it: at every fork the easy line is slower than a clean hard run (that is the point), by the figure in the last column (clean, ideal driving).",
               "A skilled player loses less to traps than that gap, so skilled = all hard. A decent player loses about as much as the gap on the busier cuts (F1, F4): he mixes, hard on F2 and F3, easy on F1 and F4.",
               "A novice loses a lot on the hard cuts and takes easy everywhere: %s for 2 laps, only %d s behind the decent player (easy is trap free, wide and smooth), but %s if he insists on hard." % (fmt(R["race_mix_novice"]), round(R["race_mix_novice"] - R["race_mix_decent"]), fmt(R["race_hard_novice"])),
               "Race length (2 laps incl. a 5 s standing start): skilled %s, decent %s, novice %s. A hard-only run with no mistakes (ideal line) is %s." % (fmt(R["race_mix_skilled"]), fmt(R["race_mix_decent"]), fmt(R["race_mix_novice"]), fmt(R["ideal_race_hard"]))):
        d.text((20, y), ln, font=fm, fill=WH); y += 26
    im.crop((0, 0, W, y + 20)).save(os.path.join(OUT, "03_time_balance.png"))


if __name__ == "__main__":
    R = main()
    for r in R["rows"]: print({k: (round(v, 1) if isinstance(v, float) else v) for k, v in r.items() if k not in ("traps_hard", "traps_med")})
    for sk in SKILLS: print(sk, R["mix_" + sk][1], fmt(R["race_mix_" + sk]), "hard", fmt(R["race_hard_" + sk]), "easy", fmt(R["race_easy_" + sk]))
    print("ideal", {nm: fmt(R["ideal_race_" + nm]) for nm in ("hard", "med", "easy")})
