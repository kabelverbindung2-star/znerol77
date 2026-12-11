"""Leitet Zielwerte aus den Vorbildern ab (falls vorhanden), sonst Standard-Annahmen; vergleicht ein Ergebnis damit.
Aufruf: python3 tools/vergleich.py <video|ordner>"""
import sys, os, glob, json, numpy as np
sys.path.insert(0, os.path.dirname(__file__))
from analyse import analyse
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
vids = sorted(sum([glob.glob(os.path.join(ROOT, "vorbilder", e)) for e in ("*.mp4", "*.mov", "*.webm", "*.mkv")], []))
if vids:
    refs = [analyse(v) for v in vids]
    ziel, quelle = {}, f"gemessen aus {len(vids)} Vorbild(ern)"
    for k in refs[0]["bild"]:
        lo = min(r["bild"][k]["p10"] for r in refs); hi = max(r["bild"][k]["p90"] for r in refs)
        ziel[k] = [lo, hi]
    for k in ("motivwechsel_abstand_s", "kamerabewegung_px_pro_frame_median", "harte_schnitte"):
        vals = [r["bewegung"][k] for r in refs]
        ziel[k] = [min(vals) * 0.7, max(vals) * 1.3]
else:
    ziel = json.load(open(os.path.join(ROOT, "tools", "zielwerte_standard.json")))
    quelle = "ANNAHME (keine Vorbilder in 'vorbilder/') – Standard-Zielwerte aus tools/zielwerte_standard.json"
    ziel = {k: v for k, v in ziel.items() if not k.startswith("_")}
res = analyse(sys.argv[1])
flat = {k: v["mittel"] for k, v in res["bild"].items()}
if "bewegung" in res: flat.update({k: v for k, v in res["bewegung"].items() if isinstance(v, (int, float))})
print(f"Zielwerte: {quelle}\n")
print(f"{'Messgröße':38s} {'Ist':>9s}   {'Ziel':>17s}  Status")
ok_all = True
for k, (lo, hi) in ziel.items():
    if k not in flat: continue
    v = flat[k]; ok = lo <= v <= hi; ok_all &= ok
    print(f"{k:38s} {v:9.3f}   [{lo:7.3f}, {hi:7.3f}]  {'OK' if ok else 'ABWEICHUNG'}")
for k, v in flat.items():
    if k not in ziel: print(f"{k:38s} {v:9.3f}   (nur Info)")
print("\nGESAMT:", "alle Zielwerte erfüllt" if ok_all else "Nachbesserung nötig")
