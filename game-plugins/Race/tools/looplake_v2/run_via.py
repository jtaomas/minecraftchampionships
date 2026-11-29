"""python run_via.py F1 e0off e1off ratio rmin wmax [clear] -> via-grid search, writes smooth_<id>.json"""
import sys, json, time, itertools
sys.path.insert(0, '.')
import ll_forks as F, ll_smooth as S, numpy as np
fid = sys.argv[1]; a, c = int(sys.argv[2]), int(sys.argv[3]); ratio = float(sys.argv[4]); rmin = float(sys.argv[5]); wmax = float(sys.argv[6])
clear = float(sys.argv[7]) if len(sys.argv) > 7 else 22
o = F.build(); HL = o['hard']; f = [x for x in o['forks'] if x['id'] == fid][0]
e0, e1 = f['i0'] + a, f['i1'] + c
xs = range(-100, 140, 16); zs = range(150, 400, 16)
pts = [(x, z) for x in xs for z in zs if o['land'][x - o['org'][0], z - o['org'][1]]]
vias = []
for p in pts:
    for fr in (0.4, 0.5, 0.6): vias.append([(fr, p)])
for p, q in itertools.islice(itertools.product(pts, pts), 0, None, 7):
    if np.hypot(p[0] - q[0], p[1] - q[1]) > 40: vias.append([(0.33, p), (0.67, q)])
print(len(vias), 'via sets', flush=True)
t = time.time()
b = S.solve_via(HL, o['land'], o['org'], e0, e1, ratio, rmin, HL[::3], 5, vias, wmax=wmax, clear_min=clear)
print(fid, S.STAT, round(time.time() - t))
if b: json.dump(b[1], open('smooth_%s.json' % fid, 'w')); print({k: (round(v, 1) if isinstance(v, float) else v) for k, v in b[1].items() if k not in ('line', 'kn')})
else: print('NONE')
