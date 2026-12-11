# Stil-Regeln für das Short

**Vorbilder:** Der Ordner `vorbilder/` war leer, daher konnten keine Regeln aus echten Vorbildern gemessen werden.
Die Zielwerte in `tools/zielwerte_standard.json` sind **Annahmen** für den Stil „virale Wusstest-du-3D-Cartoon-Shorts“.
Sobald Videos in `vorbilder/` liegen, leitet `python3 tools/vergleich.py <video>` die Zielwerte automatisch aus ihnen ab (p10–p90 je Messgröße).

## Bild
- Toon-Shading mit 3 harten Stufen, schwarze Umrisslinien (Inverted Hull, ~5–8 px bei 1080p, mit Entfernung dünner)
- Satte Farben: Ø-Sättigung 0,45–0,78; Helligkeit (Luma) 115–175; Kontrast (Luma-Std) 42–75
- Warmes Führungslicht, kühle Schatten – gemessen im Grautest (`tools/lichttest.py`): Licht R−B > +12, Schatten R−B < −5
- Atmosphärischer Nebel für Tiefe statt echter Tiefenunschärfe

## Bewegung
- Keine harten Schnitte: eine durchgehende Kamerafahrt (monotone Hermite-Spline, kein Überschwingen)
- Neues Motiv alle ~1,5–4 s; Kamera ist nie ganz statisch (Anteil statischer Frames < 15 %)

## Skript
- Hook (Paradox) → Steigerung → Erklärung → Twist; kurze Sätze; Deutsch
- Untertitel: Luckiest Guy, 104 px, weiß mit 16 px schwarzem Rand, Schlüsselwörter gelb, max. 3 Wörter je Einblendung, Wort-für-Wort-Aufdeckung

## Ton
- Stimme: Piper TTS, Thorsten-Stimme (Datensatz CC0)
- Musik & Geräusche: komplett selbst synthetisiert (`tools/audio.py`), keine fremden Samples
- Endmischung −14 LUFS, True Peak −1,5 dBFS, Musik per Sidechain unter die Stimme geduckt
