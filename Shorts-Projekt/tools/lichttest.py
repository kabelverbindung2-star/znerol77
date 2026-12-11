"""Misst Lichtfarbe aus Grau-Test-Bildern: belichtete vs. verschattete Flächen (ohne Himmel = oberes Bilddrittel mit hoher Helligkeit ausgeschlossen)."""
import sys, glob, subprocess, numpy as np
rows = []
for f in sorted(glob.glob(sys.argv[1] + "/*.png")):
    raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", f, "-vf", "scale=270:480", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"], capture_output=True).stdout
    a = np.frombuffer(raw, np.uint8).reshape(480, 270, 3).astype(float)
    y = a @ [0.299, 0.587, 0.114]
    obj = (y > 25)  # Umrisslinien raus
    lit = obj & (y >= np.percentile(y[obj], 75)); sh = obj & (y <= np.percentile(y[obj], 25))
    rb = lambda m: float((a[..., 0][m] - a[..., 2][m]).mean())
    rows.append((rb(lit), rb(sh)))
    print(f.split('/')[-1], f"Licht R-B={rows[-1][0]:+6.1f}  Schatten R-B={rows[-1][1]:+6.1f}")
r = np.array(rows)
print(f"MITTEL  Licht R-B={r[:,0].mean():+.1f} (Ziel > +12, warm)   Schatten R-B={r[:,1].mean():+.1f} (Ziel < -5, kühl)")
