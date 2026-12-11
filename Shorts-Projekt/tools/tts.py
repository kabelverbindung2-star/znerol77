# Erzeugt Sprecherspur (Piper, Thorsten-Stimme CC0) + Timing-JSON
import json, subprocess, wave, sys, os
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
LS = float(sys.argv[1]) if len(sys.argv) > 1 else 0.85
script = json.load(open(f"{ROOT}/skript/skript.json"))
os.makedirs(f"{ROOT}/audio/saetze", exist_ok=True)
GAP = {"s2": 0.45, "s7": 0.35, "s9": 0.35, "s11": 0.35}  # Pause NACH Satz
t = 0.35
out = []
for s in script:
    wav = f"{ROOT}/audio/saetze/{s['id']}.wav"
    subprocess.run([sys.executable, "-m", "piper", "-m", f"{ROOT}/tools/tts/de-thorsten-low.onnx",
                    "--length-scale", str(LS), "--sentence-silence", "0.12", "-f", wav],
                   input=s["text"].encode(), check=True, stderr=subprocess.DEVNULL)
    with wave.open(wav) as w:
        d = w.getnframes() / w.getframerate()
    out.append({**s, "start": round(t, 3), "dur": round(d, 3)})
    t += d + GAP.get(s["id"], 0.18)
json.dump({"total": round(t + 0.9, 3), "lines": out}, open(f"{ROOT}/skript/timing.json", "w"), ensure_ascii=False, indent=1)
# Mischen: alle Sätze an ihre Startzeit, 48 kHz
inputs, filt = [], []
for i, s in enumerate(out):
    inputs += ["-i", f"{ROOT}/audio/saetze/{s['id']}.wav"]
    ms = int(s["start"] * 1000)
    filt.append(f"[{i}:a]aresample=48000,adelay={ms}|{ms}[a{i}]")
mix = "".join(f"[a{i}]" for i in range(len(out)))
filt.append(f"{mix}amix=inputs={len(out)}:normalize=0,highpass=f=70,equalizer=f=3500:t=q:w=1:g=3,acompressor=threshold=-18dB:ratio=3,loudnorm=I=-16:TP=-1.5[out]")
subprocess.run(["ffmpeg", "-y", "-loglevel", "error", *inputs, "-filter_complex", ";".join(filt), "-map", "[out]",
                "-ac", "2", "-ar", "48000", f"{ROOT}/audio/stimme.wav"], check=True)
print("Gesamtlänge:", round(t + 0.9, 2), "s")
for s in out: print(s["id"], s["start"], s["dur"])
