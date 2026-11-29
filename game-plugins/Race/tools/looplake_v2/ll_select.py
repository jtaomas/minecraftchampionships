"""Assemble the revision 2 fork set (rev2_forks.json) from the search results: chosen easy lines, medium lines, fork windows, trap lists."""
import sys, os, json
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np
import ll_forks as F

H = os.path.dirname(os.path.abspath(__file__))
SEL = {
    "F1": dict(name="Pine loop", where="bottom S-bend", easy=("rev2_search/F1_easy.json", 0), med=None),
    "F2": dict(name="Bay corner", where="west arm corner", easy=("rev2_search/F2_easy.json", 0), med=None),
    "F3": dict(name="West leg", where="north leg, west side", easy=("rev2_search/F3_easy.json", 0), med=None),
    "F4": dict(name="Top arc", where="top edge", easy=("rev2_search/F4_easy.json", 0), med=None),
}
# traps on the hard cut, in driving order (kind letter, see TRAPS in ll_balance.py). One kill trap (T) or more per cut.
TRAPS_HARD = {"F1": "S L C T P B L T".split(), "F2": "S P T C".split(), "F3": "L T B".split(), "F4": "S L C T P B L T".split()}
TRAPS_MED = {}
CHICANES = {"F1": 0, "F2": 3, "F3": 1, "F4": 3}      # built chicanes (island pairs, +-5 block slalom, radius about 12) added to the hard cut where the existing track is a gentle curve

def load(fn, idx, which=None):
    if "%s" in fn:
        for w in which:
            p = os.path.join(H, fn % w)
            if os.path.exists(p):
                d = json.load(open(p))
                if d: return d[idx], w
        return None, None
    d = json.load(open(os.path.join(H, fn))); return d[idx], None

def main(med_pick=None):
    o = F.build_rev1(); HL = o["hard"]
    out = []
    for fid, s in SEL.items():
        e, _ = load(*s["easy"])
        rec = dict(id=fid, name=s["name"], where=s["where"], e0=e["e0"], e1=e["e1"], easy=[[round(x, 2), round(z, 2)] for x, z in e["line"]], easy_R=e["R"], easy_land=e["land"], easy_thetas=e["thetas_deg"],
                   med=None, med_peel=None, traps_hard=TRAPS_HARD[fid], traps_med=TRAPS_MED.get(fid), chicanes=CHICANES[fid])
        if s["med"]:
            m, w = load(s["med"][0], s["med"][1], ["p", "q"])
            if m:
                peel = m["e0"]
                line = np.vstack([HL[e["e0"]:peel], np.array(m["line"])])
                rec["med"] = [[round(float(x), 2), round(float(z), 2)] for x, z in line]; rec["med_peel"] = int(peel); rec["med_R"] = m["R"]; rec["med_land"] = m["land"]
        out.append(rec)
    json.dump(dict(forks=out), open(os.path.join(H, "rev2_forks.json"), "w"))
    for r in out: print(r["id"], r["e0"], r["e1"], "easy R", round(r["easy_R"], 1), "med", None if r["med"] is None else (r["med_peel"], round(r["med_R"], 1)))

if __name__ == "__main__":
    main()
