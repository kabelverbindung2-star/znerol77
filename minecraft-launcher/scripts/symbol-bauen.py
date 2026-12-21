"""Baut das Programm-Symbol (build/icon.png, build/icon.ico) und das Installer-Bild (build/installerSidebar.bmp).
Aufruf: python3 scripts/symbol-bauen.py (braucht Pillow). Motiv: das Zeichen für Sulfat (SO4 2-)."""
import random
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ZIEL = Path(__file__).resolve().parent.parent / 'build'
N = 1024
rnd = random.Random(77)


def mischen(a, b, t):
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))


def dunkler(c, f):
    return tuple(max(0, min(255, round(x * f))) for x in c)


def hintergrund(w, h, radius):
    bild = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    farbe = Image.new('RGBA', (w, h))
    d = ImageDraw.Draw(farbe)
    oben, unten = (92, 190, 255), (26, 96, 196)
    for y in range(h):
        d.line([(0, y), (w, y)], fill=mischen(oben, unten, y / h) + (255,))
    # weicher heller Schein hinter dem Block
    schein = Image.new('L', (w, h), 0)
    ImageDraw.Draw(schein).ellipse([w * 0.18, h * 0.14, w * 0.82, h * 0.78], fill=110)
    schein = schein.filter(ImageFilter.GaussianBlur(w * 0.09))
    farbe = Image.composite(Image.new('RGBA', (w, h), (255, 255, 255, 255)), farbe, schein)
    maske = Image.new('L', (w, h), 0)
    ImageDraw.Draw(maske).rounded_rectangle([0, 0, w - 1, h - 1], radius=radius, fill=255)
    bild.paste(farbe, (0, 0), maske)
    return bild


def wolke(d, x, y, p):
    for dx, dy in [(0, 1), (1, 0), (1, 1), (2, 0), (2, 1), (3, 1), (-1, 1), (4, 1)]:
        d.rectangle([x + dx * p, y + dy * p, x + (dx + 1) * p - 1, y + (dy + 1) * p - 1], fill=(255, 255, 255, 200))


def block(bild, cx, cy, w, h, tiefe):
    d = ImageDraw.Draw(bild)
    gras = [(104, 196, 64), (92, 178, 54), (120, 210, 78), (84, 165, 48), (110, 190, 60)]
    erde = [(134, 96, 67), (121, 85, 58), (150, 108, 76), (108, 76, 52), (140, 100, 70)]
    oben = (cx, cy - h)
    rechts = (cx + w, cy)
    unten = (cx, cy + h)
    links = (cx - w, cy)

    def punkt(o, a, b, u, v):
        return (o[0] + a[0] * u + b[0] * v, o[1] + a[1] * u + b[1] * v)

    def flaeche(o, a, b, farbe_von):
        for i in range(16):
            for j in range(16):
                ecken = [punkt(o, a, b, i / 16, j / 16), punkt(o, a, b, (i + 1) / 16, j / 16),
                         punkt(o, a, b, (i + 1) / 16, (j + 1) / 16), punkt(o, a, b, i / 16, (j + 1) / 16)]
                d.polygon(ecken, fill=farbe_von(i, j))

    # Deckel
    flaeche(oben, (rechts[0] - oben[0], rechts[1] - oben[1]), (links[0] - oben[0], links[1] - oben[1]),
            lambda i, j: rnd.choice(gras))
    # Seiten: oben Gras, das unregelmäßig herunterhängt, darunter Erde
    rand = [rnd.choice([2, 3, 3, 4]) for _ in range(16)]
    for o, a, f in [(links, (unten[0] - links[0], unten[1] - links[1]), 0.86),
                    (unten, (rechts[0] - unten[0], rechts[1] - unten[1]), 0.66)]:
        flaeche(o, a, (0, tiefe), lambda i, j: dunkler(rnd.choice(gras) if j < rand[i] else rnd.choice(erde), f))
    # Kanten etwas betonen
    d.line([links, unten, rechts], fill=(255, 255, 255, 70), width=max(1, w // 90))
    d.line([unten, (unten[0], unten[1] + tiefe)], fill=(0, 0, 0, 60), width=max(1, w // 90))


def spitzhacke(bild, x0, y0, p):
    d = ImageDraw.Draw(bild)
    zellen = {}
    for t in range(10):  # Stiel von unten links nach oben rechts
        zellen[(2 + t, 13 - t)] = 'stiel'
    for k in range(-5, 6):  # Kopf: gebogen, quer zum Stiel
        s = round(k * k / 9)
        for dick in (0, 1):
            zellen[(10 + k - s - dick, 4 + k + s - dick)] = 'kopf'
    farben = {'stiel': [(122, 82, 46), (150, 104, 60)], 'kopf': [(250, 204, 70), (255, 226, 120)]}
    rand = set()
    for (x, y) in zellen:
        for dx in (-1, 0, 1):
            for dy in (-1, 0, 1):
                if (x + dx, y + dy) not in zellen:
                    rand.add((x + dx, y + dy))
    for (x, y) in rand:
        d.rectangle([x0 + x * p, y0 + y * p, x0 + (x + 1) * p - 1, y0 + (y + 1) * p - 1], fill=(40, 28, 20, 255))
    for (x, y), art in zellen.items():
        c = farben[art][(x + y) % 2]
        d.rectangle([x0 + x * p, y0 + y * p, x0 + (x + 1) * p - 1, y0 + (y + 1) * p - 1], fill=c + (255,))


def verlauf(w, h, a, b):
    """Diagonaler Farbverlauf von a (oben links) nach b (unten rechts)."""
    klein = Image.new('RGB', (64, 64))
    for y in range(64):
        for x in range(64):
            klein.putpixel((x, y), mischen(a, b, (x + y) / 126))
    return klein.resize((w, h), Image.BICUBIC).convert('RGBA')


def motiv(groesse):
    """Das Zeichen für Sulfat (SO4 2-) auf einer Kachel mit Farbverlauf."""
    g = groesse
    farbe = verlauf(g, g, (123, 47, 247), (31, 182, 255))
    # weicher heller Schein oben links
    schein = Image.new('L', (g, g), 0)
    ImageDraw.Draw(schein).ellipse([-g * 0.2, -g * 0.3, g * 0.75, g * 0.55], fill=90)
    farbe = Image.composite(Image.new('RGBA', (g, g), (255, 255, 255, 255)), farbe, schein.filter(ImageFilter.GaussianBlur(g * 0.12)))
    fett = '/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf'
    gross = ImageFont.truetype(fett, int(g * 0.34))
    klein = ImageFont.truetype(fett, int(g * 0.175))
    d0 = ImageDraw.Draw(farbe)
    b_so = d0.textlength('SO', font=gross)
    b_hoch = max(d0.textlength('4', font=klein), d0.textlength('2\u2212', font=klein))
    x = (g - (b_so + g * 0.01 + b_hoch)) / 2
    y = g * 0.30
    teile = [('SO', gross, (x, y), (255, 255, 255)),
             ('4', klein, (x + b_so + g * 0.01, y + g * 0.235), (255, 255, 255)),
             ('2\u2212', klein, (x + b_so + g * 0.01, y - g * 0.05), (255, 222, 89))]
    # Schatten
    schatten = Image.new('RGBA', (g, g), (0, 0, 0, 0))
    ds = ImageDraw.Draw(schatten)
    for text, f, (tx, ty), _ in teile:
        ds.text((tx + g * 0.012, ty + g * 0.02), text, font=f, fill=(20, 0, 60, 150))
    farbe.alpha_composite(schatten.filter(ImageFilter.GaussianBlur(g * 0.015)))
    d = ImageDraw.Draw(farbe)
    for text, f, pos, c in teile:
        d.text(pos, text, font=f, fill=c + (255,))
    maske = Image.new('L', (g, g), 0)
    ImageDraw.Draw(maske).rounded_rectangle([0, 0, g - 1, g - 1], radius=int(g * 0.22), fill=255)
    bild = Image.new('RGBA', (g, g), (0, 0, 0, 0))
    bild.paste(farbe, (0, 0), maske)
    return bild


def main():
    ZIEL.mkdir(exist_ok=True)
    gross = motiv(N)
    gross.resize((512, 512), Image.LANCZOS).save(ZIEL / 'icon.png')
    gross.resize((256, 256), Image.LANCZOS).save(ZIEL.parent / 'src' / 'renderer' / 'src' / 'bilder' / 'block.png')
    gross.resize((256, 256), Image.LANCZOS).save(ZIEL / 'icon.ico', sizes=[(s, s) for s in (16, 24, 32, 48, 64, 128, 256)])
    # Installer-Seitenbild (164 x 314)
    seite = verlauf(164, 314, (123, 47, 247), (31, 182, 255))
    symbol = gross.resize((132, 132), Image.LANCZOS)
    seite.alpha_composite(symbol, (16, 40))
    d = ImageDraw.Draw(seite)
    fett = '/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf'
    for text, y, gr in [('znerol77', 200, 26), ('Launcher', 236, 18)]:
        f = ImageFont.truetype(fett, gr)
        b = d.textlength(text, font=f)
        d.text(((164 - b) / 2 + 1, y + 1), text, font=f, fill=(0, 40, 90))
        d.text(((164 - b) / 2, y), text, font=f, fill=(255, 255, 255))
    seite.convert('RGB').save(ZIEL / 'installerSidebar.bmp')
    print('fertig')


if __name__ == '__main__':
    main()
