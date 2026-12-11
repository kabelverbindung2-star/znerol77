"""Messbare Stil-Analyse für Videos oder Standbild-Ordner.
Aufruf: python3 tools/analyse.py <video.mp4|ordner> [--json out.json]
Misst je Bild: Helligkeit, Kontrast, Sättigung, Farbigkeit, Warm/Kalt (Lichter vs. Schatten), Umrisslinien-Dichte,
Schärfe Mitte vs. Rand (Tiefenschärfe-Indikator); bei Videos zusätzlich Schnitte, Einstellungslänge und Kamerabewegung."""
import sys, os, json, glob, subprocess, numpy as np

W, H = 270, 480

def frames_from_video(path, fps=10):
    cmd = ["ffmpeg", "-loglevel", "error", "-i", path, "-vf", f"fps={fps},scale={W}:{H}:force_original_aspect_ratio=increase,crop={W}:{H}", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"]
    raw = subprocess.run(cmd, capture_output=True, check=True).stdout
    return np.frombuffer(raw, np.uint8).reshape(-1, H, W, 3).astype(np.float32), fps

def frames_from_dir(path):
    fs = sorted(glob.glob(os.path.join(path, "*.png")) + glob.glob(os.path.join(path, "*.jpg")))
    out = []
    for f in fs:
        raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", f, "-vf", f"scale={W}:{H}", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"], capture_output=True, check=True).stdout
        out.append(np.frombuffer(raw, np.uint8).reshape(H, W, 3).astype(np.float32))
    return np.stack(out), None

def luma(f): return 0.299 * f[..., 0] + 0.587 * f[..., 1] + 0.114 * f[..., 2]

def sobel(y):
    gx = np.zeros_like(y); gy = np.zeros_like(y)
    gx[1:-1, 1:-1] = (y[:-2, 2:] + 2 * y[1:-1, 2:] + y[2:, 2:]) - (y[:-2, :-2] + 2 * y[1:-1, :-2] + y[2:, :-2])
    gy[1:-1, 1:-1] = (y[2:, :-2] + 2 * y[2:, 1:-1] + y[2:, 2:]) - (y[:-2, :-2] + 2 * y[:-2, 1:-1] + y[:-2, 2:])
    return np.hypot(gx, gy)

def lap_var(y):
    l = y[1:-1, 1:-1] * -4 + y[:-2, 1:-1] + y[2:, 1:-1] + y[1:-1, :-2] + y[1:-1, 2:]
    return float(l.var())

def frame_metrics(f):
    y = luma(f)
    mx = f.max(-1); mn = f.min(-1)
    sat = np.where(mx > 0, (mx - mn) / np.maximum(mx, 1e-6), 0)
    rg = f[..., 0] - f[..., 1]; yb = 0.5 * (f[..., 0] + f[..., 1]) - f[..., 2]
    colorful = float(np.sqrt(rg.std() ** 2 + yb.std() ** 2) + 0.3 * np.sqrt(rg.mean() ** 2 + yb.mean() ** 2))
    hi = y >= np.percentile(y, 80); lo = y <= np.percentile(y, 20)
    warm = lambda m: float((f[..., 0][m] - f[..., 2][m]).mean())
    e = sobel(y)
    dark_edge = float(((y < 45) & (e > 120)).mean())
    hh, ww = y.shape
    c = y[hh // 3: 2 * hh // 3, ww // 4: 3 * ww // 4]
    border = np.concatenate([y[: hh // 6].ravel(), y[-hh // 6:].ravel()])
    sh_c = lap_var(c); sh_b = lap_var(y[: hh // 6]) + 1e-6
    return dict(helligkeit=float(y.mean()), kontrast=float(y.std()), saettigung=float(sat.mean()), farbigkeit=colorful,
                lichter_warm=warm(hi), schatten_warm=warm(lo), warm_kalt_spreizung=warm(hi) - warm(lo),
                umriss_dichte=dark_edge, schaerfe_mitte_zu_rand=float(sh_c / sh_b))

def phase_shift(a, b):
    A = np.fft.fft2(a - a.mean()); B = np.fft.fft2(b - b.mean())
    R = A * np.conj(B); R /= np.abs(R) + 1e-9
    r = np.fft.ifft2(R).real
    dy, dx = np.unravel_index(np.argmax(r), r.shape)
    if dy > r.shape[0] // 2: dy -= r.shape[0]
    if dx > r.shape[1] // 2: dx -= r.shape[1]
    return float(np.hypot(dx, dy))

def hist(f):
    h = [np.histogram(f[..., c], bins=16, range=(0, 256))[0] for c in range(3)]
    h = np.concatenate(h).astype(np.float64); return h / h.sum()

def video_metrics(F, fps):
    Y = np.stack([luma(f) for f in F])
    diffs, cuts = [], []
    for i in range(1, len(F)):
        diffs.append(float(np.abs(Y[i] - Y[i - 1]).mean()))
        h0, h1 = hist(F[i - 1]), hist(F[i])
        chi = 0.5 * np.sum((h0 - h1) ** 2 / (h0 + h1 + 1e-9))
        if chi > 0.25 and diffs[-1] > 25: cuts.append(round(i / fps, 2))
    # Kamerabewegung: globale Verschiebung über 0,3 s im oberen Bilddrittel (Hintergrund), umgerechnet auf px pro 30-fps-Frame
    # bei 270 px Breite. Nicht die Bildmitte: Dort hält eine Kamera, die um ihr Motiv kreist, das Motiv absichtlich ruhig.
    k = max(1, int(round(0.3 * fps)))
    c = slice(0, H // 3)
    shifts = [phase_shift(Y[i - k][c], Y[i][c]) / (k * 30 / fps) for i in range(k, len(F))]
    # Motivwechsel: Inhaltsänderung zwischen Bildern im Abstand 1 s; lokale Maxima über Schwelle
    s = int(fps)
    d1 = np.array([np.abs(Y[i] - Y[i - s]).mean() for i in range(s, len(F))])
    thr = max(18.0, np.percentile(d1, 60))
    peaks = [i for i in range(1, len(d1) - 1) if d1[i] >= thr and d1[i] >= d1[i - 1] and d1[i] >= d1[i + 1]]
    merged = []
    for p in peaks:
        if not merged or p - merged[-1] > fps * 0.8: merged.append(p)
    wechsel = [round((p + s) / fps, 2) for p in merged]
    dur = len(F) / fps
    gaps = np.diff([0] + wechsel + [dur])
    return dict(dauer_s=dur, harte_schnitte=len(cuts), schnitt_zeiten=cuts, motivwechsel=len(wechsel), motivwechsel_zeiten=wechsel,
                motivwechsel_abstand_s=float(gaps.mean()),
                kamerabewegung_px_pro_frame_median=float(np.median(shifts)), kamerabewegung_px_pro_frame_p95=float(np.percentile(shifts, 95)),
                bilddifferenz_median=float(np.median(diffs)), bilddifferenz_p95=float(np.percentile(diffs, 95)),
                anteil_statisch=float(np.mean(np.array(diffs) < 1.0)))

def summarize(rows):
    keys = rows[0].keys()
    return {k: dict(mittel=float(np.mean([r[k] for r in rows])), p10=float(np.percentile([r[k] for r in rows], 10)), p90=float(np.percentile([r[k] for r in rows], 90))) for k in keys}

def analyse(path):
    if os.path.isdir(path):
        F, fps = frames_from_dir(path)
    else:
        F, fps = frames_from_video(path)
    rows = [frame_metrics(f) for f in F[:: max(1, len(F) // 120)]]
    out = dict(quelle=path, bilder=len(F), bild=summarize(rows))
    if fps: out["bewegung"] = video_metrics(F, fps)
    return out

if __name__ == "__main__":
    res = analyse(sys.argv[1])
    if "--json" in sys.argv: json.dump(res, open(sys.argv[sys.argv.index("--json") + 1], "w"), indent=1, ensure_ascii=False)
    print(json.dumps(res, indent=1, ensure_ascii=False))
