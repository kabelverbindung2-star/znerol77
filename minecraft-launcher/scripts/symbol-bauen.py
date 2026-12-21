"""Baut das Programm-Symbol (build/icon.png, build/icon.ico) und das Installer-Bild (build/installerSidebar.bmp).
Aufruf: python3 scripts/symbol-bauen.py (braucht Pillow). Eigenes Motiv: Erdblock mit Spitzhacke auf Himmel."""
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


def motiv(groesse):
    bild = hintergrund(groesse, groesse, int(groesse * 0.22))
    d = ImageDraw.Draw(bild)
    p = groesse // 64
    wolke(d, int(groesse * 0.12), int(groesse * 0.13), p * 2)
    wolke(d, int(groesse * 0.64), int(groesse * 0.2), p * 2)
    # Schatten unter dem Block
    schatten = Image.new('RGBA', bild.size, (0, 0, 0, 0))
    ImageDraw.Draw(schatten).ellipse([groesse * 0.2, groesse * 0.8, groesse * 0.8, groesse * 0.9], fill=(0, 30, 80, 120))
    bild.alpha_composite(schatten.filter(ImageFilter.GaussianBlur(groesse * 0.03)))
    block(bild, groesse // 2, int(groesse * 0.42), int(groesse * 0.29), int(groesse * 0.165), int(groesse * 0.33))
    spitzhacke(bild, int(groesse * 0.5), int(groesse * 0.47), int(groesse * 0.028))
    # Ecken wieder durchsichtig
    maske = Image.new('L', bild.size, 0)
    ImageDraw.Draw(maske).rounded_rectangle([0, 0, groesse - 1, groesse - 1], radius=int(groesse * 0.22), fill=255)
    bild.putalpha(Image.composite(bild.getchannel('A'), Image.new('L', bild.size, 0), maske))
    return bild


def main():
    ZIEL.mkdir(exist_ok=True)
    gross = motiv(N)
    gross.resize((512, 512), Image.LANCZOS).save(ZIEL / 'icon.png')
    gross.resize((256, 256), Image.LANCZOS).save(ZIEL.parent / 'src' / 'renderer' / 'src' / 'bilder' / 'block.png')
    gross.resize((256, 256), Image.LANCZOS).save(ZIEL / 'icon.ico', sizes=[(s, s) for s in (16, 24, 32, 48, 64, 128, 256)])
    # Installer-Seitenbild (164 x 314)
    seite = hintergrund(164, 314, 0)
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
