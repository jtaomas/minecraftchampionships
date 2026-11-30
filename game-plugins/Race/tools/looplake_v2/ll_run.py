"""Loop Lake revision 2: assemble the whole map (see ll_build.py) -> blocks.mcmi.gz + map.yml + build_report.json.

python -I ll_run.py [out_dir]
"""
import sys, os, math, json, random
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
import numpy as np
import llgrid, ll_forks as F
from ll_build import Build, OUT_DEFAULT
from ll_build_util import C, right, yaw_of

ITEM_W = {"S": 9, "L": 6, "C": 6, "T": 8, "P": 11, "B": 14, "Z": 6, "V": 8, "K": 7}
# driving order of the items on each hard cut (letters of rev2_forks.json traps_hard, Z = built chicane pair, V = pit, K = pinch gate)
SEQ = {"F1": "S L C T P B L T", "F2": "S Z P Z T Z C", "F3": "L Z T B", "F4": "V K V S V Z"}      # rev 3: F4 was 8 traps + 3 chicanes (too much); now 1 slow shutter, 3 pits, 1 pinch gate, 2 chicanes (driving, not traps)
FORK_ORDER = ["F1", "F2", "F3", "F4"]
WINDOW = {"F4": (26, 44)}          # items start / end this many hard indices after e0 / before e1 (F4: the lanes are 12+ apart only in the middle, pits must not touch the easy lane)


def gate(cx, cz, T, halfw, depth=2.0):
    return {"at": [round(cx, 2), round(cz, 2)], "dir": [round(float(T[0]), 4), round(float(T[1]), 4)], "width": round(2 * halfw, 1), "depth": depth, "y": [0, 6]}


def run(out_dir):
    b = Build()
    rnd = random.Random(1129)
    HL = b.HLc; T = b.T; hw = b.hw
    n = len(HL)
    rad = hw.copy()                                   # lane radius per hard index (plazas raise it)
    rep = {"forks": {}, "log": b.log}
    by = {f["id"]: f for f in b.forks}

    def widen(i0, i1, r0, r1, name):
        b.plaza(i0, i1, r0, r1, name)
        idx = np.arange(i0, i1 + 1); t = (idx - i0) / max(1, i1 - i0); k = 0.5 - 0.5 * np.cos(np.pi * t)
        rad[idx] = np.maximum(rad[idx], r0 + (r1 - r0) * k)

    # ------------------------------------------------------------------ 1. easy lanes, plazas, gantries, rings
    gantries = {}
    for fid in FORK_ORDER:
        fk = by[fid]; e0, e1 = fk["e0"], fk["e1"]
        b.easy_lane(fk)
        widen(e0 - 18, e0 - 4, hw[e0 - 18], 13.0, fid + " split")
        widen(e0 - 4, e0 + 2, 13.0, 13.0, fid + " split")
        widen(e0 + 2, e0 + 12, 13.0, hw[e0 + 12] + 1.0, fid + " split")
        widen(e1 - 10, e1 - 2, hw[e1 - 10] + 1.0, 13.0, fid + " rejoin")
        widen(e1 - 2, e1 + 2, 13.0, 13.0, fid + " rejoin")
        widen(e1 + 2, e1 + 16, 13.0, hw[e1 + 16], fid + " rejoin")
        # H bay side: the side the hard line leaves to relative to the easy line
        Pe = np.array(fk["easy"]); Ph = HL[e0 + 40]; Pe40 = Pe[min(40, len(Pe) - 1)]
        side = 1 if float((Ph - Pe40) @ right(T[e0 + 4])) > 0 else -1
        fk["_side"] = side
    # ------------------------------------------------------------------ 2. items on the hard cuts
    cps_hard = {}
    for fid in FORK_ORDER:
        fk = by[fid]; e0, e1 = fk["e0"], fk["e1"]
        seq = SEQ[fid].split()
        assert [c for c in seq if c != "Z"] == fk["traps_hard"], (fid, seq, fk["traps_hard"])
        assert seq.count("Z") == fk["chicanes"]
        start, end = e0 + WINDOW.get(fid, (10, 10))[0], e1 - WINDOW.get(fid, (10, 10))[1]
        wsum = sum(ITEM_W[c] for c in seq); gap = (end - start - wsum) / (len(seq) + 1.0)
        assert gap >= 2.2, (fid, gap)
        pos = []; acc = start + gap
        for c in seq:
            pos.append(acc + ITEM_W[c] / 2.0); acc += ITEM_W[c] + gap
        fk["_items"] = list(zip(seq, [int(round(p)) for p in pos]))
        # gaps between items (for the branch checkpoints)
        bounds = [start] + [x for c, p in zip(seq, pos) for x in (p - ITEM_W[c] / 2.0, p + ITEM_W[c] / 2.0)] + [end]
        gaps = [((bounds[2 * k] + bounds[2 * k + 1]) / 2.0, bounds[2 * k + 1] - bounds[2 * k]) for k in range(len(seq) + 1)]
        tA, tB = e0 + 28, (e0 + e1) // 2
        cand = [gp for gp in gaps if gp[1] >= 2.4]
        candA = sorted(cand, key=lambda gp: abs(gp[0] - tA))
        candB = sorted(cand, key=lambda gp: abs(gp[0] - tB))
        cps_hard[fid] = ([int(round(gp[0])) for gp in candA], [int(round(gp[0])) for gp in candB])
        for kind, s in fk["_items"]:
            if kind == "Z":                       # chicane: widen the lane so the slalom islands never close it (sweep: ll_sweep.py)
                widen(s - 6, s - 3, float(hw[s - 6]), 7.0, "%s %d chicane" % (fid, s)); widen(s - 3, s + 3, 7.0, 7.0, "%s %d chicane" % (fid, s)); widen(s + 3, s + 6, 7.0, float(hw[s + 6]), "%s %d chicane" % (fid, s))
            if kind in "VK":                      # pit / pinch gate: lane widened to 6.2 / 7.0 so the free corridor next to the gap stays 4+ blocks wide
                wr = 6.2 if kind == "V" else 7.0
                widen(s - 9, s - 5, float(hw[s - 9]), wr, "%s %d %s" % (fid, s, kind)); widen(s - 5, s + 5, wr, wr, "%s %d %s" % (fid, s, kind)); widen(s + 5, s + 9, wr, float(hw[s + 9]), "%s %d %s" % (fid, s, kind))
            if kind == "P":
                hws = float(hw[s])
                widen(s - 14, s - 6, hws, 6.2, "%s %d wheel" % (fid, s)); widen(s - 6, s + 6, 6.2, 6.2, "%s %d wheel" % (fid, s)); widen(s + 6, s + 14, 6.2, float(hw[s + 14]), "%s %d wheel" % (fid, s))
    pit_n = [0]; pit_cells = set()
    # everything that places blocks or movers comes after ALL carving (plazas, wheel widenings) so nothing is carved away again
    for fid in FORK_ORDER:
        fk = by[fid]
        for kind, s in fk["_items"]:
            tag = "%s %d" % (fid, s)
            Pp = HL[s]; Tt = T[s]; hws = float(hw[s])
            if kind == "S": b.add_shutter(tag, Pp, Tt, hws, rnd.randint(0, 103))
            elif kind == "L": b.add_log(tag, Pp, Tt, hws, rnd.randint(0, 144), rnd.random() < 0.5)
            elif kind == "T": b.add_timber(tag, Pp, Tt, hws, rnd.randint(0, 93), 1.6 * (1 if rnd.random() < 0.5 else -1))
            elif kind == "C": b.add_crusher(tag, Pp, Tt, hws, rnd.randint(0, 71))
            elif kind == "B": b.add_boom(tag, Pp, Tt, hws, rnd.randint(0, 119), 1 if rnd.random() < 0.5 else -1)
            elif kind == "P": b.add_paddle(tag, Pp, Tt, 6.2, rnd.randint(0, 159), s)
            elif kind == "Z":
                for k, off in enumerate((-2, 2)): b.island(s + off, 1 if k == 0 else -1)
            elif kind == "V":
                pit_n[0] += 1
                cells = b.add_pit(tag, s, float(rad[s]), 1 if pit_n[0] % 2 == 1 else -1)
                pit_cells.update(cells)
            elif kind == "K":
                for sd in (1, -1): b.island(s, sd, radius=2.5, lane=7.0, flip=False)
        # rev 3 (owner #28): the big EASY / HARD gantries are gone; the labelled arrows are the only split indicator (the fork-start checkpoint gate stays, invisible)
        b.ring(fk["e1"] + 1, 12.5)

    # lane dividers (after all carving and items): see ll_walls.py
    windows = {}
    for fid in FORK_ORDER:
        windows[fid] = [(s - ITEM_W[k] // 2 - 2, s + ITEM_W[k] // 2 + 2) for k, s in by[fid]["_items"] if k in "SLCBP"]
    import ll_walls
    ll_walls.build(b, HL, rad, hw, FORK_ORDER, by, windows)
    ll_walls.build_loop_seam(b, HL, rad)

    # direction arrows at every split and rejoin, and before the first sharp turn after each rejoin (map.yml arrows:, animated by the engine)
    g = b.g
    arrows = []

    def solid_free(cx, cz, r=3):
        return all(g.inb(cx + dx, 0, cz + dz) and "ice" in (g.get(cx + dx, 0, cz + dz) or "") and all(g.get(cx + dx, yy, cz + dz) is None for yy in (1, 2, 3))
                   for dx in range(-r, r + 1) for dz in range(-r, r + 1))

    def add_arrow(P, Tt, size, style, label=None):
        arrows.append({"at": [round(float(P[0]) + 0.5, 2), round(float(P[1]) + 0.5, 2)], "dir": [round(float(Tt[0]), 4), round(float(Tt[1]), 4)],
                       "size": size, "style": style, **({"label": label} if label else {})})

    def pick_hard(i0, step=1, tries=14, r=3):
        for k in range(tries):
            for sg in (1, -1):
                i = i0 + sg * k * step
                if 0 <= i < n and solid_free(int(round(HL[i][0])), int(round(HL[i][1])), r): return i
        return i0

    def pick_easy(Le, Te, j0, tries=14, r=3):
        for k in range(tries):
            for sg in (1, -1):
                j = j0 + sg * k
                if 0 <= j < len(Le) and solid_free(int(round(Le[j][0])), int(round(Le[j][1])), r): return j
        return j0
    for fid in FORK_ORDER:
        fk = by[fid]; e0, e1 = fk["e0"], fk["e1"]
        Le = np.array(fk["easy"]); Te = np.array([tangent_at(Le, i) for i in range(len(Le))])
        Hf = HL[e0 - 2:e1 + 3]
        d_h = lambda i: float(np.hypot(*(Le - HL[i]).T).min())            # hard point -> easy lane
        d_e = lambda j: float(np.hypot(*(Hf - Le[j]).T).min())            # easy point -> hard lane
        SEP = 11.0
        # split: the first spot on each lane where the lanes are >= SEP apart (behind the nose), labelled; one more further on
        i0 = next((i for i in range(e0 + 10, e1) if d_h(i) >= SEP), e0 + 30)
        j0 = next((j for j in range(8, len(Le)) if d_e(j) >= SEP), 30)
        for k, (di, lab) in enumerate(((2, True),)):          # one EASY / HARD arrow pair per split (less clutter)
            i = pick_hard(i0 + di); add_arrow(HL[i], T[i], 5.0, "hard", "HARD" if lab else None)
            j = pick_easy(Le, Te, j0 + di); add_arrow(Le[j], Te[j], 6.5, "easy", "EASY" if lab else None)
        # rejoin: the last spot on each lane where the lanes are still >= SEP apart, merge arrows pointing onto the continuing course
        i1 = next((i for i in range(e1 - 4, e0, -1) if d_h(i) >= SEP), e1 - 30)
        j1 = next((j for j in range(len(Le) - 6, 0, -1) if d_e(j) >= SEP), len(Le) - 30)
        i = pick_hard(i1 - 2); add_arrow(HL[i], T[i], 5.0, "merge", "MERGE")
        j = pick_easy(Le, Te, j1 - 2); add_arrow(Le[j], Te[j], 6.5, "merge", "MERGE")
        i = pick_hard(e1 + 14, r=4); add_arrow(HL[i], T[i], 6.0, "merge")
        # first sharp turn after the rejoin (heading change > 50 degrees within 24 blocks)
        for i in range(e1 + 18, min(n - 30, e1 + 170)):
            a0 = math.atan2(T[i][1], T[i][0]); a1 = math.atan2(T[i + 24][1], T[i + 24][0])
            dh = abs((math.degrees(a1 - a0) + 180) % 360 - 180)
            if dh > 50:
                k = pick_hard(i - 6, r=3); add_arrow(HL[k], T[k], 6.0, "turn", "TURN"); break
    # ---- rev 3 (owner #32): the lap-start junction is unmistakable. Big labelled arrows all the way from the lap line to the F1 split, a blue-ice chevron line on the
    # floor of the start lane and of the arrival lane (that one points the other way, towards the U-turn), a second EASY / HARD pair right in the split plaza, and
    # a no-reverse gate across the narrow arrival lane so that turning into it (the wrong way) sends you back with WRONG WAY.
    for i0_, lab in ((46, "THIS WAY"), (74, None), (100, "THIS WAY")):
        i_ = pick_hard(i0_, r=4); add_arrow(HL[i_], T[i_], 9.0, "turn", lab)
    for i0_ in (1336, 1352):
        i_ = pick_hard(i0_, r=3); add_arrow(HL[i_], T[i_], 8.0, "merge", None)
    f1 = by["F1"]; Le1 = np.array(f1["easy"]); Te1 = np.array([tangent_at(Le1, i) for i in range(len(Le1))])
    Hf1 = HL[f1["e0"] - 2:f1["e1"] + 3]
    dh1 = lambda i: float(np.hypot(*(Le1 - HL[i]).T).min()); de1 = lambda j: float(np.hypot(*(Hf1 - Le1[j]).T).min())
    ih = next((i for i in range(f1["e0"] + 4, f1["e1"]) if dh1(i) >= 5.5), f1["e0"] + 14); je = next((j for j in range(2, len(Le1)) if de1(j) >= 5.5), 14)
    i_ = pick_hard(ih, r=3); add_arrow(HL[i_], T[i_], 7.0, "hard", "HARD")
    j_ = pick_easy(Le1, Te1, je, r=3); add_arrow(Le1[j_], Te1[j_], 7.5, "easy", "EASY")

    def chevron(Pc, Tc, half=5.0, depth=3.5):
        """A V on the floor (blue ice on packed ice, 2 thick) with its tip ahead along the travel direction; only over free, plain packed-ice cells."""
        Rr = right(Tc); n = 0
        for tt in np.arange(0.0, half + 0.01, 0.5):
            for sg in (-1, 1):
                for th in (0.0, 0.7):
                    x = int(round(Pc[0] - Tc[0] * (tt * depth / half + th) + Rr[0] * sg * tt)); z = int(round(Pc[1] - Tc[1] * (tt * depth / half + th) + Rr[1] * sg * tt))
                    if g.get(x, 0, z) == "minecraft:packed_ice" and all(g.get(x, yy, z) is None for yy in (1, 2, 3)):
                        g.set(x, 0, z, "minecraft:blue_ice"); n += 1
        return n
    n_chev = 0
    for i_ in list(range(30, 118, 8)) + list(range(1330, 1404, 9)):
        n_chev += chevron(HL[i_], T[i_], half=min(5.0, float(rad[i_]) - 0.8))
    b.log.append("direction signage at the lap-start junction: %d chevron blocks, %d arrows total" % (n_chev, len(arrows)))
    rep_routes = [{"name": "hard", "pts": [[round(float(x), 1), round(float(z), 1)] for x, z in HL[::2]]}]
    for fid in FORK_ORDER:
        rep_routes.append({"name": fid + " easy", "pts": [[round(float(x), 1), round(float(z), 1)] for x, z in by[fid]["easy"][::2]]})
    rep["arrows"] = arrows

    # ------------------------------------------------------------------ 3. east end: U-turn, lap line, lap arch
    g = b.g
    for x in range(131, 172):
        for y in range(0, 6):
            g.set(x, y, 390, None)
        g.set(x, 0, 390, "minecraft:blue_ice")
    for (x, z) in ((129, 390), (130, 389), (130, 390), (130, 391), (131, 390), (129, 389), (129, 391)):
        for y in range(0, 3): g.set(x, y, z, C("white") if y == 1 else "minecraft:stone_bricks")
    LAPX = 104
    for z in (390, 400):
        for y in range(-1, 9):
            g.set(LAPX, y, z, C("black")); g.set(LAPX + 1, y, z, C("black"))
    for z in range(390, 401):
        for y in (8, 9):
            for x in (LAPX, LAPX + 1):
                g.set(x, y, z, C("white") if (z + y + x) % 2 == 0 else C("black"))
    lap_gate = {"at": [LAPX + 0.5, 395.5], "dir": [-1, 0], "width": 11, "depth": 2, "y": [0, 6]}

    # ------------------------------------------------------------------ 4. checkpoints (orders) and forks
    order = 0
    cps = []                      # {"order", "name", "gates": [...]}
    forks_meta = []; no_rev = []

    def shared(s, name=None):
        nonlocal order
        order += 1
        P = HL[s]; Tt = T[s]; hs = float(max(hw[s] + 2.5, rad[s] + 1.5))
        cps.append({"order": order, "name": name or "cp %d" % order,
                    "gates": [{"gate": gate(P[0] + 0.5, P[1] + 0.5, Tt, hs), "spawn": [int(round(P[0])), 1, int(round(P[1])), int(round(yaw_of(Tt)))], "name": name or "checkpoint %d" % order}]})
        return order

    def branch(gates_spec, name):
        nonlocal order
        order += 1
        gs = []
        for label, P, Tt, hs in gates_spec:
            gs.append({"gate": gate(P[0] + 0.5, P[1] + 0.5, Tt, hs), "spawn": [int(round(P[0])), 1, int(round(P[1])), int(round(yaw_of(Tt)))],
                       "branch": label, "name": "%s (%s)" % (name, label)})
        cps.append({"order": order, "name": name, "gates": gs})
        return order

    shared(78, "cp shared 1")
    last_e1 = None
    shared_after = {"F1": [384], "F2": [704], "F3": [844], "F4": [1012, 1140, 1268, 1388]}
    for fid in FORK_ORDER:
        fk = by[fid]; e0, e1 = fk["e0"], fk["e1"]
        Le = np.array(fk["easy"]); Te = np.array([tangent_at(Le, i) for i in range(len(Le))])
        def clear_spot(s_):
            P_ = HL[s_]; cx, cz = int(round(P_[0])), int(round(P_[1]))
            return all(g.inb(cx + dx, 0, cz + dz) and "ice" in (g.get(cx + dx, 0, cz + dz) or "") and all(g.get(cx + dx, yy, cz + dz) is None for yy in (1, 2, 3))
                       for dx in (-2, -1, 0, 1, 2) for dz in (-2, -1, 0, 1, 2))
        a = next((x for x in cps_hard[fid][0] if clear_spot(x)), cps_hard[fid][0][0])
        bm = next((x for x in cps_hard[fid][1] if clear_spot(x) and abs(x - a) > 12), cps_hard[fid][1][0])
        cps_hard[fid] = (a, bm)
        ia, im_ = 28, len(Le) // 2
        entry = order
        # ONE decision point: the fork-start checkpoint is a single shared gate in the split plaza, exactly at the E / H gantry (hard index e0 - 5),
        # not two overlapping per-lane gates further on (owner: signs and yellow gate together, never a second entry after the sign)
        oa = shared(e0 - 5, "%s start" % fid)
        cps[-1]["gates"][0]["gate"] = gate(HL[e0 - 5][0] + 0.5, HL[e0 - 5][1] + 0.5, T[e0 - 5], 14.0)
        ob = branch([(fid + " hard", HL[bm], T[bm], float(hw[bm]) + 2.5), (fid + " easy", Le[im_], Te[im_], 11.0)], "%s middle" % fid)
        rej = None
        for s in shared_after[fid]:
            o = shared(s, "cp after %s" % fid)
            rej = rej or o
        forks_meta.append({"id": fid, "name": fk["name"], "entry": entry, "rejoin": rej, "lines": [fid + " hard", fid + " easy"]})
        P = HL[e1 + 3]
        no_rev.append(gate(P[0] + 0.5, P[1] + 0.5, T[e1 + 3], 13.0, 2.0))
    ia_ = 1352; Pa_ = HL[ia_]
    no_rev.append(gate(Pa_[0] + 0.5, Pa_[1] + 0.5, T[ia_], float(rad[ia_]) + 2.5, 2.0))        # arrival lane mouth: only southbound / eastbound (the lap's end) may pass
    rep["orders"] = order

    # ------------------------------------------------------------------ 5. measurements
    for fid in FORK_ORDER:
        fk = by[fid]; e0, e1 = fk["e0"], fk["e1"]
        Lh = F.length(HL[e0:e1 + 1]); Lh_orig = F.length(b.HL[e0:e1 + 1]); Le = F.length(np.array(fk["easy"]))
        rep["forks"][fid] = {"hard_blocks_centre_line": round(Lh, 1), "hard_blocks_design_line": round(Lh_orig, 1), "easy_blocks": round(Le, 1),
                             "ratio_vs_design_hard": round(Le / Lh_orig, 3), "easy_R": round(fk["easy_R"], 1), "easy_over_water": round(fk.get("_water_frac", 0), 3),
                             "items": fk["_items"], "branch_cp": cps_hard[fid], "H_side": fk["_side"], "traps": fk["traps_hard"], "chicanes": fk["chicanes"]}

    views = []

    def view(name, idx_target, back, h=2.6, pitch=1.0, target=None):
        Pt = HL[idx_target] + 0.5; C0 = HL[max(0, idx_target - back)] + 0.5
        d = (np.array(target[:2]) if target is not None else Pt) - C0; d /= max(1e-9, float(np.hypot(*d)))
        views.append({"name": name, "cam": [round(float(C0[0]), 2), h, round(float(C0[1]), 2)], "dir": [round(float(d[0]), 4), round(float(d[1]), 4)], "pitch": pitch})
    for fid in FORK_ORDER:
        fk = by[fid]; e0, e1 = fk["e0"], fk["e1"]
        view(fid + " gantry: E bay (wide, green) and H bay (narrow, red / white)", e0 - 5, 46, h=3.0, pitch=7.0)
        for kind, s in fk["_items"]:
            if kind == "P" and fid == "F2":
                L0 = [l for l in b.lamps if l["name"].startswith("%s %d paddle wheel lamp L" % (fid, s))][0]
                r = L0["amber"]
                view("%s paddle wheel: lamp post 30 blocks upstream (left bank), lamps dark in this still" % fid, s - 30, 22, h=3.0, pitch=4.0, target=[r[0] + 0.5, r[2] + 0.5])
    views.append({"name": "lap line arch (start strip behind)", "cam": [135.5, 2.6, 395.5], "dir": [-1, 0], "pitch": 3.0})
    views.append({"name": "east U-turn basin (finish lane in, start lane out)", "cam": [100.5, 3.0, 385.5], "dir": [1, 0], "pitch": 4.0})
    rep["views"] = views
    rep["hard_line"] = [[round(float(x), 2), round(float(z), 2)] for x, z in HL]
    rep["lanes"] = {"hard": {"pts": rep["hard_line"], "rad": [round(float(r_), 2) for r_ in rad]}}
    for fid in FORK_ORDER:
        rep["lanes"][fid + " easy"] = {"pts": [[round(float(x), 2), round(float(z), 2)] for x, z in by[fid]["easy"]], "rad": [9.0] * len(by[fid]["easy"])}

    # ------------------------------------------------------------------ 5b. void / cave patrol (ll_holes.py): solid ground under the whole course
    import ll_holes
    rep["pits"] = sorted([int(x), int(z)] for (x, z) in pit_cells)
    hres = ll_holes.fix(g, rep["lanes"], pit_cells)
    rep["holes"] = hres
    b.log.append("void patrol: found %s, filled %s, remaining %s" % (hres["before"], hres["filled"], hres["after"]))
    assert not any(hres["after"].values()), hres

    # ------------------------------------------------------------------ 6. write
    os.makedirs(out_dir, exist_ok=True)
    pts = g.to_pts()
    llgrid.write_mcmi(os.path.join(out_dir, "blocks.mcmi.gz"), pts, g.names)
    write_yaml(os.path.join(out_dir, "map.yml"), b, cps, forks_meta, no_rev, lap_gate, arrows, rep_routes)
    rep["blocks"] = int(len(pts))
    json.dump(rep, open(os.path.join(out_dir, "build_report.json"), "w"), indent=1)
    print("\n".join(b.log))
    print(json.dumps(rep["forks"], indent=1))
    print("blocks", len(pts), "orders", order, "movers", len(b.items), "lamps", len(b.lamps))
    return b, cps, rep


def tangent_at(L, i, k=3):
    a = L[max(0, i - k)]; c = L[min(len(L) - 1, i + k)]; t = c - a
    return t / max(1e-9, float(np.hypot(*t)))


def yml(o): return json.dumps(o, separators=(", ", ": "))


def write_yaml(path, b, cps, forks, no_rev, lap_gate, arrows=(), routes=()):
    L = []
    L.append("# Loop Lake revision 2 (generated by game-plugins/Race/tools/looplake_v2/ll_run.py from the imported original). Private use only.")
    L.append("id: looplake")
    L.append('name: "Loop Lake"')
    L.append("type: boat")
    L.append('credit: "Loop Lake builder (name not given in the save)"')
    L.append('source: "Loop Lake boat race (Minecraft 1.19.3 map), inner circuit, world x 230..677 z 915..1335; revision 2 forks / traps by us"')
    L.append('licence: "no licence in the download; private use only"')
    L.append("blocks: blocks.mcmi.gz")
    L.append("rotation: true")
    L.append("laps: 2")
    L.append("boat-collision: false          # false = boats pass through each other (scoreboard team, collision rule never); true = vanilla boat bumping")
    L.append("round-seconds: 480")
    L.append("void-y: -11")
    L.append("play-bounds: [-272, -10, 100, 175, 51, 520]")
    L.append("overview: [40, 40, 395, 90, 35]")
    L.append("start:")
    L.append("  strip: [118, 1, 392, 160, 2, 398]")
    L.append("  yaw: 90")
    L.append("  spawn-step: 1.5")
    L.append("  barrier-block: minecraft:glass")
    L.append("  barrier: [[115, 1, 391, 115, 3, 399]]")
    L.append("boats:")
    L.append("  box: [118, 1, 392, 160, 1, 398]")
    L.append("  step: 2.5")
    L.append("  yaw: 90")
    L.append("course:")
    L.append("  mandatory: true")
    L.append('  missed-title: "MISSED CHECKPOINT"')
    L.append("  lap-line: " + yml(lap_gate))
    L.append("  lap-spawn: " + yml({"at": [100.5, 1.0, 395.5], "yaw": 90}))
    L.append("lane-guard:")
    L.append("  blocks: [packed_ice, blue_ice]")
    L.append("  seconds: 1.5")
    L.append("  boatless-seconds: 2.0")
    L.append("checkpoints:")
    for c in cps: L.append("  - " + yml(c))
    L.append("forks:")
    for f in forks: L.append("  - " + yml(f))
    L.append("no-reverse:")
    for g in no_rev: L.append("  - " + yml(g))
    L.append("arrows:")
    for a in arrows: L.append("  - " + yml(a))
    L.append("routes:")
    for r_ in routes: L.append("  - " + yml(r_))
    L.append("movers:")
    for m in b.items:
        m = dict(m)
        L.append("  - " + yml(m))
    L.append("lamps:")
    for m in b.lamps: L.append("  - " + yml(m))
    L.append("notes:")
    L.append('  n0: "revision 2: four forks F1..F4, each a hard (existing track, trapped) and an easy lane (19 wide, one-radius arcs, about 1.75x), no medium"')
    L.append('  n1: "2 laps, ordered checkpoints with alternates per branch, shared checkpoints after every rejoin"')
    open(path, "w", encoding="utf-8", newline="\n").write("\n".join(L) + "\n")


if __name__ == "__main__":
    run(sys.argv[1] if len(sys.argv) > 1 else OUT_DEFAULT)
