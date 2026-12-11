# Selbst synthetisierte Musik + Geräusche (kein fremdes Material -> keine Urheberrechtsfragen) und Endmischung
import json, os, subprocess, numpy as np, soundfile as sf
from scipy.signal import butter, sosfilt
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SR = 48000
tm = json.load(open(f"{ROOT}/skript/timing.json"))
L = {l["id"]: l for l in tm["lines"]}
TOTAL = tm["total"]
T = dict(vogel=L["s2"]["start"], feld=L["s3"]["start"], bauern=L["s4"]["start"], truck=L["s5"]["start"], jagd=L["s6"]["start"],
         jam=L["s7"]["start"], panzer=L["s8"]["start"], bilanz=L["s9"]["start"], twist=L["s10"]["start"], unddann=L["s10"]["start"] + 1.0,
         praemie=L["s11"]["start"], ende=L["s12"]["start"], end=TOTAL)
N = int(TOTAL * SR) + SR
rng = np.random.default_rng(1)

def bp(x, lo, hi, order=2):
    return sosfilt(butter(order, [lo, hi], btype="band", fs=SR, output="sos"), x)
def lp(x, f, order=2):
    return sosfilt(butter(order, f, btype="low", fs=SR, output="sos"), x)
def hp(x, f, order=2):
    return sosfilt(butter(order, f, btype="high", fs=SR, output="sos"), x)
def mtof(m):
    return 440 * 2 ** ((m - 69) / 12)
def add(buf, x, t, g=1.0):
    i = int(t * SR)
    if i >= len(buf): return
    x = x[: len(buf) - i]
    buf[i:i + len(x)] += x * g

def pluck(f, dur, bright=0.5):
    n = int(dur * SR); p = max(2, int(SR / f))
    buf = rng.uniform(-1, 1, p); out = np.zeros(n)
    for i in range(n):
        out[i] = buf[i % p]
        buf[i % p] = 0.5 * (buf[i % p] + buf[(i + 1) % p]) * (0.993 + 0.006 * bright)
    return out * np.exp(-np.linspace(0, 3, n))
def tuba(f, dur):
    t = np.arange(int(dur * SR)) / SR
    saw = 2 * ((t * f) % 1) - 1
    env = np.minimum(1, t / 0.02) * np.exp(-t * 3.5)
    return lp(saw, 600) * env
def kick():
    t = np.arange(int(0.25 * SR)) / SR
    return np.sin(2 * np.pi * (50 + 120 * np.exp(-t * 30)) * t) * np.exp(-t * 14)
def snare(g=1.0, d=0.15):
    t = np.arange(int(d * SR)) / SR
    return (bp(rng.uniform(-1, 1, len(t)), 1500, 7000) * 0.8 + np.sin(2 * np.pi * 190 * t) * 0.3) * np.exp(-t * 28) * g

# ---------- Musik: verschmitzter Marsch, 112 BPM, C-Dur ----------
BPM = 112; B = 60 / BPM
music = np.zeros(N)
chords = [[48, 52, 55], [43, 47, 50], [48, 52, 55], [43, 47, 53], [41, 45, 48], [48, 52, 55], [43, 47, 50], [48, 52, 55]]
mel = [(0, 72, .5), (.5, 74, .5), (1, 76, 1), (2, 79, .5), (2.5, 76, .5), (3, 74, 1),
       (4, 71, .5), (4.5, 72, .5), (5, 74, 1), (6, 77, .5), (6.5, 76, .5), (7, 74, 1),
       (8, 72, .5), (8.5, 74, .5), (9, 76, .5), (9.5, 77, .5), (10, 79, 1), (11, 81, .75), (11.75, 79, .25),
       (12, 77, .5), (12.5, 76, .5), (13, 74, .5), (13.5, 71, .5), (14, 72, 1.5)]
bars = int(TOTAL / (4 * B)) + 2
for bar in range(bars):
    t0 = bar * 4 * B
    ch = chords[bar % 8]
    for beat in range(4):
        tb = t0 + beat * B
        if beat in (0, 2): add(music, tuba(mtof(ch[0] - 12 + (7 if beat == 2 else 0)), B * 0.9), tb, 0.55); add(music, kick(), tb, 0.5)
        else:
            for n_ in ch: add(music, pluck(mtof(n_ + 12), 0.3, 0.2), tb, 0.10)
            add(music, snare(0.35), tb)
        if beat == 3 and bar % 2 == 1:
            for k in range(4): add(music, snare(0.12, 0.06), tb + B * 0.5 + k * B / 8)
    for (o, m, d) in mel:
        if int(o // 4) == bar % 4:
            add(music, pluck(mtof(m), d * B + 0.2, 0.8), t0 + (o % 4) * B, 0.32)
# Pause in der Musik bei der Ladehemmung, Wiedereinstieg leiser
gate = np.ones(N); i0, i1 = int(T["jam"] * SR), int((T["jam"] + 1.0) * SR)
gate[i0:i1] = 0.0; gate[i1:i1 + SR // 2] = np.linspace(0, 1, SR // 2)
music *= gate
music = hp(music, 60)

# ---------- Geräusche ----------
sfx = np.zeros(N)
def whoosh(d=0.6):
    n = int(d * SR); t = np.arange(n) / SR
    x = rng.uniform(-1, 1, n); out = np.zeros(n)
    for k in range(8):
        a, b = k * n // 8, (k + 1) * n // 8
        fc = 300 + 2500 * np.sin(np.pi * (a / n))
        out[a:b] = bp(x, fc * 0.6, fc * 1.6)[a:b]
    return out * np.sin(np.pi * t / d) ** 2
def pop():
    t = np.arange(int(0.12 * SR)) / SR
    return np.sin(2 * np.pi * (300 + 900 * t / 0.12) * t) * np.exp(-t * 35)
def gunshot():
    t = np.arange(int(0.09 * SR)) / SR
    return (lp(rng.uniform(-1, 1, len(t)), 3000) + np.sin(2 * np.pi * 80 * t)) * np.exp(-t * 55)
def clank():
    t = np.arange(int(0.6 * SR)) / SR
    return sum(np.sin(2 * np.pi * f * t) * np.exp(-t * k) for f, k in [(523, 9), (1187, 12), (1740, 16), (2711, 20)]) * 0.3 + rng.uniform(-1, 1, len(t)) * np.exp(-t * 80) * 0.5
def ping():
    t = np.arange(int(0.35 * SR)) / SR
    f = 2400 + 900 * np.exp(-t * 10)
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t * 11)
def boing():
    t = np.arange(int(0.5 * SR)) / SR
    f = 180 + 120 * np.sin(2 * np.pi * 9 * t) * np.exp(-t * 4)
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t * 5)
def ding():
    t = np.arange(int(1.0 * SR)) / SR
    return (np.sin(2 * np.pi * 1568 * t) + 0.5 * np.sin(2 * np.pi * 3136 * t) + 0.3 * np.sin(2 * np.pi * 2093 * t)) * np.exp(-t * 4) * 0.5
def engine(d):
    t = np.arange(int(d * SR)) / SR
    x = np.sign(np.sin(2 * np.pi * (38 + 6 * np.sin(t * 3)) * t)) * 0.5 + rng.uniform(-1, 1, len(t)) * 0.3
    return lp(x, 400) * np.minimum(1, t / 0.5) * np.minimum(1, (d - t) / 0.8)
def gulp():
    t = np.arange(int(0.25 * SR)) / SR
    return np.sin(2 * np.pi * np.cumsum(500 - 1400 * t) / SR) * np.exp(-((t - 0.08) / 0.05) ** 2)

for k in ["feld", "bauern", "truck", "jagd", "panzer", "bilanz", "twist", "praemie", "ende"]:
    add(sfx, whoosh(0.7), T[k] - 0.35, 0.22)
add(sfx, boing(), T["vogel"] + 0.05, 0.35)
for t_ in [0.6, T["feld"] + 0.4, T["truck"] + 2.0, T["bilanz"] + 1.6, T["praemie"] + 1.6, T["end"] - 1.6]: add(sfx, pop(), t_, 0.35)
add(sfx, hp(engine(4.0), 120), T["truck"] - 0.5, 0.12)
add(sfx, hp(engine(3.5), 120), T["twist"] + 0.1, 0.1)
tt = T["jagd"] + 0.05
while tt < T["jam"]:
    add(sfx, gunshot(), tt, 0.28 if int(tt * 10) % 7 else 0.18); tt += 0.085 + 0.02 * np.sin(tt * 9)
add(sfx, clank(), T["jam"] + 0.02, 0.55)
add(sfx, whoosh(0.4), T["jam"] + 0.1, 0.15)
for k in range(4): add(sfx, ping(), T["panzer"] + 0.6 + k * 0.72, 0.18)
add(sfx, ding(), T["praemie"] + 1.6, 0.4)
add(sfx, gulp(), T["ende"] + 1.2, 0.5)

def save(x, name):
    x = x / (np.max(np.abs(x)) + 1e-9) * 0.9
    sf.write(f"{ROOT}/audio/{name}", np.stack([x, x], 1).astype(np.float32), SR)
save(music, "musik.wav"); save(sfx, "sfx.wav")
# Endmischung: Musik per Sidechain unter die Stimme geduckt, -14 LUFS (Shorts-Norm)
subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", f"{ROOT}/audio/stimme.wav", "-i", f"{ROOT}/audio/musik.wav", "-i", f"{ROOT}/audio/sfx.wav",
  "-filter_complex",
  "[0:a]asplit=3[v][sc][sc2];[1:a]volume=0.42[m];[m][sc]sidechaincompress=threshold=0.02:ratio=10:attack=15:release=350[md];"
  "[2:a]volume=0.55[s];[s][sc2]sidechaincompress=threshold=0.03:ratio=4:attack=10:release=250[sd];[v][md][sd]amix=inputs=3:normalize=0,loudnorm=I=-14:TP=-1.5:LRA=11[out]",
  "-map", "[out]", "-ar", "48000", "-ac", "2", "-t", str(TOTAL), f"{ROOT}/public/mix.wav"], check=True)
print("ok", TOTAL)
