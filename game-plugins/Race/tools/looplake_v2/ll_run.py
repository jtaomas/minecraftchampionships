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

# rev 5 (owner 2026-12-07): the hard cuts are mechanical challenges (pits, kerbs, narrow ledges, blue-ice strips; ll_skill.py), no moving traps.
# The rev 2..4 trap sequence (shutter / log / crusher / timber / paddle wheel / boom, rev2_forks.json traps_hard) is no longer built.
FORK_ORDER = ["F1", "F2", "F3", "F4"]
LAPS = 1           # event lineup (b0b8bc7d): Loop Lake is raced over 1 lap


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
    # ------------------------------------------------------------------ 2. skill sections on the hard cuts (ll_skill.py)
    import ll_skill
    sk = ll_skill.Skill(b, HL, T, hw, rad, b.forks)
    sk.widen_all(widen)                                   # all carving first ...
    sk.build()                                            # ... then pits / kerbs / blue ice (nothing is carved away again)
    b.items = list(sk.movers); b.lamps = []
    pit_cells = set(sk.pits)
    cps_hard = {fid: list(ll_skill.HARD_CPS[fid]) for fid in FORK_ORDER}
    for fid in FORK_ORDER:
        by[fid]["_sections"] = [s_["name"] for s_ in ll_skill.SECTIONS[fid]]
        b.ring(by[fid]["e1"] + 1, 12.5)

    # lane dividers (after all carving and items): see ll_walls.py
    windows = {}
    for fid in FORK_ORDER:
        windows[fid] = []                     # no mover rests on a bank any more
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

    # rev 5: a labelled HARD arrow before every skill section (what is coming: HAIRPIN, SLALOM, NARROW, NEEDLE, ...)
    for fid in FORK_ORDER:
        for s_ in ll_skill.SECTIONS[fid]:
            if s_["kind"] != "pits": continue
            i0_ = ll_skill.span(s_)[0]
            i_ = pick_hard(s_.get("label_at", i0_ - 9), r=2)
            if any(math.hypot(a_["at"][0] - 0.5 - HL[i_][0], a_["at"][1] - 0.5 - HL[i_][1]) < 14.0 for a_ in arrows): continue   # never on top of a split arrow
            add_arrow(HL[i_], T[i_], 4.0, "hard", s_["label"])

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
    DL, DLr = sk.racing_line()                     # rev 5: the driven hard line (ribbon centres in the skill sections)
    rep_routes = [{"name": "hard", "pts": [[round(float(x), 1), round(float(z), 1)] for x, z in DL[::2]]}]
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
        for k_, ih in enumerate(cps_hard[fid]):
            assert clear_spot(ih), (fid, ih, "hard checkpoint spawn not on clear ice")
        entry = order
        # ONE decision point: the fork-start checkpoint is a single shared gate in the split plaza, exactly at the E / H gantry (hard index e0 - 5),
        # not two overlapping per-lane gates further on (owner: signs and yellow gate together, never a second entry after the sign)
        oa = shared(e0 - 5, "%s start" % fid)
        cps[-1]["gates"][0]["gate"] = gate(HL[e0 - 5][0] + 0.5, HL[e0 - 5][1] + 0.5, T[e0 - 5], 14.0)
        # rev 5: one branch order before every skill section of the hard cut (a pit sends you back to the last one), the easy lane gets the same
        # number of gates, evenly spaced
        nh = len(cps_hard[fid])
        for k_, ih in enumerate(cps_hard[fid]):
            je_ = int(round(len(Le) * (k_ + 1) / (nh + 1.0)))
            # the hard gate spans the real free ice across the lane there (widened / pushed zones included; a divider wall or the bank ends it)
            Nn = right(T[ih]); ext = []
            for sg in (1, -1):
                d_ = 0.0
                while d_ < 14 and (lambda x_, z_: "ice" in (g.get(x_, 0, z_) or "") and g.get(x_, 1, z_) is None)(
                        int(round(HL[ih][0] + Nn[0] * sg * (d_ + 0.5))), int(round(HL[ih][1] + Nn[1] * sg * (d_ + 0.5)))): d_ += 0.5
                ext.append(d_)
            Pg = HL[ih] + Nn * (ext[0] - ext[1]) / 2.0
            branch([(fid + " hard", Pg, T[ih], (ext[0] + ext[1]) / 2.0 + 1.0), (fid + " easy", Le[je_], Te[je_], 11.0)], "%s cp %d" % (fid, k_ + 1))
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
                             "sections": {n_: sk.report[n_] for n_ in fk["_sections"]}, "branch_cp": cps_hard[fid], "H_side": fk["_side"]}

    views = []

    def view(name, idx_target, back, h=2.6, pitch=1.0, target=None):
        Pt = HL[idx_target] + 0.5; C0 = HL[max(0, idx_target - back)] + 0.5
        d = (np.array(target[:2]) if target is not None else Pt) - C0; d /= max(1e-9, float(np.hypot(*d)))
        views.append({"name": name, "cam": [round(float(C0[0]), 2), h, round(float(C0[1]), 2)], "dir": [round(float(d[0]), 4), round(float(d[1]), 4)], "pitch": pitch})
    for fid in FORK_ORDER:
        fk = by[fid]; e0, e1 = fk["e0"], fk["e1"]
        view(fid + " gantry: E bay (wide, green) and H bay (narrow, red / white)", e0 - 5, 46, h=3.0, pitch=7.0)
    views.append({"name": "lap line arch (start strip behind)", "cam": [135.5, 2.6, 395.5], "dir": [-1, 0], "pitch": 3.0})
    views.append({"name": "east U-turn basin (finish lane in, start lane out)", "cam": [100.5, 3.0, 385.5], "dir": [1, 0], "pitch": 4.0})
    rep["views"] = views
    rep["hard_design_line"] = [[round(float(x), 2), round(float(z), 2)] for x, z in HL]
    rep["hard_line"] = [[round(float(x), 2), round(float(z), 2)] for x, z in DL]
    rep["lanes"] = {"hard": {"pts": rep["hard_line"], "rad": [round(float(r_), 2) for r_ in DLr]}}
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
    L.append("laps: %d" % LAPS)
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
    L.append('  n0: "revision 5: four forks F1..F4, each a hard (existing track, skill sections: pits, kerbs, narrow ledges, blue ice; no moving traps) and an easy lane (19 wide, one-radius arcs, about 1.75x), no medium"')
    L.append('  n1: "ordered checkpoints with alternates per branch (one before every hard skill section), shared checkpoints after every rejoin"')
    open(path, "w", encoding="utf-8", newline="\n").write("\n".join(L) + "\n")


if __name__ == "__main__":
    run(sys.argv[1] if len(sys.argv) > 1 else OUT_DEFAULT)
