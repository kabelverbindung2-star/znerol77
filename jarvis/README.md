# Jarvis

Sprachassistent für Windows 10/11: Sag „Jarvis, öffne Opera“ oder gib ihm ganze Aufgaben. Das Denken übernimmt Claude,
Zuhören und Sprechen laufen auf dem eigenen PC.

## Einrichten

1. Diesen Ordner auf den PC holen.
2. `install.cmd` doppelklicken. Das installiert Python und Claude Code, falls sie fehlen, und lädt einmalig etwa 560 MB
   Sprachmodelle. Danach mit dem Claude-Konto anmelden.
3. **Jarvis** auf dem Desktop starten.

## Benutzen

- „Jarvis“ englisch aussprechen, dann den Befehl: „Jarvis, öffne Discord“. Tippen geht auch.
- Nach einer Antwort hört er 8 Sekunden ohne „Jarvis“ weiter zu.
- **Strg+Alt+J:** zuhören ohne „Jarvis“. Arbeitet er gerade, stoppt die Taste ihn.
- **Stopp:** Knopf im Fenster, „Jarvis, stopp“ oder die Maus in eine Bildschirmecke schieben.
- Fragen beantworten: Knopf oder „Ja, erlauben“ / „Nein“. Ohne Antwort gilt nach 90 Sekunden Nein.

## Was er darf

| Ohne Frage | Fragt einmal pro Auftrag | Fragt jedes Mal | Gesperrt |
|---|---|---|---|
| Programme und Webseiten öffnen, Musik, Fenster wechseln | Bildschirm sehen, Maus, Tastatur | PowerShell-Befehle, Fenster schließen, Windows-Suche/Explorer, Senden- und Löschen-Knöpfe, Enter in Chat- und Mailprogrammen | Fenster von Banken, Bezahlseiten und Passwort-Managern, Kaufen-Knöpfe, Passwortfelder, Tippen in Terminals, das eigene Fenster |

Das steht fest im Code (`jarvis/tools.py`, `jarvis/safety.py`). **Grenze:** Die Sperren erkennen Fenster am Titel und
Knöpfe am Namen. Eine unbekannte Bank oder ein Programm, das seine Knöpfe nicht preisgibt, rutscht durch. Außerdem kann
ein erlaubter PowerShell-Befehl alles, deshalb den angezeigten Befehl lesen.

## Minecraft und andere Spiele

Minecraft spielt der Hol-Bot der eigenen Mod (Survival-Helfer), Jarvis gibt ihm nur die Aufträge. Das geht ohne Claude:
„Jarvis, spiel Minecraft“, „der Bot soll Eisen holen“, „bau ein Haus in Minecraft“, „Bot, stopp“. Er sagt Bescheid, wenn
der Bot fertig ist oder stoppt.

- Nötig: Mod läuft, eine Welt ist offen, der Chat liegt auf **T**. Minecraft muss im Vordergrund bleiben, sonst pausiert es.
- Auf Servern fragt er jedes Mal, weil viele Server Bots verbieten. Kampf gegen Spieler, Basen-Suche und Cheat-Stufen
  startet er nie.
- Ruhige Spiele (2048, Schach, Rätsel) spielt Claude mit Tasten und Klicks, ein paar Sekunden pro Zug. Für schnelle Spiele
  ist er zu langsam, und bekannte Online-Spiele mit Anti-Cheat sind gesperrt.

## Kosten und Daten

- Ohne Claude und kostenlos: Programme öffnen, „öffne YouTube in Opera“, „such auf YouTube nach Katzen“, Musik,
  Uhrzeit, Datum, „Timer auf fünf Minuten“, „erinnere mich in 10 Minuten an die Pizza“, „merk dir, dass ...“,
  „vergiss alles“. Timer laufen nur, solange Jarvis offen ist.
- Alles andere braucht ein Claude-Konto mit Claude Code (Abo oder API-Guthaben) und zählt auf dessen Verbrauch.
- Ton bleibt auf dem PC. An Claude gehen der erkannte Befehl, Bildschirmfotos nach Erlaubnis und Ergebnisse der Werkzeuge.

Einstellungen: `%LOCALAPPDATA%\Jarvis\einstellungen.json`

## Tests

```bash
python -m pytest tests
```

GitHub testet zusätzlich auf echtem Windows (`tests/windows_check.py`).
