# Skripte für den Survival-Helfer

Ein Skript ist eine Textdatei mit der Endung `.lua` in diesem Ordner.
Geschrieben wird in der Sprache **Lua**. Speicherst du eine Datei, lädt die Mod sie
nach ein bis zwei Sekunden neu. Minecraft muss dafür **nicht** neu starten.

Skripte laufen nur in deiner **eigenen Welt** (Einzelspieler/LAN-Host).
Im Menü (Shift rechts) unter **Skripte** kannst du jedes Skript an- und ausschalten
und siehst Fehler.

Die erste Zeile mit `--` ist die Beschreibung, die im Menü angezeigt wird.

Die KI im Spiel kann auch Skripte schreiben (`!ki schreib ein Skript, das …`). Deren Beschreibung
endet mit „(von der KI)“. Deine eigenen Skripte überschreibt oder löscht sie nie.

Diese Datei wird bei jedem Start neu geschrieben. Eigene Notizen also nicht hier reinschreiben.

## Wenn etwas passiert: `wenn(ereignis, funktion)`

| Ereignis | Wann | Was die Funktion bekommt |
|---|---|---|
| `"tick"` | 20-mal pro Sekunde | nichts |
| `"sekunde"` | jede Sekunde | nichts |
| `"item_bekommen"` | ein Item ist mehr geworden im Inventar | `item` (z. B. `"diamond"`), `anzahl` |
| `"item_verloren"` | ein Item ist weniger geworden | `item`, `anzahl` |
| `"leben"` | die Herzen ändern sich | `neu`, `alt` (20 = 10 Herzen) |
| `"hunger"` | die Hungerleiste ändert sich | `neu`, `alt` (20 = voll) |
| `"block_abgebaut"` | du hast einen Block abgebaut | `block` (z. B. `"stone"`), `x`, `y`, `z` |
| `"mob_nah"` | ein ausgewählter Mob (Mob-Auswahl im Menü) kommt in den Warn-Abstand | `mob` (z. B. `"creeper"`), `meter` |

Beispiel:

```lua
wenn("block_abgebaut", function(block, x, y, z)
  if block == "diamond_ore" then
    nachricht("Diamanterz bei " .. x .. ", " .. y .. ", " .. z)
  end
end)
```

## Chat-Befehle: `befehl(name, funktion)`

Schreibst du im Chat `!name`, wird die Funktion aufgerufen. Was hinter dem Namen steht,
bekommt die Funktion als Text und als Liste von Wörtern.

```lua
befehl("sag", function(text, woerter)
  nachricht("Du hast gesagt: " .. text)
end)
```

`!skripte` zeigt alle Befehle.

## Später: `spaeter(sekunden, funktion)`

```lua
spaeter(5, function() nachricht("5 Sekunden sind um") end)
```

## Makro-Tasten: `taste(name, funktion)`

Eine eigene Taste, die etwas macht, wenn du sie drückst (nur in deiner Welt, nicht im Chat oder Menü):

```lua
-- F7: Wassereimer nehmen und ausleeren
taste("f7", function()
  if nimm_in_hand("water_bucket") then
    benutzen()
  end
end)
```

Tastennamen: Buchstaben (`"b"`), Zahlen (`"5"`), `"f7"`, `"keypad.7"`, `"left.alt"`.
Nimm eine Taste, die Minecraft nicht schon benutzt (frei sind meist `"f7"` bis `"f10"` und `"keypad.6"` bis `"keypad.9"`). Makros können nur benutzen (Rechtsklick),
nie angreifen.

## Befehle

| Befehl | Was er macht |
|---|---|
| `nachricht(text)` | schreibt in den Chat (nur du siehst es) |
| `anzeige(text)` | zeigt Text kurz über der Leiste |
| `ton(hoehe)` | spielt einen Ton, `hoehe` von 0.5 bis 2.0 (kann weg) |
| `spieler()` | Tabelle mit `x`, `y`, `z`, `leben`, `max_leben`, `hunger`, `richtung`, `dimension`, `name` |
| `inventar()` | Liste mit Einträgen `{slot, item, anzahl}`; Slot 1–9 ist die Leiste |
| `auswahl()` | welcher Leisten-Slot gerade gewählt ist (1–9) |
| `waehle_slot(n)` | wählt Leisten-Slot `n` (1–9) |
| `nimm_in_hand(item)` | nimmt das Item in die Hand, holt es auch aus dem Inventar; gibt `true` oder `false` zurück |
| `benutzen()` | Rechtsklick: auf den Block, den du anschaust, sonst das Item in der Hand benutzen (essen, werfen, Eimer …) |
| `block(x, y, z)` | welcher Block dort ist, z. B. `"stone"` |
| `craften(item, anzahl)` | craftet aus dem Inventar, z. B. `craften("iron_block", 1)`; das Ergebnis kommt als Nachricht, aber nur wenn etwas gecraftet wurde |
| `hilfe(id)` | ist die Hilfe an? (`true`/`false`) |
| `hilfe_an(id)` / `hilfe_aus(id)` | Hilfe an- oder ausschalten |
| `print(...)` | wie `nachricht` |

Hilfen (`id`): `xray`, `hell`, `truhen_esp`, `mob_esp`, `item_esp`, `freecam`, `info`,
`fliegen`, `kein_fallschaden`, `auto_sprint`, `sprung_ohne_pause`,
`auto_tool`, `abbau_3x3`, `auto_essen`, `leben_warnung`, `auto_mlg`.

Item- und Block-Namen sind die englischen Minecraft-Namen ohne `minecraft:`,
zum Beispiel `"oak_log"`, `"torch"`, `"iron_ingot"`.

## Was Skripte nicht dürfen

Skripte sind eingesperrt: Sie kommen nicht an Dateien, das Internet oder deinen PC.
Dauert ein Skript zu lange (zum Beispiel eine Endlosschleife), wird es gestoppt und
im Menü steht der Fehler. Nach dem Speichern der Datei wird es neu geladen.
