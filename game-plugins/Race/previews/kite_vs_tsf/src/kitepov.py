import sys, os
sys.path.insert(0, r"C:\Users\LeonS\Desktop\Mcc\game-plugins\Race\tools\b")
import views
D = r"C:\Users\LeonS\Desktop\Mcc\game-plugins\Race\tools\b\out\kite_festival.mcmdump.gz"
OUT = sys.argv[1]
grid, lut = views.load(D)
print(grid.shape)
OX, OY, OZ = 234.0, 47.0, 243.0   # world min corner of the dump (x -234, y -47, z -243 after the v3 rebuild)
# audit N10: 3 points 20-26 blocks before slalom 1 (leg A, +Z), needle 3 (leg C, +Z) and lift 2 (leg B, -Z); eye 1.6 above the safe line
cams = {"after_pov_slalom1": (-167.5, 147.0, 84, -167.5, 145.2, 108),
        "after_pov_needle3": (55.5, 22.0, -26, 55.5, 16.3, -2),
        "after_pov_lift2": (-54.5, 95.5, 34, -54.5, 90.5, 10)}
for n, c in cams.items():
    cam = (c[0]+OX, c[1]+OY, c[2]+OZ, c[3]+OX, c[4]+OY, c[5]+OZ)
    views.perspective(grid, lut, cam, os.path.join(OUT, n+".png"), w=800, h=450, fov=80, far=220)
    print(n)
