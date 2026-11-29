import sys, json, time
sys.path.insert(0, '.')
import ll_forks as F, ll_smooth as S, numpy as np
fid = sys.argv[1]; a0, a1, c0, c1 = map(int, sys.argv[2:6]); ratio = float(sys.argv[6]); rmin = float(sys.argv[7]); wmax = float(sys.argv[8]); clear = float(sys.argv[9])
o = F.build(); HL = o['hard']; f = [x for x in o['forks'] if x['id'] == fid][0]
t = time.time()
b = S.solve_lobe(HL, o['land'], o['org'], range(f['i0'] + a0, f['i0'] + a1 + 1, 10), range(f['i1'] + c0, f['i1'] + c1 + 1, 10), ratio, rmin, HL[::3], wmax=wmax, clear_min=clear, i0=f['i0'], i1=f['i1'])
print(fid, round(time.time() - t))
if b: json.dump(b[1], open('smooth_%s.json' % fid, 'w')); print({k: (round(v, 1) if isinstance(v, float) else v) for k, v in b[1].items() if k != 'line'})
else: print('NONE')
