# Jarvis

Sprachassistent für Windows 10/11: Sag „Jarvis, öffne Opera“ oder gib ihm ganze Aufgaben. Das Denken übernimmt Claude,
Zuhören und Sprechen laufen auf dem eigenen PC.

## Einrichten

1. Im Startmenü **PowerShell** öffnen, diese Zeile einfügen und Enter drücken:

   ```powershell
   iwr -UseBasicParsing https://raw.githubusercontent.com/kabelverbindung2-star/znerol77/refs/heads/claude/wonderful-franklin-zw36tq/jarvis/JARVIS-INSTALLIEREN.cmd -OutFile $env:TEMP\j.cmd; & $env:TEMP\j.cmd
   ```

   Oder `JARVIS-INSTALLIEREN.cmd` im Windows-Explorer doppelklicken (in der Claude-App zeigt das nur den Text). Sie holt die neueste getestete Version, installiert Python und Claude Code,
   falls sie fehlen, und lädt einmalig etwa 560 MB Sprachmodelle. (Alternativ diesen Ordner laden und `install.cmd`
   starten.) Jarvis liegt danach in `%LOCALAPPDATA%\Jarvis\programm`.
2. Im Browser mit dem Claude-Konto anmelden.
3. Fertig. Jarvis läuft und startet ab jetzt **unsichtbar mit Windows**. Er sagt „Ich bin bereit“ und hat ein Symbol
   neben der Uhr (Fenster zeigen, Mikrofon, Beenden). Abschalten: Haken bei „Mit Windows starten“ wegnehmen.

Fenster holen: „Jarvis, zeig dich“, Symbol anklicken oder **Jarvis** auf dem Desktop starten. „Versteck dich“ oder X macht
es wieder unsichtbar. Braucht er eine Erlaubnis, erscheint er kurz von selbst.

## Updates

Jarvis sucht nach dem Start und danach alle 30 Minuten nach einer neuen Version, lädt sie im Hintergrund und startet neu,
wenn er gerade nichts tut. Er nimmt nur Versionen dieses Branches, deren Windows-Test bestanden ist. Startet eine neue
Version nicht, holt er die alte zurück. Sofort: „Jarvis, update dich“. Abschalten: Haken bei „Updates“.

## Benutzen

- Reagiert er nicht auf dich: **Stimme anlernen** drücken und dreimal „Jarvis“ sagen.
- Bewegt sich der Kern in der Mitte beim Reden, kommt Ton an. Sonst in den Einstellungen (Regler oben rechts) ein anderes
  Mikrofon wählen. Unter „Gehört“ steht, was er verstanden hat.
- „Jarvis“ englisch aussprechen, dann den Befehl: „Jarvis, öffne Discord“. Tippen geht auch.
- Er redet nicht, er macht. Kurze Hinweise erscheinen unten am Bildschirm. Wer seine Stimme will: Einstellungen, „Vorlesen“.
- Nach einem Auftrag hört er 8 Sekunden ohne „Jarvis“ weiter zu.
- **Strg+Alt+J:** zuhören ohne „Jarvis“. Arbeitet er gerade, stoppt die Taste ihn.
- **Stopp:** Knopf im Fenster, „Jarvis, stopp“ oder die Maus in eine Bildschirmecke schieben.
- Fragen beantworten: Knopf oder „Ja, erlauben“ / „Nein“. Ohne Antwort gilt nach 90 Sekunden Nein.

### Anleitungen erledigen lassen

Chat oder Anleitung nach vorn holen und sagen: „Jarvis, ich verstehe nicht, was ich machen muss, mach du das“. Claude liest
das Fenster und erledigt die Schritte. Passwörter, Geld und unklare Befehle lässt er aus. Nur sichtbarer Text zählt, also
zur richtigen Stelle scrollen.

## Sehen, was er macht

Benutzt er Maus oder Tastatur, geht sein Fenster weg, und der leuchtende **Jarvis-Zeiger** fliegt dorthin, wo er etwas tut.
Der Monitor, auf dem er arbeitet, bekommt einen Leuchtrahmen. Auf Bildern für Claude ist beides nicht zu sehen (ab Windows
10 Version 2004). Startmenü und Spiele im Vollbild können den Zeiger verdecken.

## Was er darf

| Ohne Frage | Fragt einmal pro Auftrag, oder nie mehr mit „Immer erlauben“ | Fragt jedes Mal | Gesperrt |
|---|---|---|---|
| Programme und Webseiten öffnen, Musik, Fenster wechseln und schließen | Bildschirm sehen, Maus, Tastatur | PowerShell-Befehle, Windows-Suche/Explorer, Senden- und Löschen-Knöpfe, Enter in Chat- und Mailprogrammen | Fenster von Banken, Bezahlseiten und Passwort-Managern, Kaufen-Knöpfe, Passwortfelder, Tippen in Terminals, das eigene Fenster |

Das steht fest im Code (`jarvis/tools.py`, `jarvis/safety.py`). **Grenze:** Die Sperren erkennen Fenster am Titel und
Knöpfe am Namen. Eine unbekannte Bank oder ein Programm, das seine Knöpfe nicht preisgibt, rutscht durch. Außerdem kann
ein erlaubter PowerShell-Befehl alles, deshalb den angezeigten Befehl lesen.

## Minecraft und andere Spiele

Minecraft spielt der Hol-Bot der eigenen Mod (Survival-Helfer), Jarvis gibt ihm nur die Aufträge. Das geht ohne Claude:
„Jarvis, spiel Minecraft“, „der Bot soll Eisen holen“, „bau ein Haus in Minecraft“, „Bot, stopp“. Er zeigt es an, wenn
der Bot fertig ist oder stoppt.

- „Spiel Minecraft und pass auf, dass mich niemand angreift“ plant Claude. Der Bot wehrt sich nur gegen **Monster**, nicht
  gegen andere Spieler.
- Nötig: Mod läuft, eine Welt ist offen, der Chat liegt auf **T**. Minecraft muss im Vordergrund bleiben, sonst pausiert es.
- Auf Servern fragt er jedes Mal, weil viele Server Bots verbieten. Kampf gegen Spieler, Basen-Suche und Cheat-Stufen
  startet er nie.
- Ruhige Spiele (2048, Schach, Rätsel) spielt Claude mit Tasten und Klicks, ein paar Sekunden pro Zug. Für schnelle Spiele
  ist er zu langsam, und bekannte Online-Spiele mit Anti-Cheat sind gesperrt.

## Kosten und Daten

- Ohne Claude und kostenlos: Programme öffnen, „öffne YouTube in Opera“, „such auf YouTube nach Katzen“, Musik,
  Uhrzeit, Datum, „Timer auf fünf Minuten“, „erinnere mich in 10 Minuten an die Pizza“, „merk dir, dass ...“,
  „vergiss alles“. Timer laufen nur, solange Jarvis offen ist.
- Auch ohne Claude: „spiel irgendein YouTube-Video in Opera“, „spiel ein Video von ...“.
- Schweres geht an Claude. Dafür reicht die Anmeldung mit dem Claude-Konto (Abo nötig). API-Schlüssel benutzt Jarvis nie,
  auch wenn einer auf dem PC eingestellt ist.
- Ton bleibt auf dem PC. An Claude gehen der erkannte Befehl, Bildschirmfotos nach Erlaubnis und Ergebnisse der Werkzeuge.

Einstellungen: `%LOCALAPPDATA%\Jarvis\einstellungen.json`

## Spracherkennung

Jeder Befehl bekommt unhörbar einen deutschen Satz vorangestellt (`vorsatz.npy`), damit das Modell bei kurzen Befehlen nicht
ins Englische rutscht. Gemessen mit 60 kurzen Befehlen von fünf Computerstimmen mit Hall und Rauschen: 41 statt 27
fehlerfrei, falsche Wörter 9 statt 19 Prozent. Bei langen Sätzen echter Menschen gleich gut wie vorher (etwa 8 bis 11
Prozent). Typische Hörfehler rückt `meant.py` gerade, den Rest versteht Claude aus dem Zusammenhang.

## Tests

```bash
python -m pytest tests
```

GitHub testet zusätzlich auf echtem Windows (`tests/windows_check.py`).
