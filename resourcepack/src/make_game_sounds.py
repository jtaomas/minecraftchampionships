"""Generate the game-specific MCC-style sounds into resourcepack/sounds_game/<game>/<moment>.ogg.

owner 2026-12-15: the downloaded packs have no Dodgebolt / Battle Box / Survival Games / Meltdown / HITW / Parkour Warrior /
Build Mart / Rocket Spleef cues. MCC VOD clips (game-plugins/research/mcc_archive/sounds/vod_refs/) are mixed with music and
voice, so they are references only: each sound here is our own synthesis (additive brass/bell voices, filtered noise, FFT
filters, reverb), occasionally layered with a real MCC sample from the research archive (never shipped alone).

Run: python resourcepack/src/make_game_sounds.py   (deterministic; then python resourcepack/src/add_game_sounds.py)
"""
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(__file__))
from gs_lib import *  # noqa: F401,F403,E402

OUT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', 'sounds_game'))
SOUNDS = {}   # 'game/moment' -> function() -> float array
MAX_LEN = {'survival_games/border_siren': 2.8, 'survival_games/border_shrink': 3.0}   # seconds; most sounds are well under 2 s


def snd(name):
    def deco(fn):
        SOUNDS[name] = fn
        return fn
    return deco


# =============================================================================================== DODGEBOLT
@snd('dodgebolt/arrow_shot')
def _():
    # bow release: string "thwack", a damped twang and a quick air whoosh that sweeps down as the arrow leaves
    click = bandpass(noise(0.05, 21), 900, 4200, 2) * env_exp(0.05, 0.0008, 0.012)
    twang = (sine(glide(0.30, 340, 190, 0.5)) * env_exp(0.30, 0.001, 0.07)
             + 0.5 * sine(glide(0.30, 680, 380, 0.5)) * env_exp(0.30, 0.001, 0.05)
             + 0.25 * sine(glide(0.30, 1020, 570, 0.5)) * env_exp(0.30, 0.001, 0.035))
    wh = sweep_bandpass(noise(0.42, 22), 3600, 900, 0.9, 20) * env_gauss(0.42, 0.07, 0.07)
    return mix((click, 0.0, 1.0), (twang, 0.0, 0.55), (wh, 0.015, 1.3))


@snd('dodgebolt/arrow_hit')
def _():
    # arrow into a player: bright hit-marker "tick" over a body thud with a short pitched ring
    tick = highpass(noise(0.03, 31), 2500, 2) * env_exp(0.03, 0.0004, 0.006)
    ring = bell(1760, 0.40, 0.18, ((1, 1, 1), (1.5, 0.55, 0.7), (2.0, 0.35, 0.5), (3.01, 0.15, 0.3)))
    thud = thump(190, 70, 0.22, 0.07, 0.0)
    return mix((tick, 0.0, 1.2), (thud, 0.0, 0.9), (ring, 0.004, 0.55))


@snd('dodgebolt/arrow_stick')
def _():
    # arrow sticking into the floor/wall: dry wood-ish thunk with a short vibrating shaft
    thunk = thump(260, 110, 0.14, 0.04, 0.35)
    tw = sine(glide(0.25, 640, 560, 1), None) * env_exp(0.25, 0.002, 0.05) * (1 + 0.5 * sine(38, n_of(0.25)))
    return mix((thunk, 0.0, 1.0), (tw, 0.01, 0.22))


@snd('dodgebolt/arrow_pickup')
def _():
    # MCC "got it" pop: two quick rising notes with a soft attack and a small sparkle
    a = sine(glide(0.10, 520, 780, 0.7)) * env_exp(0.10, 0.004, 0.05)
    b = sine(glide(0.20, 780, 1170, 0.7)) * env_exp(0.20, 0.004, 0.09) + 0.3 * sine(2340, n_of(0.2)) * env_exp(0.2, 0.002, 0.05)
    sp = sparkle(0.25, 60, 3500, 7000, 0.04, 8)
    return mix((a, 0.0, 0.8), (b, 0.07, 1.0), (sp, 0.09, 0.35))


@snd('dodgebolt/arrow_spawn')
def _():
    # the arrow materialises on its pad: soft magical drop, rising shimmer and a settling chime
    shim = sparkle(0.9, 55, 2400, 8000, 0.14, 13)
    swell = sine(glide(0.5, 330, 990, 0.8), None) * env_gauss(0.5, 0.3, 0.14) * 0.5
    chime = bell(1318, 0.8, 0.45) * 0.7 + bell(1975, 0.8, 0.3) * 0.35
    low = thump(150, 80, 0.25, 0.09, 0.0) * 0.8
    return mix((shim, 0.05, 0.8), (swell, 0.0, 0.5), (chime, 0.28, 0.8), (low, 0.30, 0.7))


@snd('dodgebolt/shrink_warning')
def _():
    # one red pulse of the ring: urgent two-tone klaxon blip (square through a lowpass, slight bite)
    n = n_of(0.34)

    def blip(f):
        s = square(f, n_of(0.15)) * 0.6 + saw(f * 1.005, n_of(0.15)) * 0.4
        return lowpass(s, 3200, 2) * env_adsr(0.15, 0.004, 0.02, 0.85, 0.04)
    x = mix((blip(930), 0.0, 1.0), (blip(700), 0.16, 1.0))
    return reverb(x, 0.35, 0.12, 4500)


@snd('dodgebolt/shrink')
def _():
    # the ring falls away into the lava: sub drop, stone crack, tumbling rubble and a lava hiss tail
    # VOD ref (Pride 2026 Admin POV 2:48:23): after the red ring vanishes a sustained 60-150 Hz boom rings for ~1.7 s
    sub = sine(glide(1.7, 125, 52, 0.7)) * env_adsr(1.7, 0.03, 0.35, 0.6, 0.9)
    sub += 0.5 * sine(glide(1.7, 250, 104, 0.7)) * env_adsr(1.7, 0.03, 0.25, 0.4, 0.9)
    crack = bandpass(noise(0.12, 41), 400, 5000, 2) * env_exp(0.12, 0.0008, 0.03)
    rubble = np.zeros(n_of(1.4))
    r = np.random.default_rng(42)
    for i in range(34):
        at = int((r.random() ** 1.6) * n_of(1.0))
        d = n_of(0.08)
        g = bandpass(r.standard_normal(d), 150 + r.random() * 500, 1500 + r.random() * 2500, 2) * np.exp(-np.arange(d) / (SR * 0.02))
        rubble[at:at + d] += g * (0.9 - 0.7 * at / n_of(1.0))
    hiss = highpass(noise(1.3, 43), 2800, 2) * env_gauss(1.3, 0.55, 0.35)
    x = mix((sub, 0.04, 1.0), (crack, 0.0, 1.2), (rubble, 0.02, 0.6), (hiss, 0.1, 0.22))
    return reverb(x, 0.6, 0.15, 3500)


@snd('dodgebolt/player_out')
def _():
    # someone is knocked out: punchy pop, glassy shatter and a short falling "bwomp"
    pop = thump(240, 80, 0.2, 0.05, 0.6)
    shatter = highpass(noise(0.35, 51), 3500, 2) * env_exp(0.35, 0.001, 0.07)
    fall = (saw(glide(0.55, 720, 110, 0.55)) * env_exp(0.55, 0.004, 0.2))
    fall = lowpass(fall, 1800, 2) * 0.6
    return mix((pop, 0.0, 1.0), (shatter, 0.0, 0.55), (fall, 0.03, 0.7))


@snd('dodgebolt/player_out_self')
def _():
    # you are out: heavy low drop, closing muffle and a slow heartbeat
    drop = sine(glide(1.2, 260, 38, 0.5)) * env_exp(1.2, 0.003, 0.4)
    grit = lowpass(noise(1.0, 61), 700, 2) * env_exp(1.0, 0.002, 0.25)
    hb = mix((thump(110, 55, 0.2, 0.07, 0), 0.0, 1.0), (thump(100, 50, 0.2, 0.07, 0), 0.20, 0.7),
             (thump(95, 48, 0.2, 0.07, 0), 0.62, 0.5), (thump(90, 46, 0.2, 0.07, 0), 0.82, 0.35))
    x = mix((drop, 0.0, 1.0), (grit, 0.0, 0.5), (hb, 0.05, 0.9))
    return reverb(lowpass(x, 2600, 2), 0.7, 0.2, 2200)


@snd('dodgebolt/lava_fall')
def _():
    # falling off the deck into the lava: whoosh down, heavy splash, sizzle
    fall = sweep_bandpass(noise(0.6, 71), 2200, 350, 0.8, 18) * env_exp(0.6, 0.05, 0.4)
    splash = bandpass(noise(0.5, 72), 300, 3500, 2) * env_exp(0.5, 0.002, 0.12)
    boom = thump(150, 45, 0.5, 0.14, 0.0)
    sizzle = highpass(noise(1.0, 73), 3000, 2) * env_gauss(1.0, 0.35, 0.3) * (0.6 + 0.4 * np.sin(2 * np.pi * 23 * tt(1.0)))
    bloop = sum(sine(glide(0.12, f, f * 1.8, 1)) * env_exp(0.12, 0.003, 0.04) for f in (190, 250))
    return mix((fall, 0.0, 0.7), (splash, 0.5, 1.0), (boom, 0.5, 0.9), (sizzle, 0.55, 0.28), (bloop, 0.9, 0.3))


@snd('dodgebolt/round_start')
def _():
    # the round is live: short brass stab on a power chord with a cymbal swell, then clear air
    chord = np.zeros(n_of(1.0))
    for note, g in (('A2', 1.0), ('E3', 0.8), ('A3', 0.9), ('C#4', 0.55), ('E4', 0.5)):
        v = brass(hz(note), 1.0, 0.04, 0.95, 0.5)
        chord += v * g * env_adsr(1.0, 0.012, 0.3, 0.45, 0.35)
    hit = thump(120, 50, 0.3, 0.1, 0.4)
    sw = highpass(noise(1.0, 81), 5000, 2) * env_gauss(1.0, 0.18, 0.2) * 0.4
    return reverb(mix((chord, 0.0, 0.5), (hit, 0.0, 0.9), (sw, 0.0, 0.5)), 0.7, 0.2)


@snd('dodgebolt/round_win')
def _():
    # round won: bright rising arpeggio resolving into a held major chord with bells
    notes = [('C5', 0.00), ('E5', 0.09), ('G5', 0.18), ('C6', 0.27)]
    x = np.zeros(1)
    for nm, at in notes:
        v = brass(hz(nm), 0.35, 0.02, 0.96, 0.7) * env_adsr(0.35, 0.006, 0.12, 0.5, 0.15)
        x = place(x, v, at, 0.8)
    held = np.zeros(n_of(1.5))
    for nm in ('C5', 'E5', 'G5', 'C6'):
        held += brass(hz(nm), 1.5, 0.03, 0.92, 0.55, vib=0.003) * env_adsr(1.5, 0.01, 0.4, 0.5, 0.8)
    x = place(x, held, 0.36, 0.55)
    x = place(x, bell(hz('C7'), 1.2, 0.6) * 0.5 + bell(hz('G6'), 1.2, 0.5) * 0.4, 0.36, 0.6)
    x = place(x, sparkle(1.2, 70, 3000, 9000, 0.12, 82), 0.4, 0.5)
    return reverb(x, 0.9, 0.22)


@snd('dodgebolt/round_lose')
def _():
    # round lost: descending minor stab with a dull thud, no sparkle
    x = np.zeros(1)
    for nm, at, d in (('E4', 0.00, 0.28), ('C4', 0.20, 0.28), ('A3', 0.40, 0.9)):
        v = brass(hz(nm), d, 0.05, 0.7, 0.35, vib=0.004) * env_adsr(d, 0.02, 0.1, 0.7, 0.2)
        x = place(x, v, at, 0.9)
    x = place(x, thump(110, 42, 0.5, 0.18, 0.2), 0.4, 0.9)
    return reverb(lowpass(x, 2800, 2), 0.7, 0.18)


@snd('dodgebolt/match_point')
def _():
    # one round from the crown: two heartbeats, a rising riser and a metallic "dun" sting
    hb = mix((thump(105, 50, 0.22, 0.08, 0.1), 0.0, 1.0), (thump(95, 46, 0.22, 0.08, 0.1), 0.17, 0.8),
             (thump(105, 50, 0.22, 0.08, 0.1), 0.60, 1.0), (thump(95, 46, 0.22, 0.08, 0.1), 0.77, 0.8))
    rise = sine(glide(0.85, 180, 900, 1.6)) * env_gauss(0.85, 0.85, 0.35) * 0.35
    rise += sweep_bandpass(noise(0.85, 91), 700, 6500, 0.9, 20) * env_gauss(0.85, 0.85, 0.3) * 0.5
    sting = (bell(hz('D5'), 1.0, 0.55, ((1, 1, 1), (1.5, 0.6, 0.8), (2.0, 0.5, 0.7), (2.76, 0.4, 0.5), (4.2, 0.2, 0.3)))
             + 0.5 * place(np.zeros(n_of(1.0)), brass(hz('D3'), 0.8, 0.02, 0.9, 0.5) * env_exp(0.8, 0.005, 0.3), 0.0))
    x = mix((hb, 0.0, 0.9), (rise, 0.45, 0.8), (sting, 1.28, 0.9))
    return reverb(x, 0.8, 0.2)


@snd('dodgebolt/last_standing')
def _():
    # last one standing (1vN): fast rising whoosh into a single bright ping and a deep pulse
    sw = sweep_bandpass(noise(0.5, 101), 500, 5000, 0.9, 18) * env_exp(0.5, 0.2, 0.2)
    ping = bell(hz('A5'), 0.7, 0.4) * 0.8 + bell(hz('E6'), 0.7, 0.25) * 0.4
    pulse = thump(95, 45, 0.3, 0.1, 0.0)
    return reverb(mix((sw, 0.0, 0.6), (ping, 0.34, 0.9), (pulse, 0.34, 0.9)), 0.6, 0.15)


@snd('dodgebolt/champion')
def _():
    # TAKE THE CROWN: sub boom + cymbal crash, big brass fanfare (C-G-C-E-G rise), confetti pops, bells and a roaring crowd
    total = 4.6
    x = np.zeros(n_of(total))
    boom = thump(90, 32, 1.2, 0.35, 0.3)
    crash = highpass(noise(2.4, 111), 3500, 2) * env_exp(2.4, 0.003, 0.55)
    x = place(x, boom, 0.0, 1.0)
    x = place(x, crash, 0.0, 0.45)
    fan = [('C4', 0.00, 0.22), ('G4', 0.22, 0.22), ('C5', 0.44, 0.22), ('E5', 0.66, 0.22), ('G5', 0.88, 0.5)]
    for nm, at, d in fan:
        v = np.zeros(n_of(d + 0.1))
        for dtn in (0, -12):                      # doubled an octave down for weight
            v += brass(hz(nm) * 2 ** (dtn / 12), d + 0.1, 0.025, 0.97, 0.65, vib=0.002) * (1.0 if dtn == 0 else 0.7)
        v *= env_adsr(d + 0.1, 0.008, 0.08, 0.7, 0.07)
        x = place(x, v, at, 0.75)
    held = np.zeros(n_of(2.6))
    for nm in ('C4', 'G4', 'C5', 'E5', 'G5', 'C6'):
        held += brass(hz(nm), 2.6, 0.04, 0.93, 0.6, vib=0.004) * (0.8 if nm != 'C6' else 0.5)
    held *= env_adsr(2.6, 0.02, 0.5, 0.55, 1.4)
    x = place(x, held, 1.38, 0.62)
    x = place(x, bell(hz('C6'), 3.0, 1.0) * 0.5 + bell(hz('G6'), 3.0, 0.9) * 0.35 + bell(hz('E7'), 3.0, 0.7) * 0.25, 1.4, 0.6)
    for at in (0.45, 1.05, 1.6, 2.25):               # confetti cannons
        pop = S(bandpass(noise(0.18, 120 + int(at * 10)), 500, 6000, 2) * env_exp(0.18, 0.0008, 0.035), thump(260, 90, 0.12, 0.03, 0.4))
        x = place(x, pop, at, 0.5)
    x = place(x, sparkle(2.8, 90, 3000, 9500, 0.14, 130), 1.4, 0.45)
    cr = crowd(3.4, 140, 0.5, 1.0)
    x = place(x, cr, 1.0, 0.55)
    return reverb(x, 1.1, 0.18, 6000)


# =============================================================================================== BATTLE BOX
@snd('battle_box/gate_open')
def _():
    # glass gates drop and the horn calls the fight: servo grind, glass crack/shatter, rising horn stab
    servo = (saw(glide(1.0, 55, 120, 0.8)) * 0.6 + tri(glide(1.0, 110, 240, 0.8)) * 0.4)
    servo = lowpass(servo, 900, 2) * env_gauss(1.0, 0.5, 0.3) * 0.6
    crack = bandpass(noise(0.1, 151), 800, 6500, 2) * env_exp(0.1, 0.0005, 0.02)
    shatter = highpass(noise(0.9, 152), 3200, 2) * env_exp(0.9, 0.002, 0.22)
    tinkle = sparkle(0.7, 70, 3500, 10000, 0.07, 153, True)
    horn = np.zeros(n_of(1.0))
    for nm in ('G3', 'D4', 'G4'):
        horn += brass(hz(nm), 1.0, 0.05, 0.9, 0.5) * 0.7
    horn *= env_adsr(1.0, 0.04, 0.2, 0.6, 0.55)
    x = mix((servo, 0.0, 0.8), (crack, 0.38, 1.0), (shatter, 0.4, 0.55), (tinkle, 0.5, 0.5), (horn, 0.5, 0.55),
            (thump(100, 45, 0.4, 0.15, 0.2), 0.42, 0.8))
    return reverb(x, 0.9, 0.2)


@snd('battle_box/wool_place')
def _():
    # a wool block goes into the centre: soft cloth thump, a muted pop, a tiny upward tick
    cloth = lowpass(noise(0.14, 161), 1400, 2) * env_exp(0.14, 0.003, 0.03)
    th = thump(170, 85, 0.14, 0.04, 0.12)
    tick = sine(glide(0.08, 700, 1050, 1), None) * env_exp(0.08, 0.002, 0.025)
    try:
        sp = load_real('gameplay/cake_sponge.ogg', 0.0, 0.25)
        sp = lowpass(sp, 5000, 2) / (np.max(np.abs(sp)) + 1e-9)
    except Exception:
        sp = np.zeros(10)
    return mix((cloth, 0.0, 0.7), (th, 0.0, 1.0), (tick, 0.015, 0.25), (sp, 0.0, 0.25))


@snd('battle_box/wool_fill')
def _():
    # the centre is yours: three bouncy pops climbing into a bright major chime and sparkle
    x = np.zeros(1)
    for i, f in enumerate((hz('C5'), hz('E5'), hz('G5'))):
        pop = (sine(f, n_of(0.18)) * env_exp(0.18, 0.003, 0.07) + 0.4 * sine(f * 2, n_of(0.18)) * env_exp(0.18, 0.003, 0.04))
        x = place(x, pop, 0.0 + i * 0.075, 0.8)
    x = place(x, bell(hz('C6'), 1.0, 0.5) * 0.8 + bell(hz('E6'), 1.0, 0.4) * 0.5 + bell(hz('G6'), 1.0, 0.35) * 0.4, 0.23, 0.8)
    x = place(x, sparkle(0.9, 60, 3500, 9000, 0.1, 162), 0.25, 0.4)
    x = place(x, thump(140, 70, 0.2, 0.06, 0.0), 0.0, 0.7)
    return reverb(x, 0.6, 0.18)


# =============================================================================================== SURVIVAL GAMES
@snd('survival_games/border_siren')
def _():
    # border warning: a wailing air-raid siren (two sweeps), slight distortion and a low horn under it
    n = n_of(2.6)
    lfo = 0.5 - 0.5 * np.cos(2 * np.pi * np.arange(n) / SR / 1.3)
    f = 420 + 420 * lfo
    s = saw(f, n) * 0.55 + square(f * 1.003, n) * 0.35
    s = np.tanh(2.2 * lowpass(s, 2600, 2)) * env_adsr(2.6, 0.05, 0.1, 0.9, 0.5)
    horn = brass(hz('G2'), 2.6, 0.08, 0.7, 0.5) * env_adsr(2.6, 0.1, 0.3, 0.6, 0.6) * 0.5
    return reverb(mix((s, 0.0, 0.8), (horn, 0.0, 0.5)), 1.1, 0.25, 4000)


@snd('survival_games/border_shrink')
def _():
    # the border starts closing: tectonic rumble, grinding stone, a falling horn blast and a hard impact
    rum = lowpass(noise(2.6, 171), 180, 3) * env_gauss(2.6, 0.9, 0.9)
    grind = bandpass(noise(2.6, 172), 120, 900, 2) * env_gauss(2.6, 1.0, 0.8) * (0.6 + 0.4 * np.sin(2 * np.pi * 9 * tt(2.6)))
    horn = brass(hz('D2'), 2.0, 0.05, 0.85, 0.4) * env_adsr(2.0, 0.03, 0.3, 0.6, 1.0)
    horn2 = brass(hz('A2'), 2.0, 0.05, 0.85, 0.4) * env_adsr(2.0, 0.03, 0.3, 0.55, 1.0)
    hit = thump(80, 30, 0.9, 0.3, 0.3)
    crack = bandpass(noise(0.2, 173), 300, 4500, 2) * env_exp(0.2, 0.001, 0.05)
    return reverb(mix((rum, 0.0, 2.4), (grind, 0.0, 1.1), (horn, 0.0, 0.45), (horn2, 0.0, 0.35), (hit, 0.0, 1.0), (crack, 0.0, 0.7)),
                  1.2, 0.2, 3000)


@snd('survival_games/airdrop_incoming')
def _():
    # a crate is on its way: flare pop, a descending whistle and a faint parachute flutter
    pop = S(bandpass(noise(0.2, 181), 400, 5000, 2) * env_exp(0.2, 0.001, 0.05), thump(200, 80, 0.18, 0.05, 0.3))
    wh = sine(glide(1.4, 2100, 760, 0.7)) * env_exp(1.4, 0.15, 0.7) * 0.3
    wh += sweep_bandpass(noise(1.4, 182), 3200, 1100, 0.5, 16) * env_exp(1.4, 0.2, 0.7) * 0.5
    flap = lowpass(noise(1.4, 183), 900, 2) * (0.5 + 0.5 * np.sin(2 * np.pi * 7 * tt(1.4))) ** 2 * env_gauss(1.4, 1.0, 0.4) * 0.35
    return reverb(mix((pop, 0.0, 1.0), (wh, 0.12, 0.8), (flap, 0.2, 0.9)), 0.8, 0.2)


@snd('survival_games/airdrop_land')
def _():
    # the crate lands: falling whistle cut by a heavy thud, metal clang, dust burst and a canvas flutter
    wh = sine(glide(0.55, 1800, 500, 0.6)) * env_exp(0.55, 0.08, 0.35) * 0.25
    wh += sweep_bandpass(noise(0.55, 191), 2800, 800, 0.5, 14) * env_exp(0.55, 0.1, 0.35) * 0.4
    thud = thump(130, 38, 0.7, 0.2, 0.35)
    clang = bell(310, 1.0, 0.5, ((1, 1, 1), (2.32, 0.7, 0.8), (3.1, 0.5, 0.6), (5.2, 0.3, 0.4), (7.6, 0.18, 0.3))) * 0.6
    dust = lowpass(noise(0.9, 192), 1800, 2) * env_exp(0.9, 0.003, 0.25)
    flap = lowpass(noise(0.8, 193), 800, 2) * (0.5 + 0.5 * np.sin(2 * np.pi * 8 * tt(0.8))) ** 2 * env_exp(0.8, 0.01, 0.4) * 0.3
    return reverb(mix((wh, 0.0, 0.8), (thud, 0.5, 1.0), (clang, 0.5, 0.8), (dust, 0.5, 0.6), (flap, 0.7, 0.6)), 0.9, 0.2)


@snd('survival_games/crate_open')
def _():
    # coin crate cracked open: wooden crack, lid creak, a bright coin cascade and a rising chime
    crack = S(bandpass(noise(0.15, 201), 250, 4000, 2) * env_exp(0.15, 0.0008, 0.035), thump(220, 90, 0.15, 0.04, 0.3))
    creak = sine(glide(0.35, 280, 520, 1), None) * (1 + 0.6 * sine(31, n_of(0.35))) * env_gauss(0.35, 0.17, 0.1) * 0.12
    creak += bandpass(noise(0.35, 202), 500, 1800, 2) * env_gauss(0.35, 0.17, 0.1) * 0.25
    coins = np.zeros(n_of(1.0))
    r = np.random.default_rng(203)
    for i in range(26):
        at = int(r.random() ** 1.3 * n_of(0.65))
        f = 2400 + r.random() * 2600
        c = bell(f, 0.25, 0.09, ((1, 1, 1), (1.47, 0.5, 0.6), (2.31, 0.3, 0.4)))
        coins[at:at + len(c)] += c[:n_of(1.0) - at] * (0.2 + 0.5 * r.random())
    chime = bell(hz('E6'), 1.0, 0.5) * 0.6 + bell(hz('B6'), 1.0, 0.4) * 0.4
    return reverb(mix((crack, 0.0, 1.0), (creak, 0.05, 1.0), (coins, 0.22, 0.65), (chime, 0.3, 0.6)), 0.7, 0.18)


# =============================================================================================== MELTDOWN
@snd('meltdown/heater_place')
def _():
    # a heater goes down: metal clunk, gas ignition "whump" and a warm rising hum
    clunk = S(bell(190, 0.35, 0.12, ((1, 1, 1), (2.4, 0.6, 0.7), (3.7, 0.4, 0.5), (5.6, 0.2, 0.3))) * 0.7, thump(160, 70, 0.2, 0.06, 0.3))
    ign = lowpass(noise(0.45, 211), 1100, 2) * env_exp(0.45, 0.04, 0.12)
    whump = thump(100, 42, 0.5, 0.14, 0.0)
    hum = (tri(glide(0.8, 110, 150, 0.5)) * 0.6 + sine(glide(0.8, 220, 300, 0.5)) * 0.25) * env_gauss(0.8, 0.45, 0.28)
    crackle = highpass(noise(0.5, 212), 3500, 2) * (np.random.default_rng(213).random(n_of(0.5)) > 0.992) * 6
    crackle = lowpass(crackle, 9000, 2) * env_exp(0.5, 0.1, 0.25)
    return reverb(mix((clunk, 0.0, 0.9), (ign, 0.08, 0.7), (whump, 0.08, 0.9), (hum, 0.12, 0.45), (crackle, 0.15, 0.6)), 0.5, 0.15)


@snd('meltdown/heater_break')
def _():
    # a heater is smashed: metallic crunch, sparks, a flaming gasp dying out
    crunch = bandpass(noise(0.18, 221), 300, 6000, 2) * env_exp(0.18, 0.0005, 0.04)
    clang = bell(240, 0.8, 0.3, ((1, 1, 1), (2.4, 0.7, 0.7), (3.7, 0.5, 0.5), (5.6, 0.3, 0.3), (8.2, 0.2, 0.2))) * 0.6
    sparks = highpass(noise(0.5, 222), 4500, 2) * (np.random.default_rng(223).random(n_of(0.5)) > 0.985) * 5
    sparks = lowpass(sparks, 10000, 2) * env_exp(0.5, 0.002, 0.18)
    hiss = lowpass(highpass(noise(0.7, 224), 900, 2), 4500, 2) * env_exp(0.7, 0.02, 0.2) * sine(glide(0.7, 60, 18, 1), None) ** 2
    dn = sine(glide(0.5, 220, 50, 0.5)) * env_exp(0.5, 0.003, 0.15) * 0.8
    return reverb(mix((crunch, 0.0, 1.1), (clang, 0.0, 0.8), (sparks, 0.02, 0.8), (hiss, 0.05, 0.7), (dn, 0.0, 0.8)), 0.5, 0.15)


@snd('meltdown/coin_crate')
def _():
    # coin crate mined: pick strike, crate pop, then a heavy shower of coins and a chime
    hit = S(bandpass(noise(0.1, 231), 600, 6000, 2) * env_exp(0.1, 0.0005, 0.02), thump(240, 100, 0.12, 0.03, 0.4))
    pop = thump(150, 70, 0.25, 0.08, 0.2)
    coins = np.zeros(n_of(1.2))
    r = np.random.default_rng(232)
    for i in range(34):
        at = int(r.random() ** 1.2 * n_of(0.85))
        f = 2000 + r.random() * 3000
        c = bell(f, 0.3, 0.1, ((1, 1, 1), (1.47, 0.5, 0.6), (2.31, 0.3, 0.4)))
        coins[at:at + len(c)] += c[:n_of(1.2) - at] * (0.2 + 0.5 * r.random())
    chime = bell(hz('G6'), 1.0, 0.5) * 0.5 + bell(hz('D7'), 1.0, 0.35) * 0.3
    return reverb(mix((hit, 0.0, 1.0), (pop, 0.02, 0.8), (coins, 0.08, 0.7), (chime, 0.25, 0.6)), 0.6, 0.15)


@snd('meltdown/door_close')
def _():
    # a safety door seals: pneumatic hiss, heavy slam, bolts locking and a low boom through the facility
    hiss = highpass(noise(0.6, 241), 2500, 2) * env_exp(0.6, 0.02, 0.15) * 0.5
    slam = S(thump(120, 36, 0.8, 0.22, 0.5), bandpass(noise(0.25, 242), 200, 3500, 2) * env_exp(0.25, 0.0008, 0.06))
    clang = bell(150, 1.0, 0.5, ((1, 1, 1), (2.4, 0.7, 0.8), (3.9, 0.5, 0.6), (6.1, 0.3, 0.4))) * 0.6
    bolt1 = bandpass(noise(0.06, 243), 800, 5000, 2) * env_exp(0.06, 0.0005, 0.012) + thump(300, 140, 0.06, 0.02, 0.0)
    return reverb(mix((hiss, 0.0, 0.8), (slam, 0.3, 1.0), (clang, 0.3, 0.8), (bolt1, 0.65, 0.8), (bolt1, 0.78, 0.7)), 1.1, 0.28, 3000)


# =============================================================================================== HOLE IN THE WALL
@snd('hole_in_the_wall/wall_pass')
def _():
    # a wall sweeps through. VOD ref (Double Date, Admin POV 1:38:36): the cue is a soft, steady 120-300 Hz band rumble lasting ~1.5 s
    # with little top end, so: a body band that swells and fades, a gentle air push over it and a low sub underneath
    d = 1.5
    body = bandpass(noise(d, 250), 110, 320, 3) * env_gauss(d, 0.62, 0.34) * 2.2
    body2 = bandpass(noise(d, 254), 320, 900, 2) * env_gauss(d, 0.62, 0.26) * 0.9
    air = sweep_bandpass(noise(d, 251), 700, 2400, 0.9, 24) * env_gauss(d, 0.45, 0.16) * 0.35
    air += sweep_bandpass(noise(d, 252), 2400, 700, 0.9, 24) * env_gauss(d, 0.78, 0.18) * 0.3
    sub = sine(glide(d, 72, 52, 1), None) * env_gauss(d, 0.62, 0.3) * 0.5
    return mix((body, 0.0, 1.0), (body2, 0.0, 1.0), (air, 0.0, 1.0), (sub, 0.0, 0.8))


# =============================================================================================== PARKOUR WARRIOR
@snd('parkour_warrior/medal')
def _():
    # medal earned: a metallic coin strike, a rising two-note ring and a sparkle (pitch it up for higher tiers)
    strike = bandpass(noise(0.05, 261), 2500, 9000, 2) * env_exp(0.05, 0.0005, 0.01)
    ring = bell(hz('E6'), 0.9, 0.45, ((1, 1, 1), (2.76, 0.5, 0.6), (5.4, 0.3, 0.4), (8.9, 0.15, 0.3))) * 0.8
    ring2 = bell(hz('B6'), 0.9, 0.45, ((1, 1, 1), (2.76, 0.5, 0.6), (5.4, 0.3, 0.4))) * 0.7
    low = bell(hz('E5'), 0.8, 0.35) * 0.35
    sp = sparkle(0.7, 60, 4000, 11000, 0.09, 262)
    return reverb(mix((strike, 0.0, 0.9), (ring, 0.0, 0.8), (ring2, 0.09, 0.8), (low, 0.0, 0.8), (sp, 0.1, 0.5)), 0.7, 0.2)


# =============================================================================================== BUILD MART
@snd('build_mart/build_complete')
def _():
    # build finished: two hammer taps, a rising three-note "ta-da" chime and a soft sparkle
    tap = thump(420, 160, 0.09, 0.025, 0.5)
    chimes = np.zeros(1)
    for i, nm in enumerate(('G5', 'B5', 'D6')):
        chimes = place(chimes, bell(hz(nm), 0.8, 0.4) * 0.8 + 0.4 * sine(hz(nm) * 2, n_of(0.8)) * env_exp(0.8, 0.002, 0.2), i * 0.09, 1.0)
    chimes = place(chimes, bell(hz('G6'), 1.2, 0.6) * 0.7 + bell(hz('D7'), 1.2, 0.4) * 0.35, 0.3, 1.0)
    return reverb(mix((tap, 0.0, 0.7), (tap, 0.11, 0.5), (chimes, 0.25, 0.9), (sparkle(0.9, 50, 3500, 9500, 0.1, 271), 0.4, 0.4)), 0.7, 0.2)


@snd('build_mart/golden_build')
def _():
    # a golden build appears: bright fanfare of bells under a brass swell with shimmer
    x = np.zeros(1)
    for i, nm in enumerate(('C5', 'E5', 'G5', 'C6', 'E6')):
        x = place(x, bell(hz(nm), 1.2, 0.5) * 0.8, i * 0.08, 0.9)
    held = np.zeros(n_of(1.4))
    for nm in ('C4', 'G4', 'C5', 'E5'):
        held += brass(hz(nm), 1.4, 0.05, 0.9, 0.5) * 0.7
    x = place(x, held * env_adsr(1.4, 0.03, 0.3, 0.55, 0.8), 0.3, 0.5)
    x = place(x, sparkle(1.3, 80, 3000, 10000, 0.12, 281), 0.3, 0.5)
    return reverb(x, 1.0, 0.22)


# =============================================================================================== ROCKET SPLEEF
@snd('rocket_spleef/rocket_launch')
def _():
    # a rocket leaves the launcher: pop of compressed air, a hissing thrust that thins out as it flies away
    pop = S(thump(210, 70, 0.14, 0.04, 0.4), bandpass(noise(0.1, 291), 400, 5000, 2) * env_exp(0.1, 0.0005, 0.02))
    thr = sweep_bandpass(noise(0.7, 292), 1400, 4200, 0.9, 20) * env_exp(0.7, 0.01, 0.2)
    thr += lowpass(noise(0.7, 293), 500, 2) * env_exp(0.7, 0.01, 0.25) * 0.9
    wh = sine(glide(0.5, 520, 1300, 0.8), None) * env_exp(0.5, 0.01, 0.15) * 0.15
    return mix((pop, 0.0, 1.0), (thr, 0.01, 0.75), (wh, 0.02, 0.6))


# Measured on MCC 33 Admin POV (Rocket Spleef Rush, 0:10:30-0:14:30): averaged explosion-only spectrum (onset minus the 0.4 s before it,
# 14 strongest blasts, music pad at 0.7-1.1 kHz excluded by the subtraction), 1/3-octave dB relative to the loudest band.
RSR_BLAST_HZ = [40, 50, 63, 80, 101, 127, 160, 202, 254, 320, 403, 508, 640, 806, 1016, 1280, 1613, 2032, 2560, 3225, 4064, 5120, 6451, 8127, 10240]
RSR_BLAST_DB = [-17.8, -12.2, -1.4, -7.6, -3.4, -4.0, -7.3, -2.2, -3.2, -1.3, -2.0, 0.0, -3.3, -7.3, -7.9, -8.9, -8.0, -5.3, -6.7, -8.3, -11.2, -12.8, -16.2, -17.7, -16.4]


@snd('rocket_spleef/rocket_explode')
def _():
    # the blast: its body is white noise EQ'd to the spectrum measured on the VOD (flat 60-600 Hz, gentle roll-off above 3 kHz),
    # a sharp crack, a short sub thump and a few flying chunks; fast decay (~0.25 s) with a short tail like the VOD blasts
    body = eq_curve(noise(1.2, 301), RSR_BLAST_HZ, RSR_BLAST_DB) * (env_exp(1.2, 0.002, 0.16) + 0.35 * env_exp(1.2, 0.004, 0.45))
    crack = bandpass(noise(0.12, 304), 600, 7000, 2) * env_exp(0.12, 0.0004, 0.025)
    boom = thump(100, 34, 0.7, 0.2, 0.2)
    deb = np.zeros(n_of(1.0))
    r = np.random.default_rng(303)
    for i in range(18):
        at = int(r.random() ** 1.5 * n_of(0.6))
        d = n_of(0.06)
        g = bandpass(r.standard_normal(d), 300 + r.random() * 600, 1800 + r.random() * 2500, 2) * np.exp(-np.arange(d) / (SR * 0.014))
        deb[at:at + d] += g * (0.7 - 0.4 * at / n_of(0.6))
    x = mix((body, 0.0, 1.0), (crack, 0.0, 1.0), (boom, 0.0, 0.9), (deb, 0.06, 0.4))
    return reverb(x, 0.6, 0.15, 4500)


@snd('rocket_spleef/tnt_time')
def _():
    # TNT Time: three low ticking beeps, then a deep alarm blast
    x = np.zeros(1)
    for i in range(3):
        b = lowpass(square(560, n_of(0.12)), 2500, 2) * env_adsr(0.12, 0.003, 0.02, 0.8, 0.03)
        x = place(x, b, i * 0.18, 0.7)
    horn = brass(hz('E2'), 1.0, 0.04, 0.85, 0.45) * env_adsr(1.0, 0.02, 0.2, 0.7, 0.4)
    horn += brass(hz('B2'), 1.0, 0.04, 0.85, 0.45) * env_adsr(1.0, 0.02, 0.2, 0.6, 0.4) * 0.7
    x = place(x, horn, 0.58, 0.6)
    x = place(x, thump(90, 36, 0.6, 0.2, 0.2), 0.58, 0.9)
    return reverb(x, 0.8, 0.2)


def render_all(only=None):
    stats = []
    for name, fn in SOUNDS.items():
        if only and not any(name.startswith(o) for o in only):
            continue
        x = finalize(fn(), max_len=MAX_LEN.get(name, 4.7))
        write_ogg(os.path.join(OUT, name + '.ogg'), x)
        pk = 20 * np.log10(np.max(np.abs(x)) + 1e-12)
        act = x[np.abs(x) > 0.02]
        rms = 20 * np.log10(np.sqrt(np.mean(act ** 2)) + 1e-12)
        stats.append((name, len(x) / SR, pk, rms))
    return stats


if __name__ == '__main__':
    for n, d, pk, rms in render_all(sys.argv[1:] or None):
        print(f'{n:40s} {d:5.2f}s  peak {pk:6.1f} dBFS  rms {rms:6.1f} dBFS')
