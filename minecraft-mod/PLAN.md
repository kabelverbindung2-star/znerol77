# Plan

Großer Plan für den eigenen Client. Jede Stufe funktioniert schon für sich.
Alles ist nur für die **eigene Welt** gedacht (Einzelspieler/LAN), nicht für fremde Server.

| Stufe | Was | Stand |
|---|---|---|
| 0 | Mod „Survival-Helfer“ mit Menü, ESP, Freecam, Waypoints, Auto-Werkzeug usw. | fertig (1.1.0) |
| 0b | Modernes Menü (Seitenleiste, Kacheln, Suche, Favoriten) und HUD-Editor | fertig (1.2.0) |
| 1 | Eigenes Modpack für Modrinth-App / Prism Launcher (Fabric, Fabric API, unsere Mod) | fertig (`./gradlew mrpack`) |
| 0c | Mob-Radar, Mob-Warnung, Mob-Auswahl (welche Mobs ESP/Radar/Warnung beachten) | fertig (1.4.0) |
| 2 | Skript-Motor: die Mod lädt kurze Skripte ohne Neustart, mit einer festen Befehlsliste | fertig (1.3.0, Lua/LuaJ, Befehle in `src/main/resources/assets/survivalhelfer/skripte/ANLEITUNG.md`) |
| 3 | KI-Steuerung: lokale KI (Ollama) schaltet Funktionen im Spiel und beantwortet Fragen | offen |
| 4 | KI schreibt Skripte: Idee im Spiel sagen, KI schreibt ein Skript, es läuft sofort | offen |
| 5 | Bild-KI (z. B. Stable Diffusion), nur wenn klar ist, wofür | vielleicht |

## Entscheidungen

- **Kein eigener Launcher.** Die Microsoft-Anmeldung muss Mojang für jeden neuen Launcher erst freigeben.
  Stattdessen ein Modpack für fertige Launcher, die das schon dürfen.
- **Keine Kampf-Hacks**, keine Hacks für fremde Server.
- Die KI programmiert **keinen Java-Code** direkt, sondern nur Skripte mit der Befehlsliste.
  So kann ein kaputtes Skript Minecraft nicht kaputt machen, und es braucht keinen Neustart.

## Offen

- Genaue Grafikkarte prüfen (Task-Manager → Leistung → GPU). Wichtig für Stufe 3 und 5.
- Name für das Modpack.
- Weitere Ideen aus dem Marlowww-Screenshot (ohne Combat/Blatant): Musik-Player.
