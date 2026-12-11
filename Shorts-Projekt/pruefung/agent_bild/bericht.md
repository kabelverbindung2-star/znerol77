# Bildprüfung vorschau2.mp4 (1080x1920, 30 fps, 37,87 s)

Methode: 38 Einzelbilder (1/s) nach `frames/`, Kontaktbögen `bogen0-4.png`, Detailstreifen `z1-3.png`, `c1-2.png`;
`tools/analyse.py`; eigene Messung `mess.py` → `mess.txt` (4 Bilder/s: Luma, Sättigung, Untertitel-Box, Anteil Emu-Blau in der Textbox).

## Globale Messwerte (analyse.py) – alle im Zielbereich
Helligkeit 129,6 (115–175), Kontrast 51,3 (42–75), Sättigung 0,585 (0,45–0,78), Umrissdichte 0,023 (0,012–0,08),
Motivwechsel alle 2,23 s, 0 harte Schnitte, 0 % statisch. Umrisslinien sind in allen 38 Bildern vorhanden, keine Brüche gesehen.

## Probleme (nach Schweregrad)

1. **10,6–13,6 s · hoch · Hutkrempe verdeckt Gesicht des Majors.** Die hochgeklappte Seite des Slouch-Huts steht als
   senkrechte Scheibe zwischen Kamera und Gesicht und verdeckt die linke Gesichtshälfte (Bilder 10, 11, 12, 13; z3.png).
   Gerade bei der Einführung „Major Meredith rückte an“ ist das Gesicht nur halb zu sehen.
   → Krempe auf der kameraabgewandten Seite hochklappen (spiegeln, also rechte statt linke Kopfseite) oder Kamera in diesem Abschnitt auf die andere Seite des Majors schwenken.

2. **11,75–12,75 s · hoch · Untertitel „MASCHINENGEWEHREN.“ am Bildrand abgeschnitten.** Gemessene Textbox x = 0–1078 px
   bei 1080 px Breite; „M“ und Punkt werden vom Rand angeschnitten (mg.png).
   → Lange Einzelwörter automatisch auf ≤ 900 px Breite verkleinern (hier etwa 104 → 85 px Schrift) oder die Einblendung mit „2 MGs“ ersetzen wie auf der Info-Karte.

3. **0,25–0,5 s und 2,5 s · mittel · Untertitel liegt auf dem Gesicht des vorderen Emus.** „1932“ verdeckt das linke Auge
   (Textbox y 1060–1258 px, 25–30 % Emu-Blau in der Box), „KRIEG“ liegt auf Stirn/Brauen (19 %). Der Kopf wippt
   genau durch die Untertitelzone (y ≈ 1170–1270 px).
   → Kopf-Wippen in 0–3,5 s so begrenzen, dass der Kopf oberhalb von y ≈ 1050 px bleibt (wie bei 1 s und 3 s),
   oder Kamera-Blickziel in diesem Abschnitt etwa 0,3 m tiefer setzen, damit der Kopf im Bild höher steht.

4. **8,0–8,5 s · mittel · Bauer beim Wort „Die Bauern“ angeschnitten.** Kamera schaut während der Überblendung auf Boden
   und Zaun, vom Bauern sind nur Bein und Arm am rechten Rand sichtbar (Bild 8, z2.png). Ab 8,6 s ist er korrekt im Bild.
   → Kamerafahrt Feld→Bauer etwa 0,4 s früher beginnen oder schneller abschließen, sodass der Bauer bei 8,05 s (Start von s4) vollständig zu sehen ist.

5. **29,3–29,6 s · mittel · Bei „Die Bauern“ ist kein Bauer im Bild.** Leeres Feld mit Zaun (z1.png, Bild 4–5); die Bauern
   laufen erst ab ca. 29,7 s von links ins Bild.
   → Auftritt der Bauern etwa 0,5 s früher starten oder Startposition ca. 1 m weiter rechts ins Bild setzen.

6. **10–13 s, 15 s, 27 s · mittel · Kotflügel des Lastwagens hängen unter dem Rad.** Die grüne Halbscheibe deckt die
   untere statt der oberen Radhälfte ab; das Rad wirkt halb im Boden versunken (Bilder 10, 11, 27; z3.png).
   → Kotflügel-Halbzylinder um 180° drehen (Öffnung nach unten), damit er über dem Rad sitzt.

7. **36,5–37,8 s · mittel · Schlussbild: Bauern am unteren Bildrand angeschnitten.** Bei „…Aber nicht die BAUERN.“ sind
   nur Hüte und Gesichtsoberkanten am unteren Rand zu sehen (Bild 37), in der Zone der Shorts-Bedienelemente (unterste ca. 15 %).
   Die Pointe zeigt die Bauern also kaum.
   → Kamera-Endposition so wählen, dass die Bauerngesichter bei y ≈ 1100–1400 px stehen (Blickziel ca. 0,5 m tiefer bzw. Kamera weniger steil von oben).

8. **14,0–14,5 s · niedrig · Major halb aus dem Bild, Kamera dicht am Führerhaus.** Das Führerhaus füllt das Bild,
   das Gesicht des Majors ist am linken Rand angeschnitten (Bild 14, c1.png rechts). Es handelt sich nur um eine Übergangsphase.
   → In diesem Abschnitt den Kameraabstand zum Führerhaus um ca. 1 m vergrößern.

9. **9,5–10,3 s · niedrig · „Major Meredith“ wird eingeblendet, bevor der Major zu sehen ist.** Bei 10,0 s ist nur der Lastwagen im Bild (z3.png, Bild 1).
   → Major beim Start von s5 (9,55 s) bereits auf der Ladefläche zeigen oder die Fahrt etwa 0,5 s früher beginnen.

10. **12,5–13,25 s · niedrig · Dunkelster Abschnitt.** Luma 103–114 liegt unter dem Zielwert von 115 (Nahaufnahme Ladefläche/MG, Bildmittel der Sekunde 13 = 107).
    → Fülllicht bzw. Umgebungslicht in der Lastwagen-Nahaufnahme um ca. 10 % anheben.

11. **29,9–33 s · niedrig · Hutschatten verdunkelt die Gesichter der Bauern** (rechter Bauer: obere Gesichtshälfte grau, Bild 31).
    → Schattenwurf der Hüte auf die Köpfe abschalten oder das Fülllicht von vorn verstärken.

## Gesichtsausdrücke (alle passend)
Bauer bei „riefen die Armee“ (8,6–9,4 s) wütend mit Faust; Major bei 12–13 s selbstsicher; bei „KLONK / Gewehr“ (16,5–17 s)
erschrocken; Emu bei „wie Panzer“ (18–21 s) mit trotzig gesenkten Brauen; Major bei der Bilanz (22–26 s) bedrückt.
Bei „Die Emus besiegten die Armee“ (34–35 s) schwitzen die Emus ängstlich. Das passt zum folgenden „Aber nicht die Bauern“,
schwächt aber den Sieg. Bei Bedarf den Ausdruck erst ab 35,5 s auf ängstlich wechseln.

## Ohne Befund
Die Info-Karten (1932, 20.000, 2 MGs, KLONK, 986, 57.034, EMUS 1:0) verdecken in keinem Bild ein Gesicht (die KLONK-Karte liegt nur auf der Hutkrone).
Keine schwebenden Körperteile außer den stilisierten Emu-Brauen (bei 4 s mit Abstand über dem Kopf, wirkt gewollt).
