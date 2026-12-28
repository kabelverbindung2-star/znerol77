"""Eigener Zeiger von Jarvis: zeigt über allen Fenstern, auf welchem Bildschirm und wo er gerade arbeitet.

Scene rechnet aus, was wann wo zu sehen ist, und läuft überall. Nur _Stage fasst Windows an.
Alle Koordinaten sind echte Pixel des gesamten Desktops, auch negative.
"""
import ctypes
import math
import queue
import sys
import threading
import time
import unicodedata
from collections import OrderedDict, deque
from functools import lru_cache
from typing import NamedTuple

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

WINDOWS = sys.platform == "win32"
CYAN, MINT, ICE, INK, WARM = (47, 184, 230), (70, 230, 168), (226, 250, 255), (6, 15, 26), (255, 158, 74)
ARROW = ((0, 0), (31, 11.5), (16.5, 16.5), (11.5, 31))  # Spitze liegt genau auf dem Zielpunkt
MIDDLE = 14.5  # Mitte des Pfeils, um sie dreht sich der Ring
ZOOM = 1.25  # Zeiger etwas größer als der von Windows, sonst sucht man ihn auf großen Bildschirmen
ARC_FRAMES, RIPPLE_FRAMES, DOT_FRAMES, TAIL = 36, 26, 18, 84
FADE_IN, FADE_OUT, SWAP, RIPPLE, MARK, SCAN, LABEL = 0.22, 0.35, 0.42, 0.55, 1.1, 0.85, 2.6
NOTES = {"hoert": "Ich höre zu", "denkt": "Ich denke nach", "fertig": "Erledigt",
         "fehler": "Das hat nicht geklappt", "verstanden": "", "info": ""}  # Art und Text, falls keiner kommt
ICON_FRAMES, MORPH, NOTE_OUT = 30, 0.6, 0.28
FORGOTTEN = 180  # Sekunden ohne Befehl: verschwindet von selbst, falls jemand end() vergisst
LAYERS = ["scan", "scan_tag"] + [f"frame{n}{part}" for n in "ab" for part in ("0", "1", "2", "3", "_tag")] + [
    "mark0", "mark1", "mark2", "mark3", "trail", "ripple", "mark_tag", "label", "pointer", "note", "note_text", "note_icon"]  # unten nach oben


# ---------- Text, Bildschirme, Bewegung ----------
def clean(text, limit=48) -> str:
    """Eine kurze, harmlose Zeile: Text kommt aus fremden Programmen."""
    raw = unicodedata.normalize("NFC", str(text or "")[:2000])
    kept = []
    for char in raw:
        kind = unicodedata.category(char)
        if char.isspace() or kind == "Cc":
            kept.append(" ")
        elif kind[0] != "C" and kind not in ("Mn", "Me") and ord(char) < 0x10000:
            kept.append(char)  # Emojis fehlen in der Schrift, Steuerzeichen könnten die Leserichtung drehen
    line = " ".join("".join(kept).split())
    return line if len(line) <= limit else line[:limit - 1].rstrip() + "…"


def numbered(screens: list[dict]) -> list[dict]:
    """Nummern wie man sie erwartet: von links nach rechts, dann von oben nach unten."""
    ordered = sorted(screens, key=lambda m: (m["left"], m["top"]))
    return [{**m, "index": i} for i, m in enumerate(ordered, 1)]


def nearest(screens: list[dict], x, y) -> dict:
    """Bildschirm an dieser Stelle, sonst der nächstgelegene."""
    def away(m):
        dx = max(m["left"] - x, 0, x - (m["left"] + m["width"] - 1))
        dy = max(m["top"] - y, 0, y - (m["top"] + m["height"] - 1))
        return dx * dx + dy * dy
    return min(screens, key=away) if screens else {}


def ease(t: float) -> float:
    """Zügig los, weich ankommen."""
    t = min(1.0, max(0.0, t)) ** 0.82
    return t * t * t * (t * (t * 6 - 15) + 10)


def spring(t: float) -> float:
    """Federt kurz über das Ziel hinaus. t in Sekunden, nach MORPH ruhig."""
    return 1 - math.exp(-11 * t) * (math.cos(13 * t) + 11 / 13 * math.sin(13 * t)) if 0 < t < MORPH else float(t > 0)


def duration(distance: float, scale=1.0) -> float:
    return min(0.6, 0.25 + 0.35 * math.sqrt(max(0.0, distance) / scale / 1800))


class Path:
    """Leicht gebogener Weg. Der Bogen geht nach oben, wie bei einer Hand."""
    def __init__(self, start, end, scale=1.0):
        (x0, y0), (x1, y1) = start, end
        self.start, self.end = start, end
        self.length = math.hypot(x1 - x0, y1 - y0)
        self.seconds = duration(self.length, scale) if self.length >= 1 else 0.0
        bend = min(self.length * 0.16, 130 * scale) / (self.length or 1)
        side = 1 if x1 >= x0 else -1
        self.mid = (x0 + x1) / 2 + (y1 - y0) * bend * side, (y0 + y1) / 2 - (x1 - x0) * bend * side

    def at(self, seconds: float) -> tuple[float, float]:
        if seconds >= self.seconds:
            return self.end
        t = ease(seconds / self.seconds)
        a, b, c = (1 - t) ** 2, 2 * t * (1 - t), t * t
        return tuple(a * p + b * q + c * r for p, q, r in zip(self.start, self.mid, self.end))


# ---------- Zeichnen ----------
class Sprite:
    """Fertiges Bild mit vormultipliziertem Alpha (BGRA). Einzelbilder einer Animation liegen untereinander."""
    def __init__(self, frames, live=False):
        self.pixels = np.concatenate(frames) if len(frames) > 1 else frames[0]
        self.height, self.width = frames[0].shape[:2]
        self.live, self.native = live, None


class Draw(NamedTuple):
    sprite: Sprite
    sx: int
    sy: int
    w: int
    h: int
    x: int
    y: int
    alpha: int


def _blank(w, h):
    return np.zeros((int(h), int(w), 4), np.float32)


def _over(base, color, alpha):
    """Legt eine Farbe (oder ein Farbfeld) mit Deckkraft 0-1 über das Bild."""
    alpha = np.clip(alpha, 0, 1).astype(np.float32)[..., None]
    base *= 1 - alpha
    base[..., :3] += np.asarray(color, np.float32) * alpha
    base[..., 3:] += 255 * alpha
    return base


def _done(img):
    return np.ascontiguousarray(np.clip(img[..., [2, 1, 0, 3]] + 0.5, 0, 255).astype(np.uint8))


def _blend(t, first=CYAN, second=MINT):
    t = np.clip(t, 0, 1)[..., None]
    return np.asarray(first, np.float32) * (1 - t) + np.asarray(second, np.float32) * t


def _mask(w, h, points, blur=0.0, grow=1.0):
    big = Image.new("L", (w * 4, h * 4))
    draw = ImageDraw.Draw(big)
    draw.polygon([(x * 4, y * 4) for x, y in points], fill=255)
    if grow > 1:
        draw.line([(x * 4, y * 4) for x, y in (*points, *points[:2])], fill=255, width=round(grow * 4), joint="curve")
    small = big.resize((w, h), Image.LANCZOS)
    return np.asarray(small.filter(ImageFilter.GaussianBlur(blur)) if blur else small, np.float32) / 255


def pointer_hot(s: float) -> int:
    return round(34 * s)


def pointer(s: float, pressed=False) -> Sprite:
    """Kristallpfeil mit Schein und Ring, der sich dreht. Zielpunkt: pointer_hot() von links und oben."""
    size, hot, k = round(97 * s), pointer_hot(s), s * (0.86 if pressed else 1)
    pts = [(hot + x * k, hot + y * k) for x, y in ARROW]
    tip, right, notch, low = pts
    keel = tuple(hot + 9.5 * k for _ in "xy")
    grow = 1.7 if pressed else 1.0
    base = _over(_blank(size, size), INK, _mask(size, size, [(x + s, y + 2 * s) for x, y in pts], 3.2 * s) * 0.6)
    _over(base, CYAN, _mask(size, size, pts, 8 * s, 6 * s) * 0.75 * grow)
    _over(base, MINT, _mask(size, size, pts, 3 * s, 2 * s) * 0.5 * grow)
    body = _over(_blank(size, size), INK, _mask(size, size, pts, 0, 4.4 * k) * 0.92)
    _over(body, ICE, _mask(size, size, pts, 0, 1.8 * k))
    for facet, color in (((tip, right, keel), (150, 236, 255)), ((right, notch, keel), (34, 150, 212)),
                         ((tip, keel, low), (58, 205, 214)), ((keel, notch, low), (44, 196, 146))):
        _over(body, color, _mask(size, size, facet, 0, 0.6 * k))
    _over(body, ICE, _mask(size, size, (tip, keel, tip), 0, 1.1 * k) * 0.9)
    yy, xx = np.mgrid[:size, :size].astype(np.float32) + 0.5 - hot - MIDDLE * s
    away, angle = np.hypot(xx, yy) - 27.5 * s, np.degrees(np.arctan2(yy, xx))
    line, shade = np.clip(1.4 * s + 0.5 - abs(away), 0, 1), np.exp(-(away / (3 * s)) ** 2)
    frames = []
    for i in range(1 if pressed else ARC_FRAMES):
        behind = (i * 180 / ARC_FRAMES - angle) % 180  # zwei gegenüberliegende Bögen: Bild wiederholt sich nach 180°
        tail = np.clip(1 - behind / 118, 0, 1) ** 1.3 * np.clip((180 - behind) / 3, 0, 1)
        frame = _over(base.copy(), INK, shade * tail * 0.55)
        _over(frame, _blend(behind / 90), line * tail)
        lead = math.radians(i * 180 / ARC_FRAMES)
        for turn in (1, -1):  # Lichtpunkt am Kopf jedes Bogens
            spot = np.hypot(xx - turn * 27.5 * s * math.cos(lead), yy - turn * 27.5 * s * math.sin(lead))
            _over(frame, INK, np.exp(-(spot / (4.2 * s)) ** 2) * 0.55)
            _over(frame, ICE, np.clip(2.1 * s + 0.5 - spot, 0, 1))
        keep = 1 - body[..., 3:] / 255
        frames.append(_done(frame * keep + body))
    return Sprite(frames)


def ripple(s: float) -> Sprite:
    size = round(132 * s)
    yy, xx = np.mgrid[:size, :size].astype(np.float32) + 0.5 - size / 2
    r, frames = np.hypot(xx, yy), []
    for i in range(RIPPLE_FRAMES):
        t, img = i / (RIPPLE_FRAMES - 1), _blank(size, size)
        flash = max(0.0, 1 - t * 2.6)
        _over(img, ICE, np.exp(-(r / (15 * s)) ** 2) * flash * 0.9)
        for delay, reach, color in ((0, 56, CYAN), (0.2, 38, MINT)):
            u = (t - delay) / (1 - delay)
            if u > 0:
                away = r - (6 + (reach - 6) * (1 - (1 - u) ** 3)) * s
                fade, width = (1 - u) ** 1.2, (0.7 + 2.1 * (1 - u)) * s
                _over(img, INK, np.exp(-(away / (width + 2.2 * s)) ** 2) * fade * 0.35)
                _over(img, color, np.exp(-(away / (5 * s)) ** 2) * fade * 0.45)
                _over(img, color, np.clip(width + 0.5 - abs(away), 0, 1) * fade)
        frames.append(_done(img))
    return Sprite(frames)


def stamps(s: float) -> list:
    """Lichtpunkte des Schweifs, vom Zeiger weg immer kleiner und blasser."""
    made = []
    for i in range(TAIL):
        t = i / TAIL
        radius = (7.5 * (1 - t) ** 0.8 + 2.4) * s
        half = math.ceil(radius * 2)
        yy, xx = np.mgrid[-half:half + 1, -half:half + 1].astype(np.float32)
        r = np.hypot(xx, yy)
        img = _over(_blank(2 * half + 1, 2 * half + 1), _blend(np.full(r.shape, t * 1.3)),
                    np.exp(-(r / radius) ** 2 * 1.5) * 0.72 * (1 - t) ** 1.1)
        _over(img, ICE, np.exp(-(r / (radius * 0.36)) ** 2) * 0.55 * (1 - t) ** 2)
        made.append(_done(img))
    return made


def strips(w: int, h: int, s: float, screen: bool) -> list:
    """Leuchtender Rahmen als vier schmale Streifen (Bild, x, y): oben, unten, links, rechts."""
    pad = 0 if screen else round(13 * s)  # beim Element liegt der Schein auch außen
    w, h = w + 2 * pad, h + 2 * pad
    thick = min(round((22 if screen else 26) * s), h // 2, w // 2)
    radius, edge = (9 if screen else 7) * s, (0 if screen else pad - 4 * s)

    def part(x0, y0, x1, y1):
        xx = np.arange(x0, x1, dtype=np.float32)[None] + 0.5
        yy = np.arange(y0, y1, dtype=np.float32)[:, None] + 0.5
        qx = abs(xx - w / 2) - (w / 2 - edge - radius)
        qy = abs(yy - h / 2) - (h / 2 - edge - radius)
        d = np.hypot(np.maximum(qx, 0), np.maximum(qy, 0)) + np.minimum(np.maximum(qx, qy), 0) - radius
        colors, img = _blend((xx + yy) / (w + h)), _blank(x1 - x0, y1 - y0)
        if screen:
            d += 1.4 * s
            _over(img, colors, np.exp(-abs(d) / (6.5 * s)) * np.clip((thick + d) / (6 * s), 0, 1) * 0.62)
            _over(img, colors, np.where(d > 0, 1, np.clip(1.5 * s + 0.5 + d, 0, 1)))
        else:
            _over(img, INK, np.exp(-(d / (3.2 * s)) ** 2) * 0.5)
            _over(img, colors, np.exp(-abs(d) / (3.4 * s)) * np.clip((9 * s - abs(d)) / (4 * s), 0, 1) * 0.7)
            _over(img, colors, np.clip(1.4 * s + 0.5 - abs(d), 0, 1))
            _over(img, ICE, np.clip(0.4 * s + 0.4 - abs(d), 0, 1) * 0.7)
        return Sprite([_done(img)]), x0 - pad, y0 - pad
    return [part(0, 0, w, thick), part(0, h - thick, w, h),
            part(0, thick, thick, h - thick), part(w - thick, thick, w, h - thick)]


def scan(width: int, s: float) -> Sprite:
    """Lichtband mit heller Kante unten."""
    h = round(130 * s)
    y = np.arange(h, dtype=np.float32)[:, None] + 0.5
    x = (np.arange(width, dtype=np.float32)[None] + 0.5) / width
    side = np.clip(np.minimum(x, 1 - x) * 9, 0, 1)
    img, line, colors = _blank(width, h), h - 7 * s, _blend(np.broadcast_to(x, (h, width)))
    _over(img, colors, np.where(y < line, np.clip(y / line, 0, 1) ** 2.4, 0) * 0.3 * side)
    _over(img, colors, np.exp(-((y - line) / (3 * s)) ** 2) * 0.6 * side)
    _over(img, ICE, np.clip(0.7 * s + 0.5 - abs(y - line), 0, 1) * 0.9 * side)
    return Sprite([_done(img)])


@lru_cache(32)
def _font(size: int, bold: bool, asian: bool):
    names = ["msyh.ttc", "YuGothM.ttc", "malgun.ttf"] if asian else []
    names += (["seguisb.ttf", "segoeuib.ttf", "Inter-SemiBold.otf", "arialbd.ttf", "DejaVuSans-Bold.ttf"] if bold else
              ["segoeui.ttf", "Inter-Regular.otf", "arial.ttf", "DejaVuSans.ttf"])
    for name in names:
        try:
            return ImageFont.truetype(name, size)
        except OSError:
            continue
    return ImageFont.load_default(size)


def _fit(text: str, font, width: float) -> str:
    if font.getlength(text) <= width:
        return text
    while text and font.getlength(text + "…") > width:
        text = text[:-1]
    return text.rstrip() + "…"


PILL_PAD = 9  # Platz für den Schatten um die Pille


def pill(s: float, text: str, strong="", dots=False, widest=380) -> Sprite:
    """Dunkle Pille: Lichtpunkt oder Tipp-Punkte, fetter und normaler Text."""
    q = 3
    u, asian = s * q, any(ord(c) >= 0x2E80 for c in text + strong)
    bold, plain = _font(round(13 * u), True, asian), _font(round(13 * u), False, asian)
    strong = _fit(strong, bold, widest * u)
    text = _fit(text, plain, max(60.0, widest * u - bold.getlength(strong)))
    lead, gap = (31 if dots else 13) * u, 9 * u if strong and text else 0
    inner = lead + bold.getlength(strong) + gap + plain.getlength(text)
    w, h = math.ceil(inner / q + 23 * s) + 2 * round(PILL_PAD * s), round(28 * s) + 2 * round(PILL_PAD * s)
    pad, high = round(PILL_PAD * s) * q, round(28 * s) * q
    box = (pad, pad, w * q - pad - 1, pad + high - 1)

    shape = Image.new("L", (w * q, h * q))
    ImageDraw.Draw(shape).rounded_rectangle(box, high / 2, fill=255)
    small = shape.resize((w, h), Image.LANCZOS)
    img = _over(_blank(w, h), INK, np.asarray(small.filter(ImageFilter.GaussianBlur(3.6 * s)), np.float32) / 255 * 0.55)
    _over(img, (10, 19, 31), np.asarray(small, np.float32) / 255 * 0.9)
    ring = Image.new("L", shape.size)
    ImageDraw.Draw(ring).rounded_rectangle(box, high / 2, outline=255, width=round(1.2 * u))
    x = np.arange(w, dtype=np.float32)[None] / w
    _over(img, _blend(np.broadcast_to(x, (h, w))), np.asarray(ring.resize((w, h), Image.LANCZOS), np.float32) / 255 * 0.7)

    ink, base = Image.new("RGBA", shape.size), pad + high / 2 + 4.7 * u
    draw, at = ImageDraw.Draw(ink), pad + 11 * u + lead
    if strong:
        draw.text((at, base), strong, (240, 250, 255, 255), bold, "ls")
        at += bold.getlength(strong) + gap
        if gap:
            draw.line((at - gap / 2, pad + high * 0.3, at - gap / 2, pad + high * 0.7), (120, 160, 180, 150), round(u))
    draw.text((at, base), text, (190, 211, 224, 255) if strong else (236, 247, 252, 255), plain, "ls")
    small = np.asarray(ink.convert("RGBa").resize((w, h), Image.LANCZOS), np.float32)
    img = img * (1 - small[..., 3:] / 255) + small

    yy, xx = np.mgrid[:h, :w].astype(np.float32) + 0.5
    frames, cy, left = [], (pad + high / 2) / q, pad / q + 11 * s
    for i in range(DOT_FRAMES if dots else 1):
        frame = img.copy()
        for n in range(3 if dots else 1):
            wave = max(0.0, math.sin((i / DOT_FRAMES - n * 0.16) * 2 * math.pi)) if dots else 0.6
            r = np.hypot(xx - left - (3.2 + n * 8) * s, yy - cy + (wave * 3 * s if dots else 0))
            color = tuple(c + (m - c) * n / 2 for c, m in zip(CYAN, MINT)) if dots else MINT
            _over(frame, color, np.exp(-(r / (5 * s)) ** 2) * (0.15 + 0.4 * wave))
            _over(frame, color, np.clip((2.6 if dots else 3.1) * s + 0.5 - r, 0, 1) * (0.5 + 0.5 * wave if dots else 1))
        frames.append(_done(frame))
    return Sprite(frames)


def wrap(text: str, font, width: float, lines=3) -> list[str]:
    """Umbruch an Wörtern, zu lange Wörter werden zerteilt, Rest wird mit … gekürzt."""
    rows, words = [""], text.split()
    while words:
        word = words.pop(0)
        joined = f"{rows[-1]} {word}".strip()
        if font.getlength(joined) <= width:
            rows[-1] = joined
        elif rows[-1]:
            if len(rows) == lines:
                rows[-1] = _fit(joined + "…", font, width)
                break
            rows.append("")
            words.insert(0, word)
        else:
            cut = max(1, next((n for n in range(len(word), 0, -1) if font.getlength(word[:n]) <= width), 1))
            rows[-1] = word[:cut]
            words.insert(0, word[cut:])
    return rows


NOTE_PAD, NOTE_ROUND = 16, 23  # Platz für Schatten und Schein, Radius der Karte


def note_text(s: float, text: str, width: float) -> Sprite:
    q, size = 3, round(15.5 * s * 3)
    font = _font(size, False, any(ord(c) >= 0x2E80 for c in text))
    rows, high = wrap(text, font, width * s * q), 22 * s * q
    w, h = math.ceil(max(font.getlength(row) for row in rows) / q) + 2, math.ceil(len(rows) * high / q)
    ink = Image.new("RGBA", (w * q, h * q))
    for i, row in enumerate(rows):
        ImageDraw.Draw(ink).text((q, (i + 0.5) * high + 5.6 * s * q), row, (240, 249, 253, 255), font, "ls")
    return Sprite([_done(np.asarray(ink.convert("RGBa").resize((w, h), Image.LANCZOS), np.float32))])


def _card(s: float, warm: bool) -> np.ndarray:
    """Leere Karte. note_card() zieht sie auf jede Größe, ohne die runden Ecken zu verzerren."""
    pad, radius = round(NOTE_PAD * s), round(NOTE_ROUND * s)
    w, h = 2 * (pad + radius) + 128, 2 * (pad + radius) + 2
    yy, xx = np.mgrid[:h, :w].astype(np.float32) + 0.5
    qx, qy = np.maximum(abs(xx - w / 2) - 64, 0), np.maximum(abs(yy - h / 2) - 1, 0)
    d = np.hypot(qx, qy) - radius
    drop = np.hypot(qx, np.maximum(abs(yy - 4 * s - h / 2) - 1, 0)) - radius
    colors = _blend((xx - pad) / (w - 2 * pad), *((WARM, (255, 110, 84)) if warm else ()))
    calm = np.clip((pad - 0.5 - np.maximum(d, drop - 4 * s)) / (4 * s), 0, 1)
    img = _over(_blank(w, h), INK, np.exp(-np.maximum(drop, 0) / (4.5 * s)) * 0.42 * calm)
    _over(img, colors, np.exp(-np.maximum(d, 0) / (3.6 * s)) * 0.34 * calm)
    inside = np.clip(0.5 - d, 0, 1)
    _over(img, (10, 19, 31), inside * 0.94)
    _over(img, colors, inside * np.exp(d / (7 * s)) * 0.16)
    _over(img, (255, 255, 255), inside * np.clip(1 - (yy - pad) / (radius * 1.4), 0, 1) * 0.05)
    _over(img, colors, np.clip(0.7 * s + 0.5 - abs(d + 0.9 * s), 0, 1) * 0.9)
    return _done(img)


def _stretch(card: np.ndarray, s: float, w: int, h: int) -> np.ndarray:
    corner = round(NOTE_PAD * s) + round(NOTE_ROUND * s)

    def spread(have, want):
        side = min(corner, want // 2)
        middle = np.linspace(corner, have - corner - 1, want - 2 * side).round().astype(np.intp)
        return np.concatenate([np.arange(side), middle, np.arange(have - side, have)])
    return card[np.ix_(spread(card.shape[0], h), spread(card.shape[1], w))]


def note_card(s: float, warm: bool, w: int, h: int) -> Sprite:
    return Sprite([np.ascontiguousarray(_stretch(_card(s, warm), s, w, h))])


def _note_canvas(s: float) -> Sprite:
    return Sprite([np.zeros((round(170 * s), round(800 * s), 4), np.uint8)], live=True)


def note_icon(s: float, kind: str) -> Sprite:
    """Zeichen vorn in der Mitteilung. Wellen und Punkte laufen endlos, die anderen zeichnen sich einmal."""
    q, w, h, frames = 4, round(34 * s), round(30 * s), []
    u, color = s * q, WARM if kind == "fehler" else MINT if kind in ("fertig", "verstanden") else CYAN
    cx, cy = w * q / 2, h * q / 2
    x = np.arange(w, dtype=np.float32)[None] / w
    colors = _blend(np.broadcast_to(x, (h, w))) if kind in ("hoert", "denkt") else color
    for i in range(ICON_FRAMES):
        t, big = i / ICON_FRAMES, Image.new("L", (w * q, h * q))
        draw, turn = ImageDraw.Draw(big), 2 * math.pi * t

        def dot(x, y, r, fill=255):
            draw.ellipse((x - r, y - r, x + r, y + r), fill=fill)

        def line(points, thick):
            draw.line(points, 255, round(thick), "curve")
            for x, y in points:
                dot(x, y, thick / 2 - 0.5)
        if kind == "hoert":
            for n, tall in enumerate((4.5, 8, 11, 8, 4.5)):
                wave = 0.55 + 0.3 * math.sin(turn * 2 - n * 1.1) + 0.15 * math.sin(turn * 3 + n * 2.3)
                bx, high = cx + (n - 2) * 5.4 * u, max(1.5, tall * wave) * u
                draw.rounded_rectangle((bx - 1.6 * u, cy - high, bx + 1.6 * u, cy + high), 1.6 * u, fill=255)
        elif kind == "denkt":
            for n in range(3):
                wave = 0.5 + 0.5 * math.sin(turn - n * 0.95)
                dot(cx + (n - 1) * 8.5 * u, cy - (wave - 0.5) * 4 * u, (2 + 1.1 * wave) * u, round(150 + 105 * wave))
        else:
            grown = ease((i + 1) / (ICON_FRAMES * 0.45))
            late = ease((i + 1 - ICON_FRAMES * 0.3) / (ICON_FRAMES * 0.5))
            if kind == "verstanden":  # Sprechblase
                draw.rounded_rectangle((cx - 9 * u, cy - 8 * u, cx + 9 * u, cy + 5 * u), 4 * u, None, 255, round(1.9 * u))
                draw.polygon([(cx - 5 * u, cy + 4 * u), (cx + 0.5 * u, cy + 4 * u), (cx - 5 * u, cy + 9 * u)], 255)
                for y, long in ((-3.8, 9), (0.3, 5.5)):
                    if late > 0.05:
                        line([(cx - 4.6 * u, cy + y * u), (cx - 4.6 * u + long * late * u, cy + y * u)], 1.8 * u)
            else:
                dot(cx, cy, 10 * u * grown)
                dot(cx, cy, max(0, 10 * u * grown - 1.9 * u), 46)
                if kind == "fertig":
                    a, b, c = (-4.6, 0.3), (-1.3, 3.6), (4.9, -3.3)
                    first, second = min(1.0, late * 3), max(0.0, late * 1.5 - 0.5)
                    points = [a, (a[0] + (b[0] - a[0]) * first, a[1] + (b[1] - a[1]) * first)]
                    points += [(b[0] + (c[0] - b[0]) * second, b[1] + (c[1] - b[1]) * second)] if second else []
                    if late > 0.05:
                        line([(cx + px * u, cy + py * u) for px, py in points], 2.3 * u)
                elif late > 0.05:
                    way = 1 if kind == "fehler" else -1  # „!“ oder „i“
                    line([(cx, cy - way * 5 * u), (cx, cy - way * 5 * u + way * 5.6 * late * u)], 2.2 * u)
                    dot(cx, cy + way * 4.7 * u, 1.45 * u)
        mask = np.asarray(big.resize((w, h), Image.LANCZOS), np.float32) / 255
        glow = np.asarray(big.resize((w, h), Image.LANCZOS).filter(ImageFilter.GaussianBlur(3 * s)), np.float32) / 255
        frames.append(_done(_over(_over(_blank(w, h), colors, glow * 0.4), colors, mask)))
    return Sprite(frames)


# ---------- Ablauf ----------
class _Note(NamedTuple):
    text: str
    kind: str
    screen: dict
    since: float
    until: float  # ab hier blendet sie aus, inf = bleibt
    size: tuple  # Breite, Höhe der Karte samt Schatten
    start: tuple  # Größe, von der aus sie sich verwandelt
    fresh: bool  # springt herein statt eine alte abzulösen
    born: float


class _Frame(NamedTuple):
    screen: dict
    since: float
    origin: tuple  # hier kam der Zeiger herein, von dort wächst der Rahmen
    gone: float | None = None
    exit: tuple = (0, 0)


class Scene:
    """Zustand der Anzeige. Alle Zeiten kommen von außen, deshalb ohne Windows prüfbar."""
    def __init__(self, screens: list[dict]):
        self.screens, self.shown, self.leaving = screens, None, None
        self.pos, self.path, self.arrived = (0.0, 0.0), None, None
        self.frames, self.next_frame = {"a": None, "b": None}, "a"
        self.label = self.mark = self.scanning = self.pressed = self.message = None
        self.trail, self.task, self.phase, self.last, self.touched = deque(), "", 0.0, 0.0, 0.0
        self.cache, self.warm, self.jobs = OrderedDict(), set(), []

    def sprite(self, make, *args):
        key = (make.__name__, *args)
        if key not in self.cache:
            self.cache[key] = make(*args)
            if len(self.cache) > 48:
                self.release(self.cache.popitem(last=False)[1])
        self.cache.move_to_end(key)
        return self.cache[key]

    @staticmethod
    def release(made):
        for item in made if isinstance(made, list) else [made]:
            sprite = item[0] if isinstance(item, tuple) else item
            if isinstance(sprite, Sprite) and sprite.native:
                sprite.native.free()

    # Befehle
    def begin(self, now, text="", at=None):
        self.task, self.touched = clean(text), now
        if self.shown is None or self.leaving is not None:
            self.shown, self.leaving, self.path, self.label = now, None, None, None
            self.trail.clear()
            self.frames = {"a": None, "b": None}
            self.pos = at or self.pos
            self._enter(now, nearest(self.screens, *self.pos))
        self.preheat()

    def preheat(self):
        """Bilder für alle Bildschirme vorab, in ruhigen Momenten: sonst ruckelt der erste Wechsel."""
        for m in self.screens:
            s, size = m["scale"], (m["width"], m["height"])
            if (s, size) not in self.warm:
                self.warm.add((s, size))
                self.jobs += [(pointer, s * ZOOM), (pointer, s * ZOOM, True), (stamps, s * ZOOM), (ripple, s), (strips, *size, s, True)]

    def _enter(self, now, screen):
        for name, f in self.frames.items():
            if f and f.gone is None:
                self.frames[name] = f._replace(gone=now, exit=self.pos)
        self.frames[self.next_frame] = _Frame(screen, now, self.pos)
        self.next_frame = "b" if self.next_frame == "a" else "a"

    def move(self, now, x, y, text="", at=None):
        if self.shown is None or self.leaving is not None:
            self.begin(now, self.task, at)
        self.touched = now
        self._say(now, text)
        self.path = Path(self.pos, (x, y), nearest(self.screens, x, y).get("scale", 1.0)), now

    def _say(self, now, text, dots=False):
        text = clean(text)
        self.label = (text, now, dots) if text else None

    def click(self, now, x, y):
        self.pressed, self.touched = (x, y, now), now
        if self.shown is not None and self.path is None:
            self.pos = (x, y)

    def typing(self, now, text=""):
        self.touched = now
        if self.shown is not None and self.leaving is None:
            self._say(now, clean(text) or "Tippe", True)

    def highlight(self, now, left, top, right, bottom, text=""):
        self.touched = now
        if right - left >= 2 and bottom - top >= 2:
            m = nearest(self.screens, (left + right) / 2, (top + bottom) / 2)
            if m:  # Fenster ragen oft über den Rand, dort wäre der Rahmen unsichtbar
                inset = round(5 * m["scale"])
                box = (max(left, m["left"] + inset), max(top, m["top"] + inset),
                       min(right, m["left"] + m["width"] - inset), min(bottom, m["top"] + m["height"] - inset))
                if box[2] - box[0] >= 2 and box[3] - box[1] >= 2:
                    self.mark = box, clean(text), now, m

    def look(self, now, index):
        self.touched = now
        self.scanning = next(((m, now) for m in self.screens if m["index"] == index), None)

    def end(self, now):
        if self.shown is not None and self.leaving is None:
            self.leaving = now
        self.touched = now

    def note(self, now, text, kind="info", seconds=2.5, at=None):
        kind = kind if kind in NOTES else "info"
        text, m = clean(text, 220) or NOTES[kind], nearest(self.screens, *(at or self.pos))
        if not text or not m:
            return
        s, old = m["scale"], self.message
        body = self.sprite(note_text, s, text, self._note_width(m))
        size = (body.width + round((34 + 10 + 20 + 6) * s) + 2 * round(NOTE_PAD * s),
                max(2 * round(NOTE_ROUND * s), body.height + round(24 * s)) + 2 * round(NOTE_PAD * s))
        fresh = old is None or old.screen != m or now >= old.until
        start = (round(size[0] * 0.55), size[1]) if fresh else self._note_size(now)
        self.message = _Note(text, kind, m, now, now + max(0.3, seconds) if seconds is not None else math.inf, size,
                             start, fresh, now if fresh else old.born)

    @staticmethod
    def _note_width(m) -> int:
        return round(min(640, m["width"] / m["scale"] - 160))

    def note_end(self, now):
        if self.message and self.message.until > now:
            self.message = self.message._replace(until=now)

    def _note_size(self, now) -> tuple:
        n = self.message
        t = spring(now - n.since)
        return tuple(max(2 * round((NOTE_PAD + NOTE_ROUND) * n.screen["scale"]), round(a + (b - a) * t))
                     for a, b in zip(n.start, n.size))

    # Bild für einen Zeitpunkt
    def interval(self) -> float | None:
        """Sekunden bis zum nächsten Bild, None wenn nichts zu sehen ist."""
        if self.shown is None and not (self.pressed or self.mark or self.scanning):
            if not self.message:
                return 0.03 if self.jobs else None
            n = self.message
            if self.last - n.since < 1.2 or self.last >= n.until:
                return 1 / 60
            if n.kind in ("hoert", "denkt"):
                return 1 / 25
            return 0.03 if self.jobs else max(0.01, min(1.0, n.until - self.last))
        busy = self.path or self.trail or self.pressed or self.mark or self.scanning or self.leaving is not None
        fresh = any(f and (f.gone is not None or self.last - f.since < SWAP) for f in self.frames.values())
        return 1 / 60 if busy or fresh else 1 / 25

    def idle_job(self):
        if self.jobs and self.path is None:
            self.sprite(*self.jobs.pop(0))

    def finish_jobs(self):
        while self.jobs:
            self.sprite(*self.jobs.pop(0))

    def draws(self, now) -> dict:
        """Was in diesem Moment auf welcher Ebene liegt. Fehlende Ebenen sind unsichtbar."""
        out, step = {}, min(0.1, max(0.0, now - self.last))
        self.last = now
        if self.shown is not None and self.leaving is None and now - self.touched > FORGOTTEN:
            self.end(now)
        if self.leaving is not None and now - self.leaving >= FADE_OUT:
            self.shown = self.leaving = self.path = self.label = None
            self.trail.clear()
            self.frames = {"a": None, "b": None}
        if self.scanning:
            self._draw_scan(out, now)
        if self.mark:
            self._draw_mark(out, now)
        if self.pressed:
            self._draw_ripple(out, now)
        if self.message:
            self._draw_note(out, now)
        if self.shown is None:
            return out
        glow = min(1.0, (now - self.shown) / FADE_IN)
        if self.leaving is not None:
            glow *= 1 - (now - self.leaving) / FADE_OUT
        self._advance(now)
        screen = nearest(self.screens, *self.pos)
        if screen:
            for name, frame in self.frames.items():
                if frame:
                    self._draw_frame(out, name, frame, now, glow)
            self.phase = (self.phase + step * (300 if self.path else 62)) % 180
            self._draw_pointer(out, screen, now, glow)
        return out

    def _advance(self, now):
        moving = self.path is not None
        if moving:
            path, since = self.path
            self.pos = path.at(now - since)
            if now - since >= path.seconds:
                self.path = None
        if moving or self.trail:
            self.trail.append((now, *self.pos))
            while self.trail and now - self.trail[0][0] > 0.17:
                self.trail.popleft()
            if self.path is None and len({p[1:] for p in self.trail}) < 2:
                self.trail.clear()
        screen = nearest(self.screens, *self.pos)
        if not any(f and f.gone is None and f.screen == screen for f in self.frames.values()):
            self._enter(now, screen)

    def _put(self, out, layer, sprite, x, y, alpha, frame=0, crop=None):
        level = round(255 * min(1.0, max(0.0, alpha)))
        x0, y0, x1, y1 = crop or (0, 0, sprite.width, sprite.height)
        if level and x1 > x0 and y1 > y0:
            out[layer] = Draw(sprite, x0, frame * sprite.height + y0, x1 - x0, y1 - y0,
                              round(x) + x0, round(y) + y0, level)

    def _grow(self, out, layer, sprite, x, y, alpha, center, share):
        """Streifen, von center aus zu share (0-1) aufgezogen, entlang seiner langen Seite."""
        wide = sprite.width >= sprite.height
        length = sprite.width if wide else sprite.height
        at = min(length, max(0, (center[0] - x) if wide else (center[1] - y)))
        reach = share * max(at, length - at)
        a, b = max(0, int(at - reach)), min(length, math.ceil(at + reach))
        self._put(out, layer, sprite, x, y, alpha, 0,
                  (a, 0, b, sprite.height) if wide else (0, a, sprite.width, b))

    def _draw_frame(self, out, name, f, now, glow):
        m, s, age = f.screen, f.screen["scale"], now - f.since
        share, alpha, center = ease(age / SWAP), glow, f.origin
        flash = max(0.0, 1 - age / 0.9)
        breath = 0.7 + 0.1 * math.sin(age * 2 * math.pi / 3.2)
        alpha *= breath + (1 - breath) * flash
        if f.gone is not None:
            left = 1 - (now - f.gone) / SWAP
            if left <= 0:
                self.frames[name] = None
                return
            share, center, alpha = min(share, ease(left)), f.exit, alpha * min(1.0, left * 2)
        alpha = round(alpha * 64) / 64  # feinere Stufen sieht keiner, kosten aber jedes Mal eine Kopie
        for i, (sprite, dx, dy) in enumerate(self.sprite(strips, m["width"], m["height"], s, True)):
            self._grow(out, f"frame{name}{i}", sprite, m["left"] + dx, m["top"] + dy, alpha, center, share)
        fade = min(1.0, age / 0.3) * (1 if f.gone is None else max(0.0, 1 - (now - f.gone) / 0.2))
        self._tag(out, f"frame{name}_tag", m, "Jarvis arbeitet", self.task, glow * fade)

    def _tag(self, out, layer, m, head, text, alpha):
        if text.lower().startswith("jarvis"):
            head, text = text, ""
        if len(self.screens) > 1:
            head += f" · Monitor {m['index']}"
        tag = self.sprite(pill, m["scale"], text, head, False, 420)
        self._put(out, layer, tag, m["left"] + (m["width"] - tag.width) // 2, m["top"] + 3 * m["scale"], alpha)

    def _draw_pointer(self, out, m, now, glow):
        s, (x, y) = m["scale"], self.pos
        pop = self.pressed is not None and now - self.pressed[2] < 0.12
        z = s * ZOOM
        hot, frame = pointer_hot(z), int(self.phase / 180 * ARC_FRAMES) % ARC_FRAMES
        self._put(out, "pointer", self.sprite(pointer, z, True) if pop else self.sprite(pointer, z),
                  x - hot, y - hot, glow, 0 if pop else frame)
        if len(self.trail) > 1:
            self._draw_trail(out, z, glow)
        if self.label:
            text, since, dots = self.label
            fade = min(1.0, (now - since) / 0.15) * (1 if dots or self.path else min(1.0, (since + LABEL - now) / 0.4))
            if fade <= 0 and now - since > LABEL:
                self.label = None
                return
            tag = self.sprite(pill, s, text, "", dots)
            pad, right, bottom = round(PILL_PAD * s), m["left"] + m["width"], m["top"] + m["height"]
            tx, ty = x + 46 * s - pad, y + 42 * s - pad
            if tx + tag.width - pad > right - 6 * s:
                tx = x - 22 * s - tag.width + pad
            if ty + tag.height - pad > bottom - 6 * s:
                ty = y - 22 * s - tag.height + pad
            tx = max(m["left"] + 6 * s - pad, min(tx, right - 6 * s - tag.width + pad))
            self._put(out, "label", tag, tx, ty, glow * fade, int(now * 20) % DOT_FRAMES if dots else 0)

    def _draw_trail(self, out, s, glow):
        """Reiht Lichtpunkte in gleichem Abstand auf den letzten Weg: wirkt wie ein durchgehender Schweif."""
        dots, points = self.sprite(stamps, s), [(p[1], p[2]) for p in reversed(self.trail)]
        gaps = [math.dist(a, b) for a, b in zip(points, points[1:])]
        length = min(sum(gaps), 380 * s)
        canvas = self.sprite(_canvas, s)
        if length < 2:
            return
        spots, walked, i, count = [], 0.0, 0, min(TAIL, max(2, int(length / (3 * s))))
        for n in range(count):
            want = length * n / count
            while i < len(gaps) - 1 and walked + gaps[i] < want:
                walked += gaps[i]
                i += 1
            t = min(1.0, (want - walked) / gaps[i]) if gaps[i] else 0
            (ax, ay), (bx, by) = points[i], points[i + 1]
            spots.append((ax + (bx - ax) * t + MIDDLE * s, ay + (by - ay) * t + MIDDLE * s))
        edge = dots[0].shape[0] // 2 + 1
        left, top = int(min(p[0] for p in spots)) - edge, int(min(p[1] for p in spots)) - edge
        w = min(canvas.width, int(max(p[0] for p in spots)) + edge + 2 - left)
        h = min(canvas.height, int(max(p[1] for p in spots)) + edge + 2 - top)
        area = canvas.pixels[:h, :w]
        area[:] = 0
        for n, (px, py) in enumerate(spots):
            dot = dots[n * TAIL // count]
            size = dot.shape[0]
            x0, y0 = round(px) - size // 2 - left, round(py) - size // 2 - top
            part = area[y0:y0 + size, x0:x0 + size]
            np.maximum(part, dot[:part.shape[0], :part.shape[1]], out=part)
        self._put(out, "trail", canvas, left, top, glow, 0, (0, 0, w, h))

    def _draw_ripple(self, out, now):
        x, y, since = self.pressed
        t, m = (now - since) / RIPPLE, nearest(self.screens, x, y)
        if t >= 1 or not m:
            self.pressed = None
            return
        wave = self.sprite(ripple, m["scale"])
        self._put(out, "ripple", wave, x - wave.width / 2, y - wave.height / 2, 1, int(max(0, t) * RIPPLE_FRAMES))

    def _draw_mark(self, out, now):
        (left, top, right, bottom), text, since, m = self.mark
        age, s = now - since, m["scale"]
        if age >= MARK:
            self.mark = None
            return
        alpha = min(1.0, age / 0.12, (MARK - age) / 0.3)
        middle = (left + right) / 2, (top + bottom) / 2
        for i, (sprite, dx, dy) in enumerate(self.sprite(strips, right - left, bottom - top, s, False)):
            self._grow(out, f"mark{i}", sprite, left + dx, top + dy, alpha, middle, ease(age / 0.3))
        if text:
            tag, pad = self.sprite(pill, s, text), round(PILL_PAD * s)
            y = top - 10 * s - tag.height + pad
            y = y if y > m["top"] else top + 6 * s - pad  # kein Platz darüber: innen
            x = min(left - 4 * s - pad, m["left"] + m["width"] - tag.width)
            self._put(out, "mark_tag", tag, max(x, m["left"] - pad), y, alpha)

    def _draw_note(self, out, now):
        n, m = self.message, self.message.screen
        s, age, gone = m["scale"], now - n.since, max(0.0, now - n.until) / NOTE_OUT
        if gone >= 1:
            self.message = None
            return
        (w, h), warm, pad = self._note_size(now), n.kind == "fehler", round(NOTE_PAD * s)
        if (w, h) == n.size:
            card, crop = self.sprite(note_card, s, warm, w, h), None
        else:  # solange sie sich verwandelt, jedes Bild neu in einen festen Speicher
            card = self.sprite(_note_canvas, s)
            w, h = min(w, card.width), min(h, card.height)
            np.copyto(card.pixels[:h, :w], _stretch(self.sprite(_card, s, warm), s, w, h))
            crop = 0, 0, w, h
        alpha = min(1.0, (now - n.born) / 0.14) * (1 - ease(gone))
        x = m["left"] + (m["width"] - w) // 2
        y = m["top"] + m["height"] * 0.91 - h + pad + 12 * s * ease(gone)
        if n.fresh:
            y += 34 * s * (1 - spring(age))
        y = round(min(y, m["top"] + m["height"] - h))
        self._put(out, "note", card, x, y, alpha, 0, crop)
        body = self.sprite(note_text, s, n.text, self._note_width(m))
        icon = self.sprite(note_icon, s, n.kind)
        show = min(1.0, max(0.0, age - 0.09) / 0.16) * alpha
        show *= min(1.0, max(0.0, w / n.size[0] - 0.9) * 12)  # erst wenn der Text hineinpasst
        loop = n.kind in ("hoert", "denkt")
        frame = int(now * 25) % ICON_FRAMES if loop else min(ICON_FRAMES - 1, int(max(0, age - 0.09) * 45))
        self._put(out, "note_icon", icon, x + pad + 13 * s, y + (h - icon.height) // 2, show, frame)
        left = x + (w - n.size[0]) // 2 + pad + 50 * s
        self._put(out, "note_text", body, left, y + (h - body.height) // 2, show)

    def _draw_scan(self, out, now):
        m, since = self.scanning
        t, s = (now - since) / SCAN, m["scale"]
        if t >= 1:
            self.scanning = None
            return
        band = self.sprite(scan, m["width"], s)
        y = round((m["height"] + band.height * 0.3) * (0.5 - math.cos(math.pi * t) / 2) - band.height)
        crop = 0, max(0, -y), band.width, min(band.height, m["height"] - y)
        fade = min(1.0, t * 6, (1 - t) * 5)
        self._put(out, "scan", band, m["left"], m["top"] + y, fade * 0.85, 0, crop)
        if not any(f and f.screen == m for f in self.frames.values()):
            self._tag(out, "scan_tag", m, "Jarvis schaut", "", fade)


def _canvas(s: float) -> Sprite:
    side = round(450 * s)
    return Sprite([np.zeros((side, side, 4), np.uint8)], live=True)


# ---------- Windows ----------
class _Api:
    """Eigene DLL-Objekte: feste Typen (64 Bit!), ohne die von anderen Modulen zu ändern."""
    def __init__(self):
        from ctypes import wintypes as w
        self.w = w
        P, I, U, D, H = ctypes.POINTER, ctypes.c_int, w.UINT, w.DWORD, w.HANDLE
        result = ctypes.c_ssize_t
        self.PROC = ctypes.WINFUNCTYPE(result, w.HWND, U, w.WPARAM, w.LPARAM)
        self.VISIT = ctypes.WINFUNCTYPE(w.BOOL, H, w.HDC, P(w.RECT), w.LPARAM)

        class Class(ctypes.Structure):
            _fields_ = [("size", U), ("style", U), ("proc", self.PROC), ("extra", I), ("wextra", I),
                        ("instance", H), ("icon", H), ("cursor", H), ("brush", H), ("menu", w.LPCWSTR),
                        ("name", w.LPCWSTR), ("small", H)]

        class Blend(ctypes.Structure):
            _fields_ = [("op", ctypes.c_ubyte), ("flags", ctypes.c_ubyte), ("alpha", ctypes.c_ubyte),
                        ("format", ctypes.c_ubyte)]

        class Bitmap(ctypes.Structure):
            _fields_ = [("size", D), ("width", w.LONG), ("height", w.LONG), ("planes", w.WORD), ("bits", w.WORD),
                        ("compression", D), ("image", D), ("xppm", w.LONG), ("yppm", w.LONG), ("used", D),
                        ("important", D), ("colors", D * 3)]

        class Monitor(ctypes.Structure):
            _fields_ = [("size", D), ("area", w.RECT), ("work", w.RECT), ("flags", D)]
        self.Class, self.Blend, self.Bitmap, self.Monitor = Class, Blend, Bitmap, Monitor

        u, g, k = (ctypes.WinDLL(name, use_last_error=True) for name in ("user32", "gdi32", "kernel32"))
        self.u, self.g, self.k = u, g, k
        for dll, name, back, *args in (
                (u, "RegisterClassExW", w.ATOM, P(Class)), (u, "UnregisterClassW", w.BOOL, w.LPCWSTR, H),
                (u, "CreateWindowExW", w.HWND, D, w.LPCWSTR, w.LPCWSTR, D, I, I, I, I, w.HWND, H, H, w.LPVOID),
                (u, "DestroyWindow", w.BOOL, w.HWND), (u, "ShowWindow", w.BOOL, w.HWND, I),
                (u, "DefWindowProcW", result, w.HWND, U, w.WPARAM, w.LPARAM),
                (u, "SetWindowPos", w.BOOL, w.HWND, w.HWND, I, I, I, I, U),
                (u, "UpdateLayeredWindow", w.BOOL, w.HWND, w.HDC, P(w.POINT), P(w.SIZE), w.HDC, P(w.POINT), D,
                 P(Blend), D),
                (u, "PeekMessageW", w.BOOL, P(w.MSG), w.HWND, U, U, U), (u, "DispatchMessageW", result, P(w.MSG)),
                (u, "MsgWaitForMultipleObjectsEx", D, D, P(H), D, D, D), (u, "GetCursorPos", w.BOOL, P(w.POINT)),
                (u, "EnumDisplayMonitors", w.BOOL, w.HDC, P(w.RECT), self.VISIT, w.LPARAM),
                (u, "GetMonitorInfoW", w.BOOL, H, P(Monitor)),
                (g, "CreateCompatibleDC", w.HDC, w.HDC), (g, "DeleteDC", w.BOOL, w.HDC),
                (g, "CreateDIBSection", H, w.HDC, P(Bitmap), U, P(w.LPVOID), H, D),
                (g, "SelectObject", H, w.HDC, H), (g, "DeleteObject", w.BOOL, H),
                (k, "GetModuleHandleW", H, w.LPCWSTR), (k, "CreateEventW", H, w.LPVOID, w.BOOL, w.BOOL, w.LPCWSTR),
                (k, "SetEvent", w.BOOL, H), (k, "CloseHandle", w.BOOL, H),
                (k, "SetWaitableTimer", w.BOOL, H, P(ctypes.c_longlong), w.LONG, w.LPVOID, w.LPVOID, w.BOOL)):
            call = getattr(dll, name)
            call.restype, call.argtypes = back, args
        # Fehlt auf älterem Windows, dann geht es auch ohne.
        self.affinity = self._maybe("user32", "SetWindowDisplayAffinity", w.BOOL, w.HWND, D)
        self.dpi_context = self._maybe("user32", "SetThreadDpiAwarenessContext", w.LPVOID, w.LPVOID)
        self.monitor_dpi = self._maybe("shcore", "GetDpiForMonitor", ctypes.c_long, H, I, P(U), P(U))
        self.timer = self._maybe("kernel32", "CreateWaitableTimerExW", H, w.LPVOID, w.LPCWSTR, D, D)

    @staticmethod
    def _maybe(dll, name, back, *args):
        try:
            call = getattr(ctypes.WinDLL(dll, use_last_error=True), name)
        except (OSError, AttributeError):
            return lambda *_: None
        call.restype, call.argtypes = back, args
        return call

    def screens(self) -> list[dict]:
        found, w = [], self.w
        before = self.dpi_context(ctypes.c_void_p(-4))  # sonst rechnet Windows die Pixel um

        @self.VISIT
        def visit(handle, _dc, _rect, _data):
            info = self.Monitor(size=ctypes.sizeof(self.Monitor))
            if self.u.GetMonitorInfoW(handle, ctypes.byref(info)):
                dpi, _y, r = w.UINT(), w.UINT(), info.area
                bad = self.monitor_dpi(handle, 0, ctypes.byref(dpi), ctypes.byref(_y))
                found.append({"left": r.left, "top": r.top, "width": r.right - r.left, "height": r.bottom - r.top,
                              "primary": bool(info.flags & 1), "scale": dpi.value / 96 if bad == 0 and dpi.value else 1.0})
            return True
        self.u.EnumDisplayMonitors(None, None, visit, 0)
        if before:
            self.dpi_context(before)
        return numbered([m for m in found if m["width"] > 0 and m["height"] > 0])

    def mouse(self) -> tuple[int, int]:
        p = self.w.POINT()
        self.u.GetCursorPos(ctypes.byref(p))
        return p.x, p.y


@lru_cache(1)
def _api() -> _Api:
    return _Api()


def monitors() -> list[dict]:
    """Alle Bildschirme mit left, top, width, height, primary, scale, index. Leer außerhalb von Windows."""
    return _api().screens() if WINDOWS else []


def monitor_at(x, y) -> dict:
    return nearest(monitors(), x, y)


class _Surface:
    """Bild im Speicher von Windows. Danach zeigt sprite.pixels direkt darauf."""
    def __init__(self, api, sprite):
        height, width = sprite.pixels.shape[:2]
        info, bits = api.Bitmap(size=40, width=width, height=-height, planes=1, bits=32), api.w.LPVOID()
        self.g, self.dc = api.g, api.g.CreateCompatibleDC(None)
        self.bitmap = api.g.CreateDIBSection(self.dc, ctypes.byref(info), 0, ctypes.byref(bits), None, 0)
        if not self.bitmap:
            api.g.DeleteDC(self.dc)
            raise OSError("Kein Speicher für die Anzeige.")
        self.before, self.sprite = api.g.SelectObject(self.dc, self.bitmap), sprite
        memory = np.ctypeslib.as_array(ctypes.cast(bits, ctypes.POINTER(ctypes.c_ubyte)), (height, width, 4))
        memory[:] = sprite.pixels
        sprite.pixels = memory

    def free(self):
        self.sprite.native = self.sprite.pixels = None  # der Speicher gehört gleich nicht mehr uns
        self.g.SelectObject(self.dc, self.before)
        self.g.DeleteObject(self.bitmap)
        self.g.DeleteDC(self.dc)


class _Stage:
    """Die Fenster. Lebt nur in dem Thread, der sie angelegt hat."""
    STYLE = 0x80000 | 0x20 | 0x08000000 | 0x80 | 0x8  # LAYERED, TRANSPARENT, NOACTIVATE, TOOLWINDOW, TOPMOST

    def __init__(self, api, capture: bool):
        self.api, self.last, self.windows = api, {}, {}
        api.dpi_context(ctypes.c_void_p(-4))

        def proc(hwnd, message, wparam, lparam):
            if message == 0x84:  # NCHITTEST: durchsichtig für die Maus
                return -1
            if message == 0x21:  # MOUSEACTIVATE: niemals aktiv werden
                return 3
            if message == 0x2E0:  # DPICHANGED: Größe bestimmen wir selbst
                return 0
            return api.u.DefWindowProcW(hwnd, message, wparam, lparam)
        self.proc = api.PROC(proc)  # Referenz halten, sonst räumt Python die Funktion weg
        self.module, self.name = api.k.GetModuleHandleW(None), f"JarvisZeiger{id(self)}"
        kind = api.Class(size=ctypes.sizeof(api.Class), proc=self.proc, instance=self.module, name=self.name)
        if not api.u.RegisterClassExW(ctypes.byref(kind)):
            raise ctypes.WinError(ctypes.get_last_error())
        self.excluded = not capture
        try:
            for layer in LAYERS:
                hwnd = api.u.CreateWindowExW(self.STYLE, self.name, "", 0x80000000, 0, 0, 1, 1, None, None,
                                             self.module, None)
                if not hwnd:
                    raise ctypes.WinError(ctypes.get_last_error())
                self.windows[layer] = hwnd
                if not capture and not api.affinity(hwnd, 0x11):
                    self.excluded = False
        except OSError:
            self.close()
            raise

    def lift(self):
        """Wieder ganz nach vorn: andere Programme drängeln sich auch vor."""
        for hwnd in self.windows.values():
            self.api.u.SetWindowPos(hwnd, self.api.w.HWND(-1), 0, 0, 0, 0, 0x1 | 0x2 | 0x10 | 0x200)

    def show(self, draws: dict):
        api, w = self.api, self.api.w
        for layer, hwnd in self.windows.items():
            draw, before = draws.get(layer), self.last.get(layer)
            if draw is None:
                if before is not None:
                    api.u.ShowWindow(hwnd, 0)
                    self.last[layer] = None
                continue
            if draw == before and not draw.sprite.live:
                continue
            surface = draw.sprite.native = draw.sprite.native or _Surface(api, draw.sprite)
            blend = api.Blend(0, 0, draw.alpha, 1)
            ok = api.u.UpdateLayeredWindow(
                hwnd, None, ctypes.byref(w.POINT(draw.x, draw.y)), ctypes.byref(w.SIZE(draw.w, draw.h)), surface.dc,
                ctypes.byref(w.POINT(draw.sx, draw.sy)), 0, ctypes.byref(blend), 2)
            if ok and before is None:
                api.u.SetWindowPos(hwnd, None, 0, 0, 0, 0, 0x1 | 0x2 | 0x4 | 0x10 | 0x40 | 0x200)
            if ok:
                self.last[layer] = draw

    def pump(self):
        message = self.api.w.MSG()
        while self.api.u.PeekMessageW(ctypes.byref(message), None, 0, 0, 1):
            self.api.u.DispatchMessageW(ctypes.byref(message))

    def close(self):
        for hwnd in self.windows.values():
            self.api.u.DestroyWindow(hwnd)
        self.windows = {}
        self.pump()
        self.api.u.UnregisterClassW(self.name, self.module)


class Overlay:
    """Zeiger von Jarvis. Fehler hier dürfen nie eine Aufgabe stören, deshalb wirft keine Methode etwas.

    capture=True lässt ihn auf Bildschirmfotos zu, sonst sähe Claude seinen eigenen Zeiger.
    """
    def __init__(self, enabled=True, capture=False):
        self.enabled, self.capture, self.error = bool(enabled) and WINDOWS, capture, ""
        self.excluded = False  # wahr, sobald Windows ihn wirklich aus Bildschirmfotos heraushält
        self._jobs, self._lock, self._thread, self._wake, self._stage = queue.Queue(), threading.Lock(), None, None, None
        self._send("preheat")  # malt die Bilder schon jetzt, dann erscheint der Zeiger später sofort

    def begin(self, text=""):
        self._send("begin", str(text or ""))

    def move(self, x, y, text=""):
        done = threading.Event()
        try:
            if self._send("move", round(x), round(y), str(text or ""), done=done):
                done.wait(2.0)
        except Exception as problem:
            self.error = repr(problem)

    def click(self, x, y):
        self._send("click", x, y)

    def typing(self, text=""):
        self._send("typing", str(text or ""))

    def highlight(self, left, top, right, bottom, text=""):
        self._send("highlight", left, top, right, bottom, str(text or ""))

    def look(self, monitor_index):
        self._send("look", monitor_index)

    def note(self, text, kind="info", seconds=2.5):
        """Stille Mitteilung unten in der Mitte: hoert, verstanden, denkt, fertig, fehler oder info.

        Löst die vorige ab. seconds=None: bleibt bis zur nächsten oder bis note_end().
        """
        self._send("note", exact=(str(text or ""), str(kind), seconds))

    def note_end(self):
        self._send("note_end")

    def end(self):
        self._send("end")

    def close(self):
        """Räumt alles weg. Danach ist der Zeiger aus."""
        with self._lock:
            self.enabled, thread = False, self._thread
            if thread and thread.is_alive():
                self._jobs.put(("close", (), None))
                _api().k.SetEvent(self._wake)
        if thread and thread is not threading.current_thread():
            thread.join(2)

    def _send(self, name, *args, exact=(), done=None) -> bool:
        if not self.enabled:
            return False
        try:
            args = tuple(a if isinstance(a, str) else round(a) for a in args) + tuple(exact)
            with self._lock:
                if not self.enabled:
                    return False
                if self._thread is None:
                    self._wake = _api().k.CreateEventW(None, False, False, None)
                    self._thread = threading.Thread(target=self._run, name="Jarvis-Zeiger", daemon=True)
                    self._thread.start()
                self._jobs.put((name, args, done))
                _api().k.SetEvent(self._wake)
            return True
        except Exception as problem:
            self.error = repr(problem)
            return False

    def _run(self):
        waiting, scene, timer, api = [], None, None, _api()
        try:
            self._stage = stage = _Stage(api, self.capture)
            self.excluded = stage.excluded
            scene, due, pause = Scene(api.screens()), 0.0, None
            timer = api.timer(None, None, 2, 0x1F0003)  # 2 = hohe Auflösung, sonst ruckelt es im 15-ms-Takt
            while True:
                if pause is not None and self._jobs.empty() and due - time.perf_counter() > 0.0005:
                    self._sleep(api, timer, due - time.perf_counter())
                    stage.pump()
                    continue  # Fensternachrichten wecken auch, ein Bild gibt es trotzdem nur im Takt
                try:
                    while True:
                        name, args, done = self._jobs.get_nowait()
                        if done:
                            waiting.append(done)
                        if name == "close":
                            return
                        if name in ("begin", "move", "highlight", "look"):
                            scene.finish_jobs()  # vor dem Start der Uhr, sonst fehlt der Anfang der Bewegung
                        if name in ("begin", "move", "highlight", "look", "note"):
                            scene.screens = api.screens()
                            stage.lift()
                        if name in ("begin", "move", "note"):
                            args += (api.mouse(),)
                        if name == "preheat":
                            scene.preheat()
                        else:
                            getattr(scene, name)(time.perf_counter(), *args)
                        if name == "move":  # ein neuer Weg löst den alten ab
                            for old in waiting[:-1]:
                                old.set()
                            waiting = waiting[-1:]
                except queue.Empty:
                    pass
                stage.pump()
                now = time.perf_counter()
                stage.show(scene.draws(now))
                if scene.path is None:
                    for done in waiting:
                        done.set()
                    waiting = []
                pause = scene.interval()
                if pause is not None:
                    scene.idle_job()
                    due = max(due + pause, time.perf_counter() + 0.001)
                    due = min(due, time.perf_counter() + pause)
                else:
                    self._sleep(api, timer, None)
        except Exception as problem:
            self.error, self.enabled = repr(problem), False
        finally:
            if self._stage:
                self._stage.close()
            for made in scene.cache.values() if scene else ():
                scene.release(made)
            with self._lock:
                self.enabled, self._thread = False, None  # wieder einschalten startet einen neuen
                if timer:
                    api.k.CloseHandle(timer)
                while not self._jobs.empty():
                    waiting.append(self._jobs.get_nowait()[2])
            for done in waiting:
                if done:
                    done.set()

    def _sleep(self, api, timer, seconds):
        """Wartet auf Befehl, Fensternachricht oder nächstes Bild. Ohne Bild beliebig lange, also ohne Last."""
        handles, limit = [self._wake], 0xFFFFFFFF
        if seconds is not None:
            limit = max(1, round(seconds * 1000))
            ticks = ctypes.c_longlong(-max(1, int(seconds * 10_000_000)))
            if timer and api.k.SetWaitableTimer(timer, ctypes.byref(ticks), 0, None, None, False):
                handles, limit = handles + [timer], limit + 50
        api.u.MsgWaitForMultipleObjectsEx(len(handles), (api.w.HANDLE * len(handles))(*handles), limit, 0x4FF, 0x4)
