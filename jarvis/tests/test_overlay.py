import math
import time

import numpy as np
import pytest

from jarvis import overlay as o


def screen(left, top, width=1920, height=1080, primary=False, scale=1.0):
    return {"left": left, "top": top, "width": width, "height": height, "primary": primary, "scale": scale}


TWO = o.numbered([screen(0, 0, primary=True), screen(-2560, -180, 2560, 1440, scale=1.5)])


def play(scene, start, end, fps=60):
    result = {}
    for i in range(int((end - start) * fps) + 1):
        result = scene.draws(start + i / fps)
    return result


def tip(scene, draws):
    s = o.nearest(scene.screens, *scene.pos)["scale"]
    return draws["pointer"].x + o.pointer_hot(s * o.ZOOM), draws["pointer"].y + o.pointer_hot(s * o.ZOOM)


# ---------- Text ----------
@pytest.mark.parametrize("raw, want", [
    ("Klicke auf „Anmelden“", "Klicke auf „Anmelden“"), ("a\r\nb\tc\x00\x1b[31m", "a b c [31m"), (None, ""),
    ("gut\u202egpj.exe\u200b\u2028x", "gutgpj.exe x"), ("Los 🚀 geht's", "Los geht's"), ("u\u0308ber", "über"),
    ("z" + "\u0301\u0336" * 50, "ź")])
def test_clean(raw, want):
    assert o.clean(raw) == want


def test_clean_is_short():
    assert len(o.clean("wort " * 100000)) <= 48
    assert o.clean("x" * 48) == "x" * 48 and o.clean("x" * 49).endswith("…")


def test_pill_never_gets_too_wide():
    assert o.pill(1.0, "W" * 48, "M" * 48, False, 380).width < 480
    assert o.pill(1.0, "", "").width > 0


# ---------- Bildschirme ----------
def test_numbers_go_left_to_right_then_down():
    found = o.numbered([screen(0, 0, primary=True), screen(1920, 0), screen(-1920, 0), screen(0, -1080)])
    assert [(m["left"], m["top"], m["index"]) for m in found] == [(-1920, 0, 1), (0, -1080, 2), (0, 0, 3), (1920, 0, 4)]
    assert [m["index"] for m in found if m["primary"]] == [3]


@pytest.mark.parametrize("x, y, index", [(0, 0, 2), (-1, 0, 1), (-2560, -180, 1), (1919, 1079, 2), (100, -50, 2),
                                         (9999, 500, 2), (-9999, -9999, 1)])
def test_nearest(x, y, index):
    assert o.nearest(TWO, x, y)["index"] == index


def test_nearest_without_screens():
    assert o.nearest([], 1, 1) == {}


# ---------- Bewegung ----------
def test_ease():
    values = [o.ease(i / 200) for i in range(201)]
    assert values[0] == 0 and values[-1] == pytest.approx(1) and values == sorted(values)
    assert o.ease(-1) == 0 and o.ease(5) == pytest.approx(1)
    assert values[-1] - values[-10] < 0.001  # weiche Landung


def test_duration():
    assert o.duration(0) == 0.25 and o.duration(100000) == 0.6
    assert 0.25 < o.duration(300) < o.duration(900) < 0.6


@pytest.mark.parametrize("end", [(-2300, -100), (1900, 1000), (400, 300), (401, 300), (400, 900)])
def test_path_is_smooth_and_slightly_curved(end):
    path = o.Path((400, 300), end)
    points = [path.at(path.seconds * i / 100) for i in range(101)]
    assert points[0] == pytest.approx((400, 300)) and points[-1] == end and path.at(99) == end
    (x0, y0), (x1, y1), length = (400, 300), end, path.length
    if length:
        away = [abs((x1 - x0) * (y0 - y) - (x0 - x) * (y1 - y0)) / length for x, y in points]
        assert max(away) <= length * 0.09
        assert length < 50 or max(away) > length * 0.02
        assert max(math.dist(a, b) for a, b in zip(points, points[1:])) < length * 0.05


# ---------- Ablauf ----------
def test_move_across_monitors_with_negative_coordinates():
    scene = o.Scene(TWO)
    scene.begin(0, "Öffne die Anmeldung", (900, 700))
    first = play(scene, 0, 1)
    assert tip(scene, first) == (900, 700)
    assert first["framea0"].x == 0 and "frameb0" not in first
    scene.move(1, -2350, -120, "Klicke auf Anmelden")
    both, last_x = False, 900
    for i in range(37):
        draws = scene.draws(1 + i / 60)
        assert scene.pos[0] <= last_x
        last_x = scene.pos[0]
        both |= "framea0" in draws and "frameb0" in draws
    assert both, "Übergabe muss zu sehen sein"
    end = play(scene, 1.7, 2.5)
    assert tip(scene, end) == (-2350, -120) and scene.path is None and "trail" not in end
    assert (end["frameb0"].x, end["frameb0"].y, end["frameb0"].w) == (-2560, -180, 2560) and "framea0" not in end
    assert end["frameb3"].x + end["frameb3"].w == 0 and end["frameb1"].y + end["frameb1"].h == 1260


def test_everything_stays_on_its_monitor():
    scene = o.Scene(TWO)
    scene.begin(0, "x", (1910, 1070))
    scene.typing(0.1, "Tippe etwas Langes in dieses Feld hier")
    pad = 9
    d = play(scene, 0.1, 1)["label"]
    assert d.x + d.w - pad <= 1920 and d.y + d.h - pad <= 1080
    scene.look(1, 2)
    for i in range(50):
        d = scene.draws(1 + i / 60).get("scan")
        assert d is None or (d.y >= 0 and d.y + d.h <= 1080 and d.x == 0 and d.w == 1920)


def test_effects_end_by_themselves():
    scene = o.Scene(TWO)
    assert scene.interval() is None
    scene.click(0, 50, 50)
    scene.highlight(0, 10, 10, 300, 60, "Knopf")
    scene.look(0, 1)
    scene.look(0, 2)
    draws = play(scene, 0, 0.4)
    assert {"ripple", "mark0", "mark3", "mark_tag", "scan", "scan_tag"} <= set(draws) and "pointer" not in draws
    assert play(scene, 0.4, 1.5) == {} and scene.interval() is None


def test_end_fades_out_and_sleeps():
    scene = o.Scene(TWO)
    scene.begin(0, "", (5, 5))
    full = play(scene, 0, 1)["pointer"].alpha
    scene.end(1)
    assert 0 < scene.draws(1.2)["pointer"].alpha < full == 255
    assert scene.draws(1.4) == {} and scene.shown is None and not scene.path
    scene.finish_jobs()
    assert scene.interval() is None
    scene.begin(2, "", (7, 7))
    assert tip(scene, play(scene, 2, 2.5)) == (7, 7)


def test_forgotten_end():
    scene = o.Scene(TWO)
    scene.begin(0, "", (5, 5))
    play(scene, 0, 1)
    scene.draws(o.FORGOTTEN + 1)
    assert scene.draws(o.FORGOTTEN + 2) == {}


def test_strange_input():
    scene = o.Scene(TWO)
    scene.highlight(0, 5, 5, 5, 5)
    scene.highlight(0, 9000, 9000, 9100, 9100)
    assert scene.mark is None
    scene.highlight(0, -50000, -50000, 50000, 50000)
    assert scene.mark[0] == (5, 5, 1915, 1075)
    scene.highlight(0, 10, 10, 13, 13)
    scene.look(0, 99)
    play(scene, 0, 2)
    empty = o.Scene([])
    empty.begin(0, "x", (1, 1))
    empty.move(0, 5, 5)
    empty.click(0, 5, 5)
    empty.look(0, 1)
    empty.highlight(0, 1, 1, 50, 50)
    assert play(empty, 0, 1) == {} and empty.path is None


def test_cache_is_limited():
    scene = o.Scene(TWO)
    scene.begin(0, "", (5, 5))
    for i in range(80):
        scene.typing(i, f"Text {i}")
        scene.draws(i + 0.5)
    assert len(scene.cache) <= 48


# ---------- Mitteilung ----------
LONG = ("Heute wird es sonnig bei 7 Grad, am Nachmittag ziehen Wolken auf. Morgen regnet es ab dem Mittag, nimm also "
        "lieber einen Schirm mit. Am Wochenende bleibt es trocken und wird langsam wieder wärmer, viel Spaß!!")


def test_wrap():
    font = o._font(16, False, False)
    rows = o.wrap(LONG, font, 640)
    assert 2 <= len(rows) <= 3 and " ".join(rows) == LONG  # Antworten bis etwa 220 Zeichen passen ganz
    for text in ("x" * 500, "wort " * 300, "a " + "ü" * 220):
        rows = o.wrap(text, font, 300)
        assert len(rows) == 3 and all(font.getlength(row) <= 300 for row in rows) and rows[-1].endswith("…")
    assert o.wrap("", font, 300) == [""] and o.wrap("Hallo", font, 300) == ["Hallo"]


def test_note_sits_at_the_bottom_of_the_mouse_monitor():
    for spot, m in (((-2000, 100), TWO[0]), ((300, 300), TWO[1])):
        scene = o.Scene(TWO)
        scene.note(0, LONG, "info", 2.5, spot)
        d, pad = play(scene, 0, 1)["note"], round(o.NOTE_PAD * m["scale"])
        assert abs(2 * d.x + d.w - 2 * m["left"] - m["width"]) <= 1
        assert abs(d.y + d.h - pad - m["top"] - 0.91 * m["height"]) <= 1


def test_note_works_alone_and_sleeps():
    scene = o.Scene(TWO)
    scene.note(0, "Hallo", "fertig", 2.5, (5, 5))
    draws = play(scene, 0, 1.3)
    assert set(draws) == {"note", "note_text", "note_icon"} and all(d.alpha == 255 for d in draws.values())
    assert draws == scene.draws(1.4) and 0.9 < scene.interval() <= 1  # steht still: kein Bild nötig
    assert scene.draws(2.6)["note"].alpha < 255
    assert scene.draws(2.9) == {} and scene.interval() is None


def test_note_stays_until_it_is_replaced():
    scene = o.Scene(TWO)
    scene.note(0, "", "hoert", None, (5, 5))
    small = play(scene, 0, 500, 2)["note"]
    scene.begin(500, "", (5, 5))
    scene.end(500.5)
    scene.note(501, "Öffne YouTube in Opera auf dem zweiten Monitor", "verstanden", None, (5, 5))
    first = scene.draws(501)["note"]
    assert first.w == small.w and first.alpha == 255  # verwandelt sich, blinkt nicht
    widths = [scene.draws(501 + i / 60)["note"].w for i in range(60)]
    assert widths[-1] > small.w * 1.5 and widths[-1] < max(widths) < widths[-1] * 1.1
    scene.note_end(503)
    scene.note_end(503.1)
    assert scene.draws(503.15) and scene.draws(503.4) == {}


def test_note_input():
    scene = o.Scene(TWO)
    scene.note(0, "", "info", 1, (5, 5))
    assert scene.message is None
    scene.note(0, "a\nb\u202ec" + "x" * 900, "gibtsnicht", 1, (5, 5))
    assert scene.message.kind == "info" and scene.message.text.startswith("a bc") and len(scene.message.text) == 220
    for kind in o.NOTES:
        scene.note(1, "x" * 900, kind, 1, (5, 5))
        play(scene, 1, 1.3)
    empty = o.Scene([])
    empty.note(0, "x", "info", 1, (0, 0))
    empty.note_end(1)
    assert empty.draws(1) == {}


# ---------- Bilder ----------
@pytest.mark.parametrize("s", [1.0, 1.25, 1.5, 2.0])
def test_images_are_premultiplied(s):
    for sprite in (o.pointer(s), o.pointer(s, True), o.ripple(s), o.scan(800, s), o.pill(s, "Hallo", "Jarvis", True),
                   o.note_card(s, True, 400, 120), o.note_text(s, "Hallo", 300), *(o.note_icon(s, k) for k in o.NOTES),
                   *(p[0] for p in o.strips(300, 200, s, True)), *(p[0] for p in o.strips(300, 200, s, False))):
        p = sprite.pixels
        assert p.dtype == np.uint8 and p.flags.c_contiguous and p.shape[2] == 4 and p.shape[0] % sprite.height == 0
        assert (p[..., :3].max(-1).astype(int) <= p[..., 3].astype(int) + 1).all()


def test_pointer_tip_is_the_hot_spot():
    for s in (1.25, 1.875, 2.5):
        hot, body = o.pointer_hot(s), o.pointer(s, True)
        solid = np.argwhere(body.pixels[..., 3] > 225)
        assert abs(solid.sum(1).min() / 2 - hot) <= 3 * s  # nur der dunkle Rand steht über


@pytest.mark.parametrize("background", [0, 255])
def test_pointer_is_visible(background):
    p = o.pointer(1.0).pixels[:o.pointer(1.0).width].astype(int)
    seen = p[..., :3] + background * (255 - p[..., 3:]) // 255
    assert (abs(seen - background).max(-1) > 90).sum() > 350


# ---------- Hülle ----------
def test_overlay_does_nothing_elsewhere(monkeypatch):
    monkeypatch.setattr(o, "WINDOWS", False)
    for overlay in (o.Overlay(), o.Overlay(enabled=False)):
        start = time.perf_counter()
        overlay.begin("x")
        overlay.move(5, 5, "y")
        overlay.move(None, "quatsch")
        overlay.click(1, 1)
        overlay.typing()
        overlay.highlight(1, 2, 3, 4)
        overlay.look(1)
        overlay.note("x", "fertig", None)
        overlay.note_end()
        overlay.end()
        overlay.close()
        assert time.perf_counter() - start < 0.2 and overlay._thread is None
    assert o.monitors() == [] and o.monitor_at(1, 1) == {}
