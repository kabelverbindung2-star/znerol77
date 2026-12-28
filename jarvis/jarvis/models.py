"""Lädt die Sprachmodelle (einmalig, ca. 560 MB) und prüft ihre Prüfsumme."""
import hashlib
import os
import shutil
import tarfile
import tempfile
import urllib.request
from pathlib import Path

from .config import data_dir

BASE = "https://github.com/k2-fsa/sherpa-onnx/releases/download"
STT = "sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8"
TTS = "vits-piper-de_DE-thorsten-medium"
FILES = [
    ("asr-models/silero_vad.onnx", "silero_vad.onnx",
     "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6"),
    (f"tts-models/{TTS}.tar.bz2", TTS,
     "50487d9c95fdf2191f31d2588569381063ba1591dcd4c7d4bdd30f12b2191714"),
    (f"asr-models/{STT}.tar.bz2", STT,
     "45894326b0394a80b928be7f80dad937e94275acd0ebbd8de356c95f4d539f9d"),
]


def model_dir() -> Path:
    override = os.environ.get("JARVIS_MODELS")
    path = Path(override) if override else data_dir() / "modelle"
    path.mkdir(parents=True, exist_ok=True)
    return path


def ensure(progress=lambda name, percent: None) -> Path:
    root = model_dir()
    for url, name, sha in FILES:
        if (root / name).exists():
            continue
        print(f"Lade {name} ...", flush=True)
        with tempfile.TemporaryDirectory(dir=root) as tmp:
            file = Path(tmp) / "download"
            digest = hashlib.sha256()
            with urllib.request.urlopen(f"{BASE}/{url}", timeout=60) as src, open(file, "wb") as dst:
                size, done, shown = int(src.headers.get("Content-Length") or 0), 0, -1
                while chunk := src.read(1 << 20):
                    digest.update(chunk)
                    dst.write(chunk)
                    done += len(chunk)
                    if size and done * 100 // size != shown:
                        shown = done * 100 // size
                        progress("Spracherkennung" if url.startswith("asr") else "Stimme", shown)
            if digest.hexdigest() != sha:
                raise RuntimeError(f"Prüfsumme von {name} stimmt nicht, Download verworfen.")
            if url.endswith(".tar.bz2"):
                with tarfile.open(file) as tar:
                    tar.extractall(tmp, filter="data")
                file = Path(tmp) / name
            # Erst ganz am Ende umbenennen: ein abgebrochener Download zählt nie als fertig.
            shutil.move(file, root / name)
    return root


if __name__ == "__main__":
    ensure()
    print("Sprachmodelle sind da.")
