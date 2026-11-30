"""Elytra glide simulator for ring courses (vanilla 1.21 LivingEntity.travel fall-flying branch, gravity 0.08), with the Race
engine's AIR_BOOST rings (E1: velocity = normalize(look_w * look + (1 - look_w) * axis) * min(cap, max(push, |v|)), + lift on y).

Gravity check (the earlier audit had the sign reversed): vy += 0.08 * (-1 + 0.75 * cos(pitch)^2); i.e. level flight (pitch 0) still
sinks by 0.02 b/t^2, nose down sinks faster. Pitch is Minecraft's: positive = looking DOWN.

The pilot is a simple, honest controller: it looks at a point on the next ring (the centre, or a point slightly below it while it
is fast and far, to bank speed), turns at most YAW_RATE / PITCH_RATE degrees per tick (a human on a mouse), and pulls up harder
when it is below the target. It does not know about obstacles: the generator checks the swept path for clearance separately.

    sim(rings, start_pos, start_vel, ...) -> dict(time_s, passed, missed_at, path, speeds)
    rings: list of dicts {c: (x, y, z), n: (nx, ny, nz) unit (travel direction), r: radius, push, cap, look, lift, finish: bool}
"""
import math
import numpy as np

G = 0.08


def step(pos, vel, yaw, pitch):
    """One tick of vanilla elytra flight. pos, vel: np arrays; yaw, pitch in degrees (MC convention). Returns new pos, vel."""
    ry, rp = math.radians(yaw), math.radians(pitch)
    look = np.array([-math.sin(ry) * math.cos(rp), -math.sin(rp), math.cos(ry) * math.cos(rp)])
    vx, vy, vz = vel
    hlook = math.hypot(look[0], look[2])
    hvel = math.hypot(vx, vz)
    cosp = math.cos(rp)
    sq = cosp * cosp * min(1.0, 1.0 / 0.4)            # |look| = 1
    vy += G * (-1.0 + sq * 0.75)
    if vy < 0 and hlook > 0:
        k = vy * -0.1 * sq
        vy += k; vx += look[0] * k / hlook; vz += look[2] * k / hlook
    if rp < 0 and hlook > 0:
        k = hvel * (-math.sin(rp)) * 0.04
        vy += k * 3.2; vx -= look[0] * k / hlook; vz -= look[2] * k / hlook
    if hlook > 0:
        vx += (look[0] / hlook * hvel - vx) * 0.1
        vz += (look[2] / hlook * hvel - vz) * 0.1
    v = np.array([vx, vy, vz])
    pos = pos + v                                       # move, then drag
    v = v * np.array([0.99, 0.98, 0.99])
    return pos, v, look


def aim(frm, to):
    d = np.asarray(to, float) - frm
    yaw = math.degrees(math.atan2(-d[0], d[2]))
    pitch = -math.degrees(math.atan2(d[1], math.hypot(d[0], d[2])))
    return yaw, pitch


def turn(cur, want, rate):
    d = (want - cur + 540) % 360 - 180
    return cur + max(-rate, min(rate, d))


YAW_RATE, PITCH_RATE = 9.0, 8.0


def sim(rings, pos, vel, yaw=None, pitch=10.0, max_ticks=20 * 600, lap_rings=None, laps=1, pilot_drop=0.18, start_index=0):
    """Fly the ring list in order (laps times when lap_rings is the per-lap list). Returns stats. A ring is passed when the
    segment of one tick crosses its plane forwards within its radius; a ring whose plane is crossed outside the radius, or
    that is flown past (more than 12 blocks beyond the plane) is MISSED (the sim stops there)."""
    pos = np.array(pos, float); vel = np.array(vel, float)
    seq = []
    for lp in range(laps):
        seq += [dict(rg, lap=lp) for rg in (lap_rings or rings)]
    seq = seq[start_index:]
    if yaw is None: yaw, _ = aim(pos, seq[0]["c"])
    i = 0; t = 0; path = [pos.copy()]; speeds = []; passed = []; boosts = 0
    while i < len(seq) and t < max_ticks:
        rg = seq[i]
        c = np.array(rg["c"], float); n = np.array(rg["n"], float)
        dist = np.linalg.norm(c - pos)
        tgt = c.copy()
        sp = np.linalg.norm(vel)
        # pilot: look a little below the ring while far (speed from the dive), at the centre when close
        if dist > 25: tgt[1] -= min(rg["r"] * 0.6, dist * pilot_drop * max(0.0, 1.4 - sp))
        # look through the ring: aim at a point on the axis a bit beyond the centre when close (straightens the entry)
        if dist < 30: tgt = tgt + n * 6
        if dist < 10 and i + 1 < len(seq) and np.dot(pos - c, n) > -4:     # at the ring: already looking at the next one (look-weighted boost)
            tgt = np.array(seq[i + 1]["c"], float)
        wy, wp = aim(pos, tgt)
        # steer the VELOCITY onto the target (the look leads the flight path): over-correct by the error between where we
        # want to go and where we are going, like a pilot pulling / pushing harder than the final angle
        if sp > 0.3:
            vyaw, vpitch = aim(pos, pos + vel)
            wy = wy + max(-30.0, min(30.0, ((wy - vyaw + 540) % 360 - 180) * 1.0))
            wp = wp + max(-45.0, min(45.0, (wp - vpitch) * 2.5))
        if sp < 0.9: wp = max(wp, 8.0)                  # too slow: nose down to regain speed
        wp = max(-50.0, min(85.0, wp))
        yaw = turn(yaw, wy, YAW_RATE); pitch = pitch + max(-PITCH_RATE, min(PITCH_RATE, wp - pitch))
        p0 = pos
        pos, vel, look = step(pos, vel, yaw, pitch)
        t += 1
        a0, a1 = np.dot(p0 - c, n), np.dot(pos - c, n)
        if a0 < 0 <= a1:
            u = a0 / (a0 - a1); q = p0 + (pos - p0) * u
            off = np.linalg.norm((q - c) - np.dot(q - c, n) * n)
            if off <= rg["r"]:
                passed.append((i, t, round(off, 1), round(float(np.linalg.norm(vel)), 2), round(float(pos[1]), 1)))
                if rg.get("push", 0) > 0:
                    lw = rg.get("look", 0.5)
                    ax = np.array([n[0], 0.0, n[2]]); ax /= max(1e-9, np.linalg.norm(ax))
                    d = lw * look + (1 - lw) * ax; d /= np.linalg.norm(d)
                    s = min(rg.get("cap", rg["push"] + 0.2), max(rg["push"], float(np.linalg.norm(vel))))
                    vel = d * s
                    if rg.get("lift", 0): vel[1] = max(vel[1], 0) + rg["lift"]
                    boosts += 1
                i += 1
            else:
                return dict(ok=False, time_s=t / 20, passed=passed, missed_at=i, why="outside r (off %.1f)" % off, path=np.array(path), speeds=speeds)
        elif a1 > 12 and np.linalg.norm(pos - c) > rg["r"] + 12:
            return dict(ok=False, time_s=t / 20, passed=passed, missed_at=i, why="flew past", path=np.array(path), speeds=speeds)
        path.append(pos.copy()); speeds.append(float(np.linalg.norm(vel)))
        if pos[1] < -64: return dict(ok=False, time_s=t / 20, passed=passed, missed_at=i, why="fell", path=np.array(path), speeds=speeds)
    return dict(ok=i >= len(seq), time_s=t / 20, passed=passed, missed_at=None if i >= len(seq) else i, why="" if i >= len(seq) else "timeout",
                path=np.array(path), speeds=speeds, boosts=boosts)
