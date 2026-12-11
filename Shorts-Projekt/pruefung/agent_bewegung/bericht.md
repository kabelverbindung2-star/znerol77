# Prüfbericht Bewegung / Kamera / Timing – vorschau2.mp4

**Messung:** 1136 Frames, 30 fps, Graustufen 270x480. `bewegung.csv` enthält die mittlere Bilddifferenz zum Vorframe und die globale Verschiebung (Phasenkorrelation, Abstand 3 Frames und 1 Frame). Gemessen wurde im Band y=145–285. Das obere Drittel war nicht brauchbar, weil dort statische Infokarten (z. B. „1932“, „986 EMUS“) liegen und die Korrelation auf 0 px festhalten. `kamera_soll.csv` ist die Winkelgeschwindigkeit der Blickrichtung (°/Frame). Sie ist aus `cameraKeys`, `sample`, Orbit und Wackeln in Scene.tsx nachgerechnet (`kamera.py`). Bilddifferenz: Median 6,1, p95 19,2. Kamera: Median 0,31 °/f.

## Befunde

**1. Zu harte Schwenks, wirken wie Schnitte (Schweregrad HOCH)**
Kein Motion-Blur, über 10 °/f an 21 Frames, also 300–600 °/s. Die Phasenkorrelation reißt ab (Peak < 0,1), die Bilddifferenz springt auf das 6- bis 8-Fache des Medians. Ursache: Der Blickpunkt `l` springt in einem Segment von ≤ 1 s von fern nach nah. Die Drehung ballt sich am Segmentende, wenn die Kamera nah an das neue Ziel kommt.
- **8,33–8,63 s (Feld → Bauer):** Spitze 20,0 °/f bei 8,47 s, Diff 47,5 (f255). Segment `T.bauern-0.3` → `T.bauern+0.7`.
  Vorschlag: `T.bauern-0.3` auf `-0.5` und `T.bauern+0.7` auf `+0.9` verschieben. Dazu einen Zwischenkey bei `T.bauern+0.3` mit `l` schon auf dem Bauern ([6.95,1.45,-1.15]) und `p` auf halber Höhe (ca. [4,4.5,1]). So passiert erst die Drehung, dann die Fahrt.
- **16,73–16,97 s (Jagd → Ladehemmung):** Spitze 20,2 °/f bei 16,87 s. Dazu ein abrupter Stopp: 6,1 → 1,1 → 0,3 °/f in 2 Frames (16,97–17,03), die Beschleunigung liegt bei 5 °/f². Das ist die härteste Stelle im Video.
  Vorschlag: `T.jam-0.15` auf `-0.35` und `T.jam+0.5` auf `+0.65` verschieben. Zusätzlich einen Zwischenkey bei `T.jam+0.2` mit `l` = [-5.95,2.45,5], damit die Drehung früher passiert.
- **17,77–18,07 s (Ladehemmung → „wie Panzer“):** Spitze 18,8 °/f bei 17,93 s. Zusammen mit Punkt 2 bleiben dazwischen nur 0,45 s Ruhe (17,00–17,45). Wahrgenommen wird das als zwei Schnitte in 1,1 s.
  Vorschlag: `T.panzer+0.65` auf `+0.95` verschieben und einen Zwischenkey bei `T.panzer+0.2` mit `l` schon auf dem Emu ([9.0,1.65,0.2]) setzen.
- **9,63–9,87 s (Bauer → LKW), Schweregrad MITTEL:** Spitze 15,0 °/f bei 9,77 s.
  Vorschlag: `T.truck-0.1` auf `-0.35` und `T.truck+0.9` auf `+1.1` verschieben.

**2. Jagd-Schwenk 14,33–15,0 s (Schweregrad NIEDRIG):** Spitze 6,8 °/f bei 14,57 s, das gewollte Wackeln liegt darüber. Für das Tempo ok. Optional `T.jagd+1.0` auf `+1.2` verschieben.

**3. Ruckler (> 3x lokaler Median):** Nur einer, bei 35,00 s (f1050): Diff 5,81 bei lokalem Median 1,62. Er kommt nicht von der Kamera (0,07 °/f), sondern davon, dass der Untertitel von „DIE EMUS BESIEGTEN“ auf „DIE“ zurückspringt. Für die Bewegung unkritisch. Ein weiches Ein- und Ausblenden der Untertitel würde ihn beseitigen (Text-Agent). Sonst gibt es keine Einzelframe-Sprünge.

**4. Fast statische Phasen (Bild < 1 px/f und Kamera < 0,15 °/f):** Keine Phase ist länger als 1,5 s. Knapp darunter liegen:
- 1,07–2,07 s (1,0 s) und 3,10–4,53 s (1,43 s). Die ganze Hook-Szene von 0 bis 4,5 s kommt nur auf etwa 0,06 °/f und 0,01–0,03 Einheiten/f; das Bild bewegt sich nur durch die Animation. Für „virales Tempo“ ist der Einstieg zu ruhig (MITTEL).
  Vorschlag: Start-`p` weiter zurück, ca. [1.6,2.4,3.0], damit das Ranfahren etwa doppelt so schnell wird. Den Punch-in bei „Gegen Vögel“ (`T.vogel-0.15` → `+0.5`) auf `-0.1` → `+0.3` straffen.
- 19,03–20,07 s (Panzer-Emu, 1,07 s) und 34,83–35,90 s (Face-off, 1,1 s): Diese sind ok und gewollt; Figur und Funken bewegen sich.

**5. Ungewolltes Wackeln:** Keins gefunden. Die zweite Ableitung der Kamera liegt im Median bei 0,176 im gewollten Fenster (s6 bis s7, 14,30–17,62 s) und bei 0,008 außerhalb. Der Code wackelt nur in 14,30–16,78 s, also innerhalb des Fensters. Wechselnde 1-Frame-Verschiebungen im Bild gibt es nur in den schnellen Schwenks aus Punkt 1. Dort ist es Messaliasing der Phasenkorrelation, kein Wackeln. Der Dauer-Orbit ist niederfrequent und unauffällig.

## Timing: Motivwechsel (Spitze der Drehung) gegen Satzanfang

| Satz | Start | Spitze des Wechsels | Δ | Bewertung |
|---|---|---|---|---|
| s2 | 3,94 | Punch-in 3,79–4,44 (schwach) | ~0 | ok, aber schwach |
| s3 | 5,25 | 5,43 (1,5 °/f, weich) | +0,18 | ok |
| s4 | 8,06 | 8,47 | +0,41 | ok, aber zu hart (Punkt 1) |
| s5 | 9,55 | 9,77 | +0,22 | ok, aber hart |
| s6 | 14,30 | 14,57 | +0,27 | ok |
| s7 | 16,48 | 16,87 | +0,39 | ok, aber zu hart |
| s8 | 17,97 | 17,93 | −0,04 | ok, aber zu hart |
| s9 | 21,70 | 21,75 (2,7 °/f, weich) | +0,05 | sehr gut |
| s10 | 27,10 | weiche Fahrt ab 26,8; Schwenk auf die Emus 28,13 | +1,03 | ok, weil bewusst auf „Und dann?“ (T.unddann = 28,10) gelegt |
| s11 | 29,10 | 29,52 (3,6 °/f) | +0,43 | ok |
| s12 | 34,11 | 34,25 (0,6 °/f, weich) | +0,14 | ok |

Alle Wechsel liegen im Fenster von ±0,6 s. Die einzige Ausnahme ist s10, und die ist begründet. Am Timing muss nichts korrigiert werden. Zu korrigieren ist die Härte der Übergänge bei s4, s5, s7 und s8. Wenn die Keys wie vorgeschlagen verschoben werden, wandern die Spitzen um höchstens etwa +0,15 s und bleiben im Fenster.

Dateien: `bewegung.csv`, `kamera_soll.csv`, `messen.py`, `kamera.py`, `ana.py`, `frames/`
