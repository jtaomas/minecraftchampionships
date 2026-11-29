"""Small shared helpers of the Loop Lake builder."""
import math
import numpy as np


def C(n): return "minecraft:%s_concrete" % n


def right(t): return np.array([-t[1], t[0]])          # right-hand side of travel (map x east, z south)


def yaw_of(d):                                         # minecraft yaw for a travel direction (dx, dz)
    return -math.degrees(math.atan2(d[0], d[1]))


def tang(L, i, k=3):
    a = L[max(0, i - k)]; b = L[min(len(L) - 1, i + k)]; t = b - a
    return t / max(1e-9, float(np.hypot(*t)))
