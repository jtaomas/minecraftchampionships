"""usage: python run_one.py F1 e0lo e0hi e1lo e1hi [rmin_start] -> writes smooth_<id>.json (candidate easy line search for one fork)"""
import sys, json, time
sys.path.insert(0, '.')
import ll_forks as F, ll_smooth as S, numpy as np
fid = sys.argv[1]; a, b, c, d = map(int, sys.argv[2:6]); rstart = int(sys.argv[6]) if len(sys.argv) > 6 else 48
ratio = float(sys.argv[7]) if len(sys.argv) > 7 else 1.75; wmax = float(sys.argv[8]) if len(sys.argv) > 8 else 0.3
o = F.build(); HL = o['hard']; f = [x for x in o['forks'] if x['id'] == fid][0]
t = time.time(); res = None
for rmin in range(rstart, 23, -4):
    bb = S.solve(HL, o['land'], o['org'], range(f['i0'] + a, f['i0'] + b + 1, 10), range(f['i1'] + c, f['i1'] + d + 1, 10), ratio, rmin, HL[::3], 11, nstart=30, wmax=wmax, i0=f['i0'], i1=f['i1'])
    if bb: res = bb; break
if res: json.dump(res[1], open('smooth_%s.json' % fid, 'w')); print(fid, 'rmin>=', rmin, round(time.time() - t), {k: (round(v, 1) if isinstance(v, float) else v) for k, v in res[1].items() if k not in ('line', 'kn')})
else: print(fid, 'NONE', round(time.time() - t))
