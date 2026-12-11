# Prüfbericht Ton / Untertitel / Text – vorschau2.mp4 (Stand 11.12.2026)
Methode: ffmpeg ebur128/astats/volumedetect, Stem-Regression mix ≈ a·stimme + b·musik + c·sfx in 100-ms-Fenstern (Versatz 0 Samples), Hüllkurve stimme.wav (20 ms, Schwelle −35 dB unter Max.), Nachbau der Chunk- und Wortlogik aus Subtitles.tsx. Wort-Ist-Zeiten sind ein **Schätzwert** (Buchstaben-proportional innerhalb gemessener Sprechsegmente, ca. ±0,2 s).

## 1. Ton – überwiegend OK
- Lautheit Mix: **−14,3 LUFS integriert**, LRA 2,1 LU, **True Peak −1,5 dBTP**, RMS −16,7 dB. 0 geclippte Samples (Peak count 2, Flat factor 0). Videoton identisch (−14,4 LUFS, Versatz 0 ms zu mix.wav). → OK für Shorts (−14 LUFS / ≤ −1 dBTP).
- Stimme vs. Musik: Musik während Sprache Median **−53,5 dBFS** (p90 −41,3), Stimme −16,6 → Abstand **Median 36 dB, p10 22 dB**. Ducking ca. 11 dB (Musik in Pausen −43 dBFS). Ziel ≥ 12 dB klar erfüllt.
- [NIEDRIG] Musik ist insgesamt sehr leise (auch in Pausen ca. 27 dB unter der Stimme) und dürfte am Handy kaum zu hören sein. Vorschlag: Musik in Pausen um +6…8 dB anheben; das Ducking beibehalten.
- [MITTEL] Die SFX-Fläche liegt unter der Sprache zu laut: **9,2–12,6 s** (s5 „Major Meredith … Maschinengewehren“) SFX −19,9 dB vs. Stimme −16,8 dB (**nur 3 dB Abstand**). Bei 10,6–10,8 s und 12,3 s liegt die SFX sogar über der Stimme. Im Sprachband 1–4 kHz nur 8,5 dB Abstand, unter 250 Hz −1,7 dB. Ähnlich bei **27,5–30,7 s** (s10/s11): SFX ~5 dB unter der Stimme, 1–4 kHz −8,4 dB. Vorschlag: SFX unter Sprache um 6–8 dB absenken oder an der Stimme ducken, dazu ein Low-Cut/Low-Shelf auf der Fahrzeugfläche.
- [NIEDRIG] Einzelne SFX-Spitzen über der Stimme: 35,3–35,4 s (+4 bis +21 dB im 100-ms-Fenster, am Wortende „Armee.“, im Band 250–1000 Hz gleichauf) und 30,6 s. Prüfen, ob das gewollt ist.

## 2. Synchronität
- Satzstarts aus timing.json gegen die gemessenen Sprech-Einsätze: Abweichung **0,01–0,07 s bei allen 12 Sätzen** (z. B. s1 0,35/0,42; s9 21,70/21,76; s12 34,11/34,14). → OK.
- 84 Untertitel-Wörter, Median-Abweichung 0,06 s. 18 Wörter liegen > 0,3 s daneben. Ursache: Zahlen werden nach Ziffern gewichtet, gesprochen sind sie aber lang.
  - [HOCH] **s1, 0,7–3,3 s:** „1932“ hat nur 4 Zeichen Gewicht, „Neunzehnhundertzweiunddreißig“ dauert aber ca. 1,6 s. Deshalb erscheinen „hat“ **−1,30 s**, „Australien“ −1,19, „einen“ −0,84, „Krieg“ −0,67 und „verloren.“ −0,49 s zu früh. Die Hüllkurve bestätigt das: ein Einbruch bei ca. 2,1–2,3 s, also erst dann „hat“.
  - [MITTEL] **s11, 30,5–33,2 s:** „Kopfprämien:“ +0,49 s zu spät, „57.034“ **+0,77 s zu spät** (gesprochen ab ~31,02 s), „in nur … Monaten.“ −0,36 bis −0,42 s zu früh.
  - [MITTEL] **s9, 23,3–25,2 s:** „986“ **+0,76 s zu spät** (gesprochen ~23,30 s, Untertitel 24,05 s; die Karte bei 23,30 s passt dagegen genau). „Für“ −0,32 s.
  - [NIEDRIG] s3 „Emus … die“ −0,31 bis −0,45 s (5,6–6,8 s); s8 „durch“ −0,36 s (20,3 s).
  - Vorschlag: In Subtitles.tsx statt `l.sub` den gesprochenen Text gewichten, also Zahlwörter im Feld „text“ nach Länge gewichten und auf Sub-Wörter abbilden. Alternativ ein optionales Gewicht je Zahl, z. B. „1932“ → 29. Besser wären echte Wortzeiten (Forced Alignment) oder die Sprechpausen aus der Hüllkurve als Anker (s5, s8, s9, s10, s11, s12 haben messbare Pausen).
- Karten: 986 (23,30 s) und 2 MGs (11,55 s) sitzen auf dem Wort. 20.000 kommt ca. 0,4 s nach dem gesprochenen „Zwanzigtausend“ (5,24 s), 57.034 ca. 0,3 s davor. → akzeptabel.

## 3. Lesbarkeit
- 39 Einblendungen, Zeichen/s 5,4–23,1 (Median ~13). Die Spitzen liegen bei „Dann klemmte das“ (23,1 cps, 16,48 s), „Die Bauern riefen“ (22,5 cps, 8,06 s) und „Aber nicht die“ (21,0 cps, 35,61 s). Die Wörter erscheinen synchron zur Sprache, daher vertretbar.
- [MITTEL] Standzeit unter 0,5 s bei 3 Einblendungen: „Mit 2“ **0,35 s** (11,21 s), „ab.“ **0,35 s** (27,87 s), „über die“ **0,46 s** (6,24 s). Vorschlag: „Mit 2 Maschinengewehren.“ als eine Einblendung (Längenlimit 17 → ~24 Zeichen), „Die Armee zog ab.“ zusammenlassen und eine Mindeststandzeit von 0,5 s im Code erzwingen.
- Rechtschreibung/Grammatik der Untertitel und Karten: fehlerfrei. Anführungszeichen „…“ korrekt, Umlaute und „„ ““ sind in der Luckiest-Schrift vorhanden.
- [NIEDRIG] Das Zeichen „≈“ (Karte „≈ 10 SCHUSS PRO EMU“, 23,3–27,0 s) fehlt in luckiest-guy-latin (fontTools-Prüfung). Im Frame bei 25,5 s wird es in einer dünnen Ersatzschrift ohne Kontur gerendert. Vorschlag: „CA. 10 SCHUSS PRO EMU“ oder „~10“.
- Zahlenformat: 20.000 / 10.000 / 57.034 mit Tausenderpunkt, 986 und 1932 (Jahreszahl) ohne. → korrekt.

## 4. Fakten und Abweichungen Sprechertext/Untertitel
- Gegen quellen.md belegt: 1932, ca. 20.000 Emus, Meredith, 2 MGs, 10.000 Schuss, Ladehemmung, 986 „laut Major“, ~10 Schuss/Emu (9.860/986 = 10,0), Abzug der Armee, 57.034 in 6 Monaten. → OK.
- [MITTEL] **s11 (31,0 s):** gesprochen „Siebenundfünfzigtausend Stück“, Untertitel und Karte „57.034“; außerdem fehlt „Stück“ im Untertitel. Vorschlag: gesprochen „siebenundfünfzigtausendvierunddreißig“ oder Untertitel „57.000“. Die Karte kann 57.034 behalten.
- [NIEDRIG] **s8 (18–21,5 s):** gesprochen „Der Major sagte: … Maschinengewehre …“, Untertitel „Der Major: „… MG-Feuer …“". Die Wortwahl weicht ab, und eine nur sinngemäße Übersetzung steht in Zitatzeichen. Vorschlag: Untertitel an den gesprochenen Text angleichen („Maschinengewehre“ passt nicht in 17 Zeichen, daher „MGs“) oder Anführungszeichen weglassen.
- [NIEDRIG] s9: gesprochen „Nach fünf Wochen: laut Major …“, Untertitel „Nach 5 Wochen, laut Major: …“. Die Satzzeichen sind verschoben, der Inhalt ist gleich. Die Angabe „fünf Wochen“ ist **in quellen.md nicht belegt** (dort steht nur das Ende am 10.12.1932). Bitte belegen oder auf „Nach Wochen“ ändern.
- [NIEDRIG] s7 „Dann klemmte das Gewehr“: Die Quelle spricht von einer Ladehemmung des MG. Vorschlag: „Dann klemmte das MG.“
- [INFO] s10→s11 „Und dann? Die Bauern bekamen Kopfprämien“ legt eine direkte Abfolge nahe. Die 57.034 stammen aber laut quellen.md aus 1934, und das Prämiensystem gab es teils schon vorher. Für ein Short ist die Vereinfachung vertretbar. Gleiches gilt für den Schluss („nicht die Bauern“), der in quellen.md als Vereinfachung vermerkt ist.
- Alle übrigen Sätze (s2–s4, s5, s6, s10, s12): Sprechertext und Untertitel stimmen überein.

## Prioritäten
1. Wort-Timing bei Zahlen korrigieren (s1, s9, s11). 2. SFX unter s5 und s10/s11 absenken. 3. 57.034 gesprochen und im Untertitel angleichen. 4. Einblendungen unter 0,5 s zusammenlegen. 5. Das Zeichen „≈“ ersetzen.
