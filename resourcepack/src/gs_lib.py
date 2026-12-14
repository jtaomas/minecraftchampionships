"""Small synthesis toolkit for the MCC-style game sounds (numpy only; Ogg Vorbis via soundfile).

Everything is mono, 44.1 kHz. Helpers: oscillators, additive brass/bell voices, FFT filters, reverb, layering and a
loudness normaliser so every sound in resourcepack/sounds_game/ sits at the same level.
"""
import os

import numpy as np
import soundfile as sf

SR = 44100
RNG = np.random.default_rng(1507)

REAL_MCC = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..', 'game-plugins', 'research',
                                        'mcc_archive', 'sounds', 'event'))


def n_of(sec):
    return int(round(sec * SR))


def tt(sec):
    return np.arange(n_of(sec)) / SR


def silence(sec):
    return np.zeros(n_of(sec))


def hz(note):
    names = {'C': -9, 'C#': -8, 'Db': -8, 'D': -7, 'D#': -6, 'Eb': -6, 'E': -5, 'F': -4, 'F#': -3, 'Gb': -3, 'G': -2,
             'G#': -1, 'Ab': -1, 'A': 0, 'A#': 1, 'Bb': 1, 'B': 2}
    return 440.0 * 2 ** ((names[note[:-1]] + 12 * (int(note[-1]) - 4)) / 12)


# ------------------------------------------------------------------ envelopes
def env_exp(sec, attack=0.003, tau=0.1, floor=0.0):
    """Linear attack, exponential decay (tau seconds)."""
    n = n_of(sec)
    t = np.arange(n) / SR
    a = max(1, int(attack * SR))
    e = np.exp(-t / max(tau, 1e-4))
    e[:a] *= np.linspace(0, 1, a)
    return floor + (1 - floor) * e


def env_adsr(sec, a=0.01, d=0.1, s=0.7, r=0.1):
    n = n_of(sec)
    e = np.ones(n) * s
    A, D, R = int(a * SR), int(d * SR), int(r * SR)
    A = min(A, n)
    e[:A] = np.linspace(0, 1, max(A, 1))
    D = min(D, n - A)
    if D > 0:
        e[A:A + D] = np.linspace(1, s, D)
    R = min(R, n)
    if R > 0:
        e[n - R:] *= np.linspace(1, 0, R)
    return e


def env_gauss(sec, centre, width):
    t = np.arange(n_of(sec)) / SR
    return np.exp(-0.5 * ((t - centre) / width) ** 2)


def glide(sec, f0, f1, curve=1.0):
    """Frequency array from f0 to f1 with an exponential-ish curve (curve<1 = fast start)."""
    x = np.linspace(0, 1, n_of(sec)) ** curve
    return f0 * (f1 / f0) ** x


# ------------------------------------------------------------------ oscillators
def phase_of(freq, n=None):
    if np.isscalar(freq):
        freq = np.full(n, float(freq))
    return 2 * np.pi * np.cumsum(freq) / SR


def sine(freq, n=None, ph0=0.0):
    return np.sin(phase_of(freq, n) + ph0)


def saw(freq, n=None):
    ph = (phase_of(freq, n) / (2 * np.pi)) % 1.0
    return 2 * ph - 1


def square(freq, n=None, duty=0.5):
    ph = (phase_of(freq, n) / (2 * np.pi)) % 1.0
    return np.where(ph < duty, 1.0, -1.0)


def tri(freq, n=None):
    ph = (phase_of(freq, n) / (2 * np.pi)) % 1.0
    return 4 * np.abs(ph - 0.5) - 1


def noise(sec, seed=None):
    r = RNG if seed is None else np.random.default_rng(seed)
    return r.standard_normal(n_of(sec))


# ------------------------------------------------------------------ filters (zero phase, FFT)
def _fft_apply(x, shape):
    n = len(x)
    N = 1 << (n - 1).bit_length()
    X = np.fft.rfft(x, N)
    f = np.fft.rfftfreq(N, 1 / SR)
    return np.fft.irfft(X * shape(f), N)[:n]


def lowpass(x, fc, order=4):
    return _fft_apply(x, lambda f: 1 / np.sqrt(1 + (f / fc) ** (2 * order)))


def highpass(x, fc, order=4):
    return _fft_apply(x, lambda f: 1 / np.sqrt(1 + (fc / np.maximum(f, 1e-3)) ** (2 * order)))


def bandpass(x, lo, hi, order=3):
    return _fft_apply(x, lambda f: 1 / np.sqrt(1 + (f / hi) ** (2 * order)) / np.sqrt(1 + (lo / np.maximum(f, 1e-3)) ** (2 * order)))


def peak_eq(x, fc, gain_db, q=2.0):
    g = 10 ** (gain_db / 20)
    return _fft_apply(x, lambda f: 1 + (g - 1) * np.exp(-0.5 * (np.log2(np.maximum(f, 1) / fc) * q) ** 2))


def sweep_bandpass(x, f_start, f_end, width=0.6, blocks=24):
    """Noise-friendly moving band-pass: blocks with crossfades, centre moving f_start -> f_end (exponential)."""
    n = len(x)
    out = np.zeros(n)
    win = np.hanning(2 * (n // blocks + 1))
    hop = n // blocks
    for i in range(blocks + 1):
        c = f_start * (f_end / f_start) ** (i / blocks)
        s = max(0, i * hop - hop)
        e = min(n, s + len(win))
        seg = np.zeros(len(win))
        seg[:e - s] = x[s:e]
        lo, hi = c * (1 - width * 0.5), c * (1 + width)
        filt = bandpass(seg, max(lo, 20), hi, 2) * win
        out[s:e] += filt[:e - s]
    return out


def echo(x, delay, fb=0.4, taps=4, lp=None):
    out = np.copy(x)
    d = n_of(delay)
    cur = x
    for k in range(1, taps + 1):
        cur = cur * fb
        if lp:
            cur = lowpass(cur, lp, 2)
        pad = np.zeros(len(out) + d * k)
        pad[:len(out)] = out
        pad[d * k:d * k + len(cur)] += cur
        out = pad
    return out


def reverb(x, rt=0.8, mix=0.25, lp=5500, predelay=0.012, seed=3):
    """Convolution reverb with a generated exponentially-decaying noise IR (tail added to the length)."""
    r = np.random.default_rng(seed)
    n_ir = n_of(rt * 1.3)
    t = np.arange(n_ir) / SR
    ir = r.standard_normal(n_ir) * np.exp(-6.9 * t / rt)
    ir = lowpass(ir, lp, 2)
    ir[:n_of(predelay)] = 0
    ir /= np.sqrt(np.sum(ir ** 2)) + 1e-9
    N = 1 << (len(x) + n_ir - 1).bit_length()
    wet = np.fft.irfft(np.fft.rfft(x, N) * np.fft.rfft(ir, N), N)[:len(x) + n_ir]
    dry = np.zeros(len(wet))
    dry[:len(x)] = x
    return dry * (1 - mix) + wet * mix * 2.2


# ------------------------------------------------------------------ voices
def brass(f, sec, bright_attack=0.06, bright_peak=0.93, bright_end=0.55, vib=0.0, detune=0.004, harm=14):
    """Additive brass-ish voice: saw-like harmonics whose brightness swells then relaxes; two detuned layers."""
    n = n_of(sec)
    t = np.arange(n) / SR
    a = max(bright_attack, 1e-3)
    b = np.where(t < a, bright_end + (bright_peak - bright_end) * 0, 0) + 0
    b = bright_end + (bright_peak - bright_end) * np.exp(-np.maximum(t - a, 0) / (sec * 0.45))
    b = np.where(t < a, bright_end + (bright_peak - bright_end) * t / a, b)
    vf = f * (1 + vib * np.sin(2 * np.pi * 5.5 * t))
    out = np.zeros(n)
    for dt in (-detune, 0.0, detune):
        ph = np.cumsum(vf * (1 + dt)) * 2 * np.pi / SR
        for h in range(1, harm + 1):
            if f * h > 9000:
                break
            out += np.sin(h * ph) / h * b ** (h - 1)
    return out / 3


def bell(f, sec, tau=0.5, partials=((1, 1.0, 1.0), (2.0, 0.5, 0.7), (2.76, 0.35, 0.5), (5.4, 0.18, 0.3), (8.9, 0.08, 0.2))):
    n = n_of(sec)
    out = np.zeros(n)
    for ratio, amp, dec in partials:
        out += amp * sine(f * ratio, n) * env_exp(sec, 0.0015, tau * dec)
    return out


def pluck(f, sec, tau=0.25, bright=0.6):
    n = n_of(sec)
    out = np.zeros(n)
    for h in range(1, 9):
        out += sine(f * h, n) / h ** (1 + (1 - bright)) * env_exp(sec, 0.001, tau / (1 + 0.6 * h))
    return out


def thump(f0, f1, sec, tau=0.12, click=0.2):
    n = n_of(sec)
    fr = glide(sec, f0, f1, 0.35)
    body = sine(fr, n) * env_exp(sec, 0.001, tau)
    if click:
        c = highpass(noise(sec, 11), 1500, 2) * env_exp(sec, 0.0005, 0.006)
        body += click * c
    return body


def sparkle(sec, density=40, f_lo=2500, f_hi=7500, tau=0.10, seed=5, descending=False):
    r = np.random.default_rng(seed)
    n = n_of(sec)
    out = np.zeros(n)
    for i in range(int(density * sec)):
        pos = r.random() ** (1.5 if not descending else 0.8)
        at = int(pos * (n - n_of(tau * 4)))
        f = f_lo * (f_hi / f_lo) ** (r.random() if not descending else 1 - pos * 0.8 * r.random())
        g = bell(f, tau * 4, tau, ((1, 1, 1), (2.01, 0.3, 0.6)))
        out[at:at + len(g)] += g[:n - at] * (0.15 + 0.35 * r.random())
    return out


def crowd(sec, seed=9, swell=0.4, level=1.0):
    """Synthetic crowd roar: pink-ish noise through moving vowel formants (~ 'aaah'), with swell envelope."""
    n = n_of(sec)
    base = noise(sec, seed)
    lowp = lowpass(base, 3200, 2)
    out = np.zeros(n)
    for fc, w, g in ((450, 0.5, 1.0), (1100, 0.5, 0.8), (2500, 0.5, 0.35)):
        out += g * bandpass(lowp, fc * (1 - w / 2), fc * (1 + w / 2), 2)
    t = np.arange(n) / SR
    am = 0.75 + 0.25 * lowpass(noise(sec, seed + 1), 9, 2) / (np.std(lowpass(noise(sec, seed + 1), 9, 2)) + 1e-9)
    e = np.minimum(1, t / max(swell, 1e-3)) * np.minimum(1, (sec - t) / max(sec * 0.5, 1e-3)) ** 1.0
    return out * np.clip(am, 0.3, 1.6) * e * level


# ------------------------------------------------------------------ mixing
def place(buf, x, at=0.0, gain=1.0):
    """Add x into buf (growing it if needed); returns the (possibly new) buffer."""
    s = n_of(at)
    need = s + len(x)
    if need > len(buf):
        buf = np.concatenate([buf, np.zeros(need - len(buf))])
    buf[s:s + len(x)] += x * gain
    return buf


def mix(*layers):
    """layers: (signal, at_seconds, gain) tuples."""
    buf = np.zeros(1)
    for sig, at, g in layers:
        buf = place(buf, sig, at, g)
    return buf


def load_real(rel, start=0.0, dur=None):
    """Load a real MCC sample from the research archive as mono 44.1 kHz float."""
    x, sr = sf.read(os.path.join(REAL_MCC, rel), always_2d=True)
    x = x.mean(axis=1)
    if sr != SR:
        n = int(len(x) * SR / sr)
        x = np.interp(np.linspace(0, len(x) - 1, n), np.arange(len(x)), x)
    s = n_of(start)
    e = len(x) if dur is None else s + n_of(dur)
    return x[s:e]


def fade(x, fin=0.002, fout=0.02):
    x = np.copy(x)
    a, b = min(len(x), n_of(fin)), min(len(x), n_of(fout))
    if a > 0:
        x[:a] *= np.linspace(0, 1, a)
    if b > 0:
        x[-b:] *= np.linspace(1, 0, b) ** 1.5
    return x


def trim(x, thresh_db=-50, keep_tail=0.01):
    pk = np.max(np.abs(x)) + 1e-12
    idx = np.where(np.abs(x) > pk * 10 ** (thresh_db / 20))[0]
    if len(idx) == 0:
        return x
    return x[max(0, idx[0] - n_of(0.002)):min(len(x), idx[-1] + n_of(keep_tail))]


def finalize(x, rms_db=-15.0, peak_db=-1.5, max_len=None):
    """Remove DC, trim silence, fade, loudness-normalise (RMS over the audible part) with a soft limiter."""
    x = np.asarray(x, dtype=float)
    x = x - np.mean(x)
    x = trim(x)
    if max_len:
        x = x[:n_of(max_len)]
    x = fade(x, 0.0015, min(0.06, len(x) / SR * 0.25))
    pk = np.max(np.abs(x)) + 1e-12
    x = x / pk
    # loudness: RMS of the loudest 400 ms window (a "momentary" measure), so short stings and long swells sit alike
    w = min(len(x), n_of(0.4))
    c = np.concatenate([[0.0], np.cumsum(x ** 2)])
    ms = (c[w:] - c[:-w]) / w
    rms = np.sqrt(np.max(ms)) if len(ms) else 1.0
    if len(x) < n_of(0.4):
        rms *= np.sqrt(len(x) / n_of(0.4)) ** 0.5   # very short hits: count the audible part more (they are heard as one event)
    g = 10 ** (rms_db / 20) / max(rms, 1e-6)
    y = x * g
    lim = 10 ** (peak_db / 20)
    over = np.abs(y) > lim * 0.6
    if over.any():
        k = lim
        y = np.where(np.abs(y) > 0.6 * k, np.sign(y) * (0.6 * k + (k - 0.6 * k) * np.tanh((np.abs(y) - 0.6 * k) / (0.4 * k))), y)
    return y


def write_ogg(path, x):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    sf.write(path, np.clip(x, -1, 1).astype(np.float32), SR, format='OGG', subtype='VORBIS')


def S(*xs):
    """Sum signals of different lengths (padded with silence)."""
    n = max(len(x) for x in xs)
    out = np.zeros(n)
    for x in xs:
        out[:len(x)] += x
    return out


def eq_curve(x, freqs, gains_db):
    """Impose a measured spectral envelope: FFT-multiply x by the log-interpolated gain curve (dB per frequency)."""
    freqs = np.asarray(freqs, float)
    g = np.asarray(gains_db, float)
    return _fft_apply(x, lambda f: 10 ** (np.interp(np.log(np.maximum(f, 1.0)), np.log(freqs), g) / 20))
