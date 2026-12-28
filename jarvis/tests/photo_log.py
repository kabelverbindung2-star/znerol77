"""Schreibt die Testfotos klein ins Protokoll, damit man sie auch ohne Download ansehen kann."""
import base64
import io
import pathlib
import tempfile

from PIL import Image

for folder in ("jarvis-fotos", "jarvis-overlay"):
    for file in sorted((pathlib.Path(tempfile.gettempdir()) / folder).glob("*.png"))[:8]:
        img, out = Image.open(file).convert("RGB"), io.BytesIO()
        img.thumbnail((1100, 1100))
        img.save(out, "JPEG", quality=70)
        print(f"FOTO {file.stem} {base64.b64encode(out.getvalue()).decode()}")
