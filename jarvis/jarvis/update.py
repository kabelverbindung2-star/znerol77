"""Holt neue Versionen von GitHub. Nur Stände, deren Windows-Test bestanden ist."""
import io
import json
import shutil
import tempfile
import urllib.request
import zipfile
from pathlib import Path

REPO = "kabelverbindung2-star/znerol77"
BRANCH = "claude/wonderful-franklin-zw36tq"
ROOT = Path(__file__).resolve().parent.parent
RUNS = (f"https://api.github.com/repos/{REPO}/actions/workflows/jarvis.yml/runs"
        f"?branch={BRANCH}&status=success&event=push&per_page=1")


def _get(url: str) -> bytes:
    request = urllib.request.Request(url, headers={"User-Agent": "Jarvis"})
    with urllib.request.urlopen(request, timeout=60) as r:
        return r.read(50_000_000)


def _read(name: str) -> str:
    path = ROOT / name
    return path.read_text().strip() if path.exists() else ""


def version() -> str:
    return _read("version.txt")[:7]


def possible() -> bool:
    return not (ROOT.parent / ".git").exists()  # nie in einem Entwickler-Ordner


def latest(get=_get) -> str:
    """Neueste getestete Version, oder "" wenn wir sie schon haben oder sie sich als kaputt erwiesen hat."""
    runs = json.loads(get(RUNS)).get("workflow_runs") or []
    if not runs or runs[0].get("conclusion") != "success" or runs[0]["head_repository"]["full_name"] != REPO:
        return ""
    sha = runs[0]["head_sha"]
    return "" if sha in (_read("version.txt"), _read("update-kaputt.txt")) else sha


def download(sha: str, get=_get):
    """Legt die neue Version bereit. start.pyw spielt sie beim nächsten Start ein."""
    archive = zipfile.ZipFile(io.BytesIO(get(f"https://codeload.github.com/{REPO}/zip/{sha}")))
    with tempfile.TemporaryDirectory(dir=ROOT, prefix="update-tmp-") as tmp:
        archive.extractall(tmp, [n for n in archive.namelist() if n.split("/")[1:2] == ["jarvis"]])
        folder = next(Path(tmp).iterdir()) / "jarvis"
        for file in folder.rglob("*.py*"):
            compile(file.read_bytes(), str(file), "exec")
        for needed in ("start.pyw", "requirements.txt", "jarvis/app.py"):
            if not (folder / needed).is_file():
                raise ValueError(f"Im Update fehlt {needed}")
        (folder / "version.txt").write_text(sha)
        target = ROOT / "update-neu"
        if target.exists():
            shutil.rmtree(target)
        shutil.move(folder, target)


def confirm():
    """Die neue Version läuft stabil: alte wegräumen."""
    shutil.rmtree(ROOT / "update-alt", ignore_errors=True)
