"""Walkability analysis over a World: standable cells and BFS reachability (step up 1, drop up to 3, ladders, water)."""
import numpy as np

from mcaworld import base

EXACT_PASS = {"air", "cave_air", "void_air", "light", "fire", "soul_fire", "snow", "grass", "short_grass", "tall_grass",
              "fern", "large_fern", "dead_bush", "cobweb", "string", "tripwire", "tripwire_hook", "ladder", "scaffolding",
              "vine", "glow_lichen", "sugar_cane", "lily_pad", "lever", "nether_wart", "red_mushroom", "brown_mushroom",
              "lantern", "soul_lantern", "chain", "bell", "rail", "powered_rail", "detector_rail", "activator_rail",
              "redstone_wire", "repeater", "comparator", "end_rod", "lightning_rod", "sea_pickle", "frogspawn",
              "turtle_egg", "pink_petals", "leaf_litter", "small_dripleaf", "big_dripleaf_stem", "bamboo_sapling",
              "sweet_berry_bush", "hanging_roots", "spore_blossom", "crimson_roots", "warped_roots", "nether_sprouts",
              "crimson_fungus", "warped_fungus", "twisting_vines", "weeping_vines", "twisting_vines_plant",
              "weeping_vines_plant", "cave_vines", "cave_vines_plant", "rose_bush", "peony", "lilac", "sunflower",
              "pitcher_plant", "pitcher_crop", "torchflower", "torchflower_crop", "wheat", "carrots", "potatoes",
              "beetroots", "melon_stem", "pumpkin_stem", "attached_melon_stem", "attached_pumpkin_stem", "sculk_vein",
              "amethyst_cluster", "small_amethyst_bud", "medium_amethyst_bud", "large_amethyst_bud", "item_frame",
              "dandelion", "poppy", "blue_orchid", "allium", "azure_bluet", "oxeye_daisy", "cornflower",
              "lily_of_the_valley", "wither_rose", "red_tulip", "orange_tulip", "white_tulip", "pink_tulip",
              "bamboo", "kelp", "kelp_plant", "seagrass", "tall_seagrass"}
PASS_SUFFIX = ("_sign", "_hanging_sign", "_banner", "_torch", "_button", "_pressure_plate", "_carpet", "_door",
               "_trapdoor", "_fence_gate", "_head", "_skull", "_candle", "_coral", "_coral_fan", "_coral_wall_fan",
               "_sapling", "_wall_head", "_wall_skull", "_vines", "_vines_plant", "_banner")
NOFLOOR = ("lava", "magma_block", "campfire", "cactus", "fire", "powder_snow", "sweet_berry_bush", "wither_rose")
CLIMB = ("ladder", "vine", "scaffolding", "vines")


def classify(names):
    n = len(names)
    P = np.zeros(n, bool)
    F = np.zeros(n, bool)
    W = np.zeros(n, bool)
    C = np.zeros(n, bool)
    L = np.zeros(n, bool)
    for i, nm in enumerate(names):
        b = base(nm)
        if b == "water" or "bubble_column" in b or b in ("kelp", "kelp_plant", "seagrass", "tall_seagrass"):
            P[i] = True
            W[i] = True
            continue
        if b == "lava":
            L[i] = True
            continue
        if "waterlogged=true" in nm:
            W[i] = False
        pas = (b in EXACT_PASS or b.startswith("potted_") or any(b.endswith(s) for s in PASS_SUFFIX)
               or (b.endswith("_stem") and "mushroom" not in b) or "flower" in b or b.endswith("_bush") and "berry" in b)
        if b in ("candle_cake",) or b.endswith("_trapdoor") and False:
            pas = False
        P[i] = pas
        F[i] = (not pas) and not any(w in b for w in NOFLOOR) and b != "barrier"
        if b in ("ladder", "scaffolding") or "vine" in b:
            C[i] = True
            P[i] = True
    return P, F, W, C, L


class Nav:
    def __init__(self, world, x0, z0, x1, z1, y0=0, y1=255):
        self.w = world
        self.x0, self.y0, self.z0 = x0, y0, z0
        box = world.get_box(x0, y0, z0, x1, y1, z1)  # [y,z,x]
        self.box = box
        self.NY, self.NZ, self.NX = box.shape
        P, F, W, C, L = classify(world.pal.names)
        self.P, self.F, self.W, self.C, self.L = (a[box] for a in (P, F, W, C, L))
        # standable: feet and head passable, floor below (or water / ladder)
        P_, F_, W_, C_ = self.P, self.F, self.W, self.C
        S = np.zeros_like(P_)
        Pa = np.zeros_like(P_)
        Pa[:-1] = P_[1:]
        Fb = np.zeros_like(P_)
        Fb[1:] = F_[:-1]
        Wb = np.zeros_like(P_)
        Wb[1:] = W_[:-1]
        Ca = np.zeros_like(P_)
        Ca[:-1] = C_[1:]
        S = P_ & Pa & ((Fb) | W_ | Wb | C_ | Ca) & ~self.L
        # a cell with lava directly below its floor-less void is not standable; already handled by floor requirement
        self.S = S

    def idx(self, x, y, z):
        return (y - self.y0, z - self.z0, x - self.x0)

    def stand_y(self, x, z, near_y=None):
        """Standable cell y values in a column (list)."""
        col = self.S[:, z - self.z0, x - self.x0]
        ys = np.nonzero(col)[0] + self.y0
        return [int(v) for v in ys]

    def reach(self, seeds):
        """seeds: list of (x,y,z) standable cells. Returns boolean array like S of reachable standable cells."""
        NY, NZ, NX = self.NY, self.NZ, self.NX
        S, P, C = self.S, self.P, self.C
        vis = np.zeros_like(S)
        fr = []
        for (x, y, z) in seeds:
            t = self.idx(x, y, z)
            if S[t]:
                vis[t] = True
                fr.append(t)
        if not fr:
            raise ValueError("no standable seed")
        fy = np.array([t[0] for t in fr]); fz = np.array([t[1] for t in fr]); fx = np.array([t[2] for t in fr])
        dirs = ((1, 0), (-1, 0), (0, 1), (0, -1))
        while len(fy):
            ny_all, nz_all, nx_all = [], [], []
            for dx, dz in dirs:
                nx = fx + dx
                nz = fz + dz
                okc = (nx >= 0) & (nx < NX) & (nz >= 0) & (nz < NZ)
                for dy in (1, 0, -1, -2, -3):
                    ny = fy + dy
                    ok = okc & (ny >= 0) & (ny < NY)
                    if not ok.any():
                        continue
                    idx = np.nonzero(ok)[0]
                    yy, zz, xx = ny[idx], nz[idx], nx[idx]
                    c = S[yy, zz, xx] & ~vis[yy, zz, xx]
                    if dy == 1:
                        k = fy[idx] + 2
                        c &= (k < NY) & P[np.minimum(k, NY - 1), fz[idx], fx[idx]]
                    elif dy < 0:
                        for kk in range(0, -dy):
                            k = fy[idx] + 1 - kk
                            # cells in target column from fy+1 down to ny+2
                            c &= P[np.clip(k, 0, NY - 1), zz, xx] | (k < ny[idx] + 2)
                    sel = idx[c]
                    if len(sel):
                        ny_all.append(ny[sel]); nz_all.append(nz[sel]); nx_all.append(nx[sel])
            # ladders / vines / water: vertical moves in the same column
            for dy in (1, -1):
                ny = fy + dy
                ok = (ny >= 0) & (ny < NY)
                idx = np.nonzero(ok)[0]
                yy = ny[idx]
                c = S[yy, fz[idx], fx[idx]] & ~vis[yy, fz[idx], fx[idx]] & (C[fy[idx], fz[idx], fx[idx]] | C[np.minimum(fy[idx] + 1, NY - 1), fz[idx], fx[idx]] | self.W[fy[idx], fz[idx], fx[idx]])
                sel = idx[c]
                if len(sel):
                    ny_all.append(ny[sel]); nz_all.append(fz[sel]); nx_all.append(fx[sel])
            if not ny_all:
                break
            ny_a = np.concatenate(ny_all); nz_a = np.concatenate(nz_all); nx_a = np.concatenate(nx_all)
            flat = (ny_a * NZ + nz_a) * NX + nx_a
            flat = np.unique(flat)
            ny_a = flat // (NZ * NX); rem = flat % (NZ * NX); nz_a = rem // NX; nx_a = rem % NX
            new = ~vis[ny_a, nz_a, nx_a]
            ny_a, nz_a, nx_a = ny_a[new], nz_a[new], nx_a[new]
            vis[ny_a, nz_a, nx_a] = True
            fy, fz, fx = ny_a, nz_a, nx_a
        return vis
