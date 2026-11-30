"""Loop Lake revision 2: banners, gantries, islands, trap movers (map.yml entries) and lamp posts. Mixin for ll_build.Build."""
import math
import numpy as np
from ll_build_util import right, C


class Parts:
    # ---- pixel letters / banners -------------------------------------------------------------------------------------
    GLYPH = {
        "H": ["##.##", "##.##", "##.##", "##.##", "#####", "##.##", "##.##", "##.##", "##.##"],
        "E": ["#######", "##.....", "##.....", "##.....", "#####..", "##.....", "##.....", "##.....", "#######"],
    }

    def plane(self, P, T, u, v):
        """Cell of the point at distance u along the travel direction and v to the right of P (cell-index convention)."""
        R = right(T)
        return int(round(P[0] + T[0] * u + R[0] * v)), int(round(P[1] + T[1] * u + R[1] * v))

    def board(self, P, T, v0, v1, y0, y1, kind, letter):
        """A banner board (1 thick, perpendicular to the travel direction) spanning lateral v0..v1 and heights y0..y1."""
        width = v1 - v0; height = y1 - y0 + 1
        gl = self.GLYPH[letter]; gw = len(gl[0]); gh = len(gl)
        n = int(math.ceil(width * 2))
        done = set()
        for k in range(n + 1):
            v = v0 + width * k / max(1, n)
            fx = v - v0
            for y in range(y0, y1 + 1):
                fy = y - y0
                border = fx < 1.0 or fx > width - 1.0 or fy < 1 or fy > height - 2
                gx = int(math.floor(fx - (width - gw) / 2.0)); gy = (height - 2) - fy - (height - 2 - gh) // 2 + 0
                gy = gh - 1 - (fy - (height - gh) // 2)
                inl = 0 <= gx < gw and 0 <= gy < gh and gl[gy][gx] == "#"
                if kind == "E":
                    blk = C("black") if inl else (C("white") if border else C("lime"))
                else:
                    stripe = ((int(round(fx)) + (y - y0)) // 2) % 2 == 0
                    box = (width - gw) / 2.0 <= fx <= (width + gw) / 2.0 and (height - gh) // 2 <= fy < (height - gh) // 2 + gh
                    edge = fy < 1 or fy > height - 2
                    blk = C("black") if (inl or edge) else (C("white") if box else (C("red") if stripe else C("white")))
                x, z = self.plane(P, T, 0, v)
                self.g.set(x, y, z, blk)

    def near_other_lane(self, P, T, v, i, clear=4.0, skip=40):
        x, z = self.plane(P, T, 0, v)
        d = np.hypot(self.HLc[:, 0] - x, self.HLc[:, 1] - z)
        idx = np.nonzero(d < clear)[0]
        return bool(np.any(np.abs(idx - i) > skip))

    def pillar(self, P, T, v, h, blk=None, w=2):
        blk = blk or C("black")
        for dv in range(w):
            for du in (0, 1):
                x, z = self.plane(P, T, du - 0.5, v + dv - (w - 1) / 2.0 - 0.5)
                for y in range(-4, h + 1): self.g.set(x, y, z, blk)

    def beam(self, P, T, v0, v1, y, blk=None, thick=2):
        blk = blk or C("black")
        n = int(math.ceil((v1 - v0) * 2))
        for k in range(n + 1):
            v = v0 + (v1 - v0) * k / max(1, n)
            for du in range(thick):
                x, z = self.plane(P, T, du - 0.5, v)
                for yy in (y, y + 1): self.g.set(x, yy, z, blk)

    def gantry(self, i, side):
        """Two-bay H / E gantry at hard-line index i: E in the wide bay (17), H in the narrow side bay (9) on `side` (+1 right, -1 left)."""
        P = self.HLc[i]; T = self.T[i]
        lo, hi = -13.0, 13.0
        mid = side * 3.0                                  # E bay (16 wide, board 14) and H bay (11 wide, board 9)
        if side > 0: eb, hb = (lo, mid), (mid, hi)
        else: eb, hb = (mid, hi), (lo, mid)
        for v in (lo - 1, mid, hi):
            if self.near_other_lane(P, T, v, i): continue          # a pillar that would stand on a later / earlier part of the course is left out
            self.pillar(P, T, v, 18)
        self.beam(P, T, lo - 1, hi + 1, 17)
        self.board(P, T, eb[0] + 1.0, eb[1] - 1.0, 6, 16, "E", "E")
        self.board(P, T, hb[0] + 1.0, hb[1] - 1.0, 6, 16, "H", "H")
        for v in (mid, hi):                       # hazard panels (yellow / black) low on the H bay pillars
            if self.near_other_lane(P, T, v, i): continue
            for y in range(1, 6):
                x, z = self.plane(P, T, -1.0, v)
                self.g.set(x, y, z, C("yellow") if (y % 2) else C("black"))
        return dict(i=i, side=side, E=list(eb), H=list(hb))

    def ring(self, i, half):
        """Rejoin ring: a white / black arch over the merged lane."""
        P = self.HLc[i]; T = self.T[i]
        for v in (-half - 1, half): self.pillar(P, T, v, 12, C("white"))
        self.beam(P, T, -half - 1, half + 1, 11, C("white"))
        for v in range(-int(half), int(half) + 1, 2):
            x, z = self.plane(P, T, 0, v)
            self.g.set(x, 11, z, C("black")); self.g.set(x, 12, z, C("black"))

    # ---- islands (chicanes) ------------------------------------------------------------------------------------------
    def island(self, i, side, radius=2.0, lane=7.0, flip=True):
        """Slalom island on `side`, in a lane widened to radius `lane` (inner edge 2.4 from the centre line, outer edge at the bank)."""
        P = self.HLc[i]; T = self.T[i]; R = right(T)
        def clear_of_easy(sd):
            c_ = P + R * sd * (lane - 2.6)
            return min(float(np.hypot(*(np.array(e) - c_).T).min()) for e in (np.array(f["easy"], float) for f in self.forks))
        if flip and clear_of_easy(-side) > clear_of_easy(side) and clear_of_easy(side) < radius + 3.0: side = -side    # keep the island off the easy lanes' centre lines
        c = P + R * side * (lane - 2.6)
        r = radius
        for x in range(int(c[0] - r - 1), int(c[0] + r + 2)):
            for z in range(int(c[1] - r - 1), int(c[1] + r + 2)):
                if math.hypot(x - c[0], z - c[1]) <= r:
                    for y in range(0, 4):
                        if y == 0: b = "minecraft:stone_bricks"
                        elif y < 3: b = C("red") if (x + z) % 2 == 0 else C("white")
                        else: b = "minecraft:snow_block"
                        self.g.set(x, y, z, b)
        return (float(c[0]), float(c[1]))

    # ---- pits (rev 3, F4) ---------------------------------------------------------------------------------------------------
    def add_pit(self, tag, i, rad, side, length=4.0, corridor=4.4, depth=3):
        """V: a real gap in the ice that covers one side of the (widened) lane and leaves a free corridor of `corridor` blocks on the other side.
        The pit is `depth` deep with a solid blackstone floor (never a void view); an invisible KILL zone fills it, so a boat that drops in goes back
        to its checkpoint at once (the lane guard would do it after 1.5 s anyway: the floor is not ice). Returns the (x, z) columns of the pit."""
        P = self.HLc[i]; T = self.T[i]
        Rr = right(T)

        def clearance(sd):                           # distance from the pit's far corner (lane edge) to the nearest easy lane centre line
            c_ = P + Rr * sd * (rad - 0.1)
            return min(float(np.hypot(*(np.array(f["easy"], float) - c_).T).min()) for f in self.forks)
        if clearance(side) < 14.0 and clearance(-side) > clearance(side): side = -side      # keep the gap off the easy lanes that run close beside the hard lane
        lo, hi = ((corridor - rad), rad - 0.1) if side > 0 else (-(rad - 0.1), -(corridor - rad))
        cells = set()
        du = -length / 2.0 + 0.25
        while du < length / 2.0:
            v = lo + 0.25
            while v < hi:
                cells.add(self.plane(P, T, du, v)); v += 0.5
            du += 0.5
        for (x, z) in cells:
            for y in range(0, -depth, -1): self.g.set(x, y, z, None)
            self.g.set(x, -depth, z, "minecraft:blackstone")
        d = self.mover_base("%s pit" % tag, P, T)
        d["motion"] = "slider"; d["slide"] = [0, 0, 0]
        d["open"] = 1000000; d["move"] = 1; d["closed"] = 1; d["phase"] = 0
        # rev 4 (owner #57, "takes too long to die to the pit"): the cause was the 3 s respawn grace period (RaceGame IMMUNE_TICKS = 60): the checkpoint
        # spawn is only a few blocks before a pit, the fresh boat drove into the gap while immune, dropped to the floor and was killed when the grace ran out.
        # Pits now carry ignore-immunity (engine: they kill during the grace period too) and the box is the full footprint of the gap from the pit floor to
        # 2.5 above the ice (the boat hovers at ice height with gravity off), inset 0.5 at the free-corridor edge so a boat hugging the corridor never triggers.
        d["boxes"] = [self.box(-length / 2.0 + 0.3, -depth - 0.5, lo + 0.5, length / 2.0 - 0.3, 2.5, hi + 0.4)]
        d["parts"] = []
        d["ignore-immunity"] = True
        self.hitkeys(d, "kill", warn=0)
        self.items.append(d)
        return cells

    # ---- movers (map.yml entries) ------------------------------------------------------------------------------------
    def mover_base(self, name, P, T):
        yawd = math.degrees(math.atan2(-T[1], T[0]))
        return dict(name=name, pivot=[round(float(P[0]) + 0.5, 2), 1.0, round(float(P[1]) + 0.5, 2)], yaw=round(yawd, 2))

    def part(self, base, model, at, size, yaw=0, fixed=False, warn_only=False, glow=False):
        d = {"base": base, "model": model, "at": [round(a, 3) for a in at], "size": [round(s, 3) for s in size]}
        if yaw: d["yaw"] = yaw
        if fixed: d["fixed"] = True
        if warn_only: d["warn-only"] = True
        if glow: d["glow"] = True
        return d

    def box(self, x0, y0, z0, x1, y1, z1):
        return [round(x0, 3), round(y0, 3), round(z0, 3), round(x1, 3), round(y1, 3), round(z1, 3), "air", True]

    def hitkeys(self, d, hit, shove=0.7, warn=20, warn_sound=None):
        d["hit"] = "kill"                            # owner: any obstacle hit sends the boat back to the START of its checkpoint (no shove / slow-down)
        d["shove"] = shove
        d["slow-factor"] = 0.90                     # owner tuning: slow-factor 0.90 for 50 ticks
        d["slow-ticks"] = 50
        d["warn"] = warn
        if warn_sound: d["warn-sound"] = warn_sound
        return d

    def add_shutter(self, tag, P, T, hw, phase):
        """S: two slabs slide in from alternate banks 9 blocks apart; slow."""
        P2 = P + T * 9.0
        for k, (PP, side) in enumerate(((P, -1), (P2, 1))):
            d = self.mover_base("%s shutter %s" % (tag, "ab"[k]), PP, T)
            d["motion"] = "slider"
            length = 6.0
            c_rest = side * (hw + 0.5 + length / 2.0)
            d["slide"] = [0, 0, round(-side * (length + 0.5), 3)]
            d["open"] = 50; d["move"] = 12; d["closed"] = 30; d["phase"] = (phase + 52 * k) % 104
            d["boxes"] = [self.box(-0.5, 0, c_rest - length / 2.0, 0.5, 2.2, c_rest + length / 2.0)]
            d["parts"] = [self.part("minecraft:red_terracotta", 7401, (0, 1.0, c_rest - 1.5), (3.0, 2.0, 1.0), 90),
                          self.part("minecraft:red_terracotta", 7401, (0, 1.0, c_rest + 1.5), (3.0, 2.0, 1.0), 90)]
            self.hitkeys(d, "slow", warn=20, warn_sound="block.note_block.bass")
            self.items.append(d)

    def add_log(self, tag, P, T, hw, phase, flip):
        """L: a log rolls bank to bank across the lane; shove."""
        d = self.mover_base("%s log" % tag, P, T)
        d["motion"] = "slider"
        length = 6.0; side = 1 if flip else -1
        c_rest = side * (hw + 0.5 + length / 2.0)
        d["slide"] = [0, 0, round(-side * (2 * hw + 1.0 + length), 3)]
        d["open"] = 40; d["move"] = 40; d["closed"] = 25; d["phase"] = phase % 145
        d["boxes"] = [self.box(-0.75, 0, c_rest - length / 2.0, 0.75, 1.6, c_rest + length / 2.0)]
        d["parts"] = [self.part("minecraft:spruce_log", 7403, (0, 0.8, c_rest - 1.5), (3.0, 1.5, 1.5), 90),
                      self.part("minecraft:spruce_log", 7403, (0, 0.8, c_rest + 1.5), (3.0, 1.5, 1.5), 90)]
        self.hitkeys(d, "shove", warn_sound="block.wood.hit")
        self.items.append(d)

    def add_timber(self, tag, P, T, hw, phase, lat):
        """T: a log drops across the lane (centre offset lat), its shadow grows first; KILL."""
        d = self.mover_base("%s timber" % tag, P, T)
        d["motion"] = "slider"
        H = 7.0
        d["slide"] = [0, -H, 0]
        d["open"] = 70; d["move"] = 6; d["closed"] = 12; d["phase"] = phase % 94
        d["boxes"] = [self.box(-0.75, H, lat - 3.0, 0.75, H + 1.6, lat + 3.0)]
        d["parts"] = [self.part("minecraft:spruce_log", 7403, (0, H + 0.8, lat - 1.5), (3.0, 1.5, 1.5), 90),
                      self.part("minecraft:spruce_log", 7403, (0, H + 0.8, lat + 1.5), (3.0, 1.5, 1.5), 90),
                      self.part("minecraft:black_stained_glass", 7410, (0, 0.05, lat), (2.6, 0.1, 6.4), 0, fixed=True, warn_only=True)]
        self.hitkeys(d, "kill", warn=20, warn_sound="block.anvil.place")
        self.items.append(d)

    def add_crusher(self, tag, P, T, hw, phase):
        """C: two hazard slabs close from both banks and always leave a slot; shove."""
        for k, side in enumerate((-1, 1)):
            d = self.mover_base("%s crusher %s" % (tag, "ab"[k]), P, T)
            d["motion"] = "slider"
            slab = 3.0
            c_rest = side * (hw + 0.5 + slab / 2.0)
            d["slide"] = [0, 0, round(-side * (slab + 0.5), 3)]
            d["open"] = 36; d["move"] = 8; d["closed"] = 20; d["phase"] = phase % 72
            d["boxes"] = [self.box(-0.5, 0, c_rest - slab / 2.0, 0.5, 2.2, c_rest + slab / 2.0)]
            d["parts"] = [self.part("minecraft:yellow_terracotta", 7402, (0, 1.0, c_rest), (3.0, 2.0, 1.0), 90)]
            self.hitkeys(d, "shove", warn=20, warn_sound="block.piston.contract")
            self.items.append(d)

    def add_boom(self, tag, P, T, hw, phase, side):
        """B: one boom arm on a post at the bank sweeps the lane; shove."""
        R = right(T)
        PP = P + R * side * (hw + 0.4)
        d = self.mover_base("%s boom" % tag, PP, T)
        d["motion"] = "rotor"; d["axis"] = "y"; d["amplitude"] = 0.0
        d["period"] = 120; d["phase"] = phase % 120
        L = 2 * hw + 1.5
        # rev 3 (owner: the boat is too short for it, it only hit about half of the time): the arm used to sweep at 1.6..3.1 above the ice, over a boat
        # (hull top 0.56) and clipping only the rider's chest. Now it sweeps at 0.35..1.35 above the ice, i.e. through the hull top and the rider's body;
        # the visual arm is the same height as the hazard box. (The engine also tests boat riders with a boat-wide sphere: RaceGame.featureStep.)
        d["boxes"] = [self.box(0.0, 0.35, -0.35, L, 1.35, 0.35), self.box(-0.6, 0.0, -0.6, 0.6, 2.4, 0.6)]
        d["parts"] = [self.part("minecraft:white_terracotta", 7406, (L * 0.25, 0.85, 0), (L / 2.0, 1.0, 0.7), 0),
                      self.part("minecraft:white_terracotta", 7406, (L * 0.75, 0.85, 0), (L / 2.0, 1.0, 0.7), 0),
                      self.part("minecraft:red_terracotta", 7407, (0, 1.125, 0), (1.5, 2.25, 1.5), 0)]
        d["blades"] = 1; d["bite-angle"] = 0
        self.hitkeys(d, "shove", warn=20, warn_sound="entity.player.attack.sweep")
        self.items.append(d)

    def add_paddle(self, tag, P, T, hw, phase, s_idx):
        """P: 2-paddle wheel (radius 5.2, 8 s per turn) with signal lamps 30 blocks upstream; shove."""
        name = "%s paddle wheel" % tag
        d = self.mover_base(name, P, T)
        d["motion"] = "rotor"; d["axis"] = "y"; d["amplitude"] = 0.0
        d["period"] = 160; d["phase"] = phase % 160
        Rr = 5.2
        d["boxes"] = [self.box(-Rr, 0.3, -0.5, Rr, 2.6, 0.5)]
        d["parts"] = [self.part("minecraft:oak_planks", 7404, (-Rr / 2.0 - 0.3, 1.45, 0), (Rr - 0.6, 2.3, 1.0), 0),
                      self.part("minecraft:oak_planks", 7404, (Rr / 2.0 + 0.3, 1.45, 0), (Rr - 0.6, 2.3, 1.0), 0),
                      self.part("minecraft:red_terracotta", 7401, (-Rr + 0.5, 1.45, 0), (1.0, 2.3, 1.0), 0),
                      self.part("minecraft:red_terracotta", 7401, (Rr - 0.5, 1.45, 0), (1.0, 2.3, 1.0), 0),
                      self.part("minecraft:gray_terracotta", 7405, (0, 1.4, 0), (1.3, 2.8, 1.3), 0)]
        d["blades"] = 2; d["bite-angle"] = 0
        self.hitkeys(d, "shove", warn=20, warn_sound="block.note_block.hat")
        self.items.append(d)
        j = max(0, s_idx - 30)                          # lamp posts 30 blocks upstream, one on each bank
        PL = self.HLc[j]; TL = self.T[j]; RL = right(TL); hwl = float(self.hw[j])
        along_x = abs(TL[0]) >= abs(TL[1])
        for side in (-1, 1):
            c = PL + RL * side * (hwl + 8.0)             # beyond the rest zones of slabs / logs on the banks
            cx, cz = int(round(c[0])), int(round(c[1]))

            def cell(y0, y1):
                return [cx, y0, cz, cx, y1, cz + 1] if along_x else [cx, y0, cz, cx + 1, y1, cz]
            for k in range(2):
                px, pz = (cx, cz + k) if along_x else (cx + k, cz)
                for y in range(-3, 11): self.g.set(px, y, pz, C("black"))
            red, amber, green = cell(8, 9), cell(5, 6), cell(2, 3)
            for reg in (red, amber, green):
                for x in range(reg[0], reg[3] + 1):
                    for y in range(reg[1], reg[4] + 1):
                        for z in range(reg[2], reg[5] + 1): self.g.set(x, y, z, C("gray"))
            self.lamps.append({"name": "%s lamp %s" % (name, "LR"[side > 0]), "mover": name, "dir": [round(float(TL[0]), 4), round(float(TL[1]), 4)],
                               "window": 40, "lead": 21, "amber-ticks": 10, "red": red, "amber": amber, "green": green})
