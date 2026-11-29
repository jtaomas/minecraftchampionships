"""Paddle wheel gate timing: a boat (disc r=0.75) driving a straight line past a rotor (n blades, radius R, blade thickness 0.6, hub r=0.8)."""
import numpy as np, math

def seg_dist(P, A, B):
    """distance from points P (...,2) to segment AB (...,2 broadcast)"""
    AB = B - A; t = np.clip(((P - A) * AB).sum(-1) / (AB * AB).sum(-1), 0, 1)
    return np.hypot(*(P - (A + t[..., None] * AB)).transpose(-1, *range(P.ndim - 1))) if False else np.sqrt(((P - (A + t[..., None] * AB)) ** 2).sum(-1))

def hit_matrix(n, R, T, v, d, rb=0.75, hub=0.8, half=0.3, nphase=360, dt=0.01):
    """returns boolean array over entry-phase samples: True = collision. v in blocks/s, T period in s, d lateral offset (blocks, boat line passes the hub at distance |d|)."""
    t_total = (2 * R + 3.0) / v
    ts = np.arange(0, t_total, dt)
    xs = -R - 1.5 + v * ts
    ph = np.linspace(0, T / n, nphase, endpoint=False)               # entry time shifts over one gap period
    P = np.stack([xs, np.full_like(xs, d)], 1)                      # (nt,2)
    hit = np.zeros(nphase, bool)
    for i in range(n):
        for k, p in enumerate(ph):
            ang = 2 * math.pi * ((ts + p) / T) + 2 * math.pi * i / n
            A = np.stack([hub * np.cos(ang), hub * np.sin(ang)], 1); B = np.stack([R * np.cos(ang), R * np.sin(ang)], 1)
            dd = seg_dist(P, A, B)
            if (dd < rb + half).any(): hit[k] = True
    # hub
    if abs(d) < hub + rb: hit[:] = True
    return hit, ph

def window(n, R, T, v, d, **kw):
    hit, ph = hit_matrix(n, R, T, v, d, **kw)
    safe = ~hit; per = T / n
    return safe.mean() * per, per        # seconds of the gap period in which entering is safe, gap period
