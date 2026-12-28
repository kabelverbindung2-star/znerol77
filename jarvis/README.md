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
- **Stopp:** Knopf im Fenster, „Jarvis, stopp“ oder die Maus in eine Bildschirmecke schieben.
- Fragen beantworten: Knopf oder „Ja, erlauben“ / „Nein“. Ohne Antwort gilt nach 90 Sekunden Nein.

## Was er darf

| Ohne Frage | Fragt einmal pro Auftrag | Fragt jedes Mal |
|---|---|---|
| Programme und Webseiten öffnen, Musik, Fenster wechseln | Bildschirm sehen, Maus, Tastatur | PowerShell-Befehle, Fenster schließen, Windows-Suche/Explorer |

In Terminals tippt er nie, und sein eigenes Fenster kann er nicht anklicken. Das ist im Code fest eingebaut
(`jarvis/tools.py`). Nichts zu kaufen und keine Passwörter einzugeben ist dagegen nur eine Anweisung an Claude, also
kein sicherer Schutz: Bei Bank und Bezahlseiten die Maus-Erlaubnis nicht geben.

## Kosten und Daten

- Einfache Befehle (Programm öffnen, Musik, Uhrzeit) laufen ohne Claude und kosten nichts.
- Alles andere braucht ein Claude-Konto mit Claude Code (Abo oder API-Guthaben) und zählt auf dessen Verbrauch.
- Ton bleibt auf dem PC. An Claude gehen der erkannte Befehl, Bildschirmfotos nach Erlaubnis und Ergebnisse der Werkzeuge.

Einstellungen: `%LOCALAPPDATA%\Jarvis\einstellungen.json`

## Tests

```bash
python -m pytest tests
```

GitHub testet zusätzlich auf echtem Windows (`tests/windows_check.py`).
