# Plan

Großer Plan für den eigenen Client. Jede Stufe funktioniert schon für sich.
Alles ist nur für die **eigene Welt** gedacht (Einzelspieler/LAN), nicht für fremde Server.

| Stufe | Was | Stand |
|---|---|---|
| 0 | Mod „Survival-Helfer“ mit Menü, ESP, Freecam, Waypoints, Auto-Werkzeug usw. | fertig (1.1.0) |
| 0b | Modernes Menü (Seitenleiste, Kacheln, Suche, Favoriten) und HUD-Editor | fertig (1.2.0) |
| 1 | Eigenes Modpack für Modrinth-App / Prism Launcher (Fabric, Fabric API, unsere Mod) | fertig (`./gradlew mrpack`) |
| 0c | Mob-Radar, Mob-Warnung, Mob-Auswahl (welche Mobs ESP/Radar/Warnung beachten) | fertig (1.4.0) |
| 1b | Eigener Launcher (Electron): lädt Minecraft, Java, Fabric, Mods; Welten, Mods, Einstellungen; Microsoft-Anmeldung | Version 0.1.0 – Anmeldung wartet auf Mojang-Freigabe |
| 1c | Mod-Laden im Menü: bekannte Mods (Sodium, JEI, Minimap …) mit einem Klick von Modrinth, mit Prüfsumme; X-Ray auch mit Sodium | fertig (1.11.0, im Test-Spiel geprüft: Download, Prüfsumme, alle 16 zusammen) |
| 1d | Auto-MLG, Speer-Taste, Makro-Tasten in Skripten, Bibliothekar echt (abbauen/hinstellen), KI-Bilder, Hol-Bot | fertig (1.12.0, alle im Test-Spiel geprüft; KI-Bild nur mit Ersatz-Ollama) |
| 1e | Hol-Bot menschlich (weich drehen, Pausen), Sprinten/Springen, Monster-Modi mit Chat-Knöpfen, Verteidigen (nur Monster), Plan-Anzeige | fertig (1.13.0, im Test-Spiel geprüft: Husk besiegt bei vollem Leben, Plan-Linie, Auto-MLG mit weichem Blick) |
| 1f | Hol-Bot: Farm (ernten + neu pflanzen), Jagen (Babys/Namen/letzte 2 verschont), Verstauen in Kiste, isst bei Hunger, schwimmt, Laub weg; noch menschlicher (umschauen, zögern, überdrehen) | fertig (1.14.0, im Test-Spiel geprüft: 47 Pflanzen geerntet und neu gepflanzt, 3 Tiere gejagt, Holz geholt und verstaut) |
| 1g | Zoom mit Mausrad (weich, langsamere Maus), Item-ESP mit Namen, Lichtstrahl und Seltenheits-Farbe, Spawn-Anzeige, Todespunkt, Haltbarkeits-Warnung | fertig (1.15.0, im Test-Spiel geprüft: Zoom 1,5x bis 12x, Strahlen und Namen, Kreuze, Warnung bei Holzspitzhacke, Todespunkt gespeichert) |
| 1h | KI-Bilder: feste große Vorlagen für einfache Formen (Viereck, Herz, Creeper …), KI soll größer malen | fertig (1.15.1, im Test-Spiel geprüft: Viereck, Creeper, Herz, Haus) |
| 1i | Hol-Bot wie ein Mensch: kein X-Ray (nur Sichtbares, Laub zuerst weg), Erkunden, Treppe graben, Strip-Mining (`!hol eisen`, `!hol diamanten`), Craften mit Inventar/Werkbank-Klicks, `!hol starter`, Hotbar 1/2/3/8/9, Essen-Vorrat, Tastatur übernehmen, Verteidigen ohne Rückfragen, Creeper-Flucht ohne Abgrund; Mod-Server-Liste für Mehrspieler | 1.16.0 – im Test-Spiel geprüft: Starter (Holz, Werkbank, 4 Werkzeuge, 3 Schweine), Steinspitzhacke, Treppe, Strip-Mining mit Eisen, Tastatur, Zombie, Creeper, Mod-Server-Fenster. **Nicht gelöst:** Wasser-MLG beim Bot (Server nimmt den Klick oft nicht an), Süßbeeren/Leiter nicht getestet, Mehrspieler nur ohne echten Server getestet |
| 1j | Freigegebene Server (Mod-Server): Fliegen, Kein Fallschaden, Flächen-Abbau und `!craft` laufen jetzt im Client (ohne eingebauten Server) | 1.17.0 – mit einem echten Vanilla-Server 26.2 (allow-flight=true) getestet: Fall aus 60 Blöcken ohne Schaden (ohne Hilfe: 10 Blöcke = 7 Schaden), Fliegen hoch/vorwärts/Landen ohne Rauswurf und ohne Schaden, Flächen-Abbau nach unten (Schaufel, 9 Blöcke) und an einer Wand (Spitzhacke, Erde bleibt stehen), `!craft stick 4`. **Nicht getestet:** Server mit Anti-Cheat-Plugins (z. B. Paper/Spigot auf Aternos); Auto-Bibliothekar geht auf Servern weiter nicht |
| 1k | Wasser-MLG repariert (Ursache: der Eimer traf Gras/Laubstreu, das Wasser landete einen Block zu hoch; bei Laub ging es ins Laub), Block-Clutch auf Laub, Wasser wieder aufheben ohne dass der Bot wegläuft; `!hol monster` | 1.18.0 – getestet: MLG im Einzelspieler 7/7 überlebt (Wald, Gras, Laubstreu, 3x Laub mit Block), auf dem Testserver 9/9 (mit und ohne Bot); `!hol monster` auf dem Testserver (Zombie, Spinne, Zombie getötet) und im Einzelspieler gestartet; `!hol steinspitzhacke` danach noch fertig. **Nicht getestet:** MLG bei sehr schnellem Fall (> 80 Blöcke), Süßbeeren/Leiter, Creeper während `!hol monster` |
| 1l | Kampf-Hacks: Shield-Breaker, Auto-Totem, Kill-Aura, Trigger-Bot, Kritische Treffer, Spieler-ESP (nur eigene Welt und Mod-Server) | 1.19.0 – gebaut, **nicht im Spiel getestet** (Wunsch: testet der Nutzer selbst auf seinem Server) |
| 1m | Bewegen: Auto-Laufen, Speed, Jesus, Spider, Elytra-Fly, Boot-Fly; Kampf: Aim-Assist | 1.20.0 – gebaut, **nicht im Spiel getestet** (testet der Nutzer selbst). Weitere Wünsche aus der Anubis-Liste kommen in Paketen |
| 1n | Tracers, Nametags, Hole-ESP, Flugbahnen, Ziel-ESP, Crystal-Aura, Mace-Swap, W-Tap, Jump-Reset, Auto-Clicker, Treffer-Partikel, Fast-Use, Wetter-Melder, Auto-Reconnect, Auto-Schleichen | 1.21.0 – gebaut, **nicht im Spiel getestet** (testet der Nutzer) |
| 1o | Test der Hacks auf dem Testserver mit zweitem Spieler; Jesus repariert (man sank bis zum Boden), Elytra-Fly schwebt jetzt ruhig | 1.21.1 – **im Spiel getestet (Testserver, 2 Spieler):** Kill-Aura (2 Zombies + Skelett tot), Auto-Totem, Treffer-Partikel, Auto-Laufen, Speed (~8,5 statt 4,3 Blöcke/s, keine Server-Warnung), Spider, Elytra-Fly, Boot-Fly (12 Blöcke hoch, schwebt), Jesus (nach Reparatur), Hole-ESP, Flugbahn (Perle: 48 m vorhergesagt, 47 m geflogen), Fast-Use (20 statt 5 Flaschen/s), Wetter-Melder, Auto-Reconnect (nach Kick in 5 s wieder drin), Tracers, Nametags, Spieler-ESP, Shield-Breaker (16 statt 6 Schaden gegen blockenden Spieler), Crystal-Aura (Gegner gesprengt), Aim-Assist, Trigger-Bot, Mace-Swap (57 statt 38 Schaden), Kritische Treffer (+25 %), Auto-Clicker. **Nicht getestet:** W-Tap, Jump-Reset, Auto-Schleichen, Ziel-ESP; Elytra-Schweben nach der Änderung |
| 1p | Hol-Bot kämpft viel besser und menschlicher (neue Datei BotKampf.java), auch gegen Spieler (`!hol pvp`, `!hol spieler Name`), schlägt Angreifer zurück | 1.22.0 – **im Spiel getestet (Testserver, 2 Spieler):** 2 Zombies + Skelett in 13 s; Spieler mit Bogen aus 22 m erschossen; mit Schwert gegen Spieler mit Diamant-Brustpanzer + Resistenz II in 11 s gewonnen; isst bei wenig Leben genau 1 Goldapfel (vorher alle 4: repariert); Totem wandert in die zweite Hand; Bogen bleibt nicht mehr mit leerer Hand hängen (repariert); fremder Client auf nicht freigegebenem Server verweigert. **Nicht getestet:** Zurückschlagen gegen Angreifer, Schild-Blocken, Kampf gegen einen Spieler, der sich wehrt (echter Mensch) |
| 1q | Anfang von Punkt 13 (`!hol durchspielen`): Modus „Immer besser werden“ (`!hol besser`) plant selbst den nächsten Schritt bis zur Diamantausrüstung und sammelt danach endlos Vorräte; neu: Schmelzen im Ofen (Ofen.java), Rüstung anziehen, nach dem Tod wiederbeleben | 1.23.0 – **im Spiel getestet (flache Testwelt):** Ofen hingestellt, 13 Rohes Eisen mit Kohle geschmolzen und die Barren herausgenommen; danach Eisenspitzhacke, -schwert und -brustpanzer gebaut und den Brustpanzer angezogen; nach dem Tod wiederbelebt und mit Holzwerkzeug neu angefangen; Schritt ohne Bäume gesperrt und mit dem nächsten weitergemacht. Einmal ließ sich direkt nach dem Schmelzen die Werkbank nicht hinstellen (Grund unklar, beim zweiten Versuch ging es). **Nicht getestet:** ein ganzer Durchlauf in einer normalen Welt (Eisen und Diamanten finden, Schild, Eimer, Diamantausrüstung, Verstauen), Fleisch braten. **Fehlt noch:** Nether, Lohen, Enderperlen, Festung, Drache |
| 1r | Fehler behoben: Bot floh unter der Erde vor Monstern hinter Wänden und sprang unter niedrigen Decken; neu: Pfeilen ausweichen, Zickzack vor Skeletten, Eingraben bei vielen Monstern (Schutz.java), Not-Essen und Knochenmehl-Düngen im Modus „Immer besser werden“ (Duenger.java) | 1.24.0 – **nicht im Spiel getestet** (du wolltest selbst testen), nur gebaut |
| 1s | Deine Fehler aus dem Test: Bot blieb eingegraben stehen, wenn er nichts fand → gräbt sich jetzt nach oben (Graben.java kann Treppe hoch) und sucht weiter; Bot zitterte → ruhiges Drehen (kein Nachzittern, seltenes Überdrehen), direkter Weg, gleichmäßiges Sprinten, ruhigeres Zielen im Kampf | 1.25.0 – **nicht im Spiel getestet**, nur gebaut |
| 1t | Aus deinem Test: Freecam während der Bot läuft; Bot floh vor einzelnem Zombie (jetzt mutiger mit Waffe); zu oft Essen holen (jetzt erst Werkzeug); lief für Holz in Höhlen (jetzt nur unter freiem Himmel); Eingraben baut jetzt direkt ab (geht auch mit Freecam). Obsidian-Box: ohne Diamantspitzhacke kommt er nicht raus (kein Fehler) | 1.26.0 – **nicht im Spiel getestet**, nur gebaut |
| 1u | Aus deinem Test: lief beim Umschauen im Kreis → jetzt lange geradeaus; aß nicht/du konntest nicht essen → isst ab Hunger < 14, rechte Maustaste lässt dich essen; nach dem Tod zurück zu wertvollen Sachen; Kohle vorausschauend abbauen. Offen: Dorf finden und dort Basis/Haus bauen, Verzaubern, Handel, Nether/Ende | 1.27.0 – **nicht im Spiel getestet**, nur gebaut |
| 1v | `!c` listet alle Befehle; Client-Tasten unter Steuerung versteckt (umschaltbar); Mod-Server-Kachel im Menü (Server mit Nachfrage freigeben). Kein Schalter, der den Server-Schutz ausschaltet (sonst laufen Kampf-Hacks überall) | 1.28.0 – **nicht im Spiel getestet**, nur gebaut |
| 1w | Bot ruhiger: kein Sprint-Hüpfen, langsameres und selteneres Umschauen | 1.29.0 – **nicht im Spiel getestet**, nur gebaut |
| 1x | Großer Hunger ohne Essen: Arbeit unterbrechen, erst Essen holen. Offen: Tunnel zu Tieren graben, wenn draußen viele Monster sind | 1.30.0 – **nicht im Spiel getestet**, nur gebaut |
| 1y | Rechts-Shift auf gesperrtem Server: Nachfrage mit Warnung, „Ja“ gibt den Server frei | 1.31.0 – **nicht im Spiel getestet**, nur gebaut |
| 1z | Erz-Gespür (grobe Richtung), Höhlen zum Erz-Suchen, Spitzhacke fehlt → erst bauen, Jagen ohne „letzte 2“, unter der Erde erst nach oben. Offen: Tierfarm bauen | 1.32.0 – **nicht im Spiel getestet**, nur gebaut |
| 2a | Kill-Aura: nur ein Ziel, Reichweite, Ziele, Menschlich (einstellbar) | 1.33.0 – **nicht im Spiel getestet**, nur gebaut |
| 2b | Freecam: Ich-Sicht erzwingen, kein Culling, schneller, Mausrad-Tempo, weich | 1.34.0 – **nicht im Spiel getestet**, nur gebaut |
| 2c | Freelook (Taste halten, linke Alt) | 1.35.0 – **nicht im Spiel getestet**, nur gebaut |
| 2d | Freecam neu (Kamera direkt gesetzt, Hotbar sichtbar, Figur sichtbar, Angriffs-Warnung mit Rand und Text, einstellbar) | 1.36.0 – **im Spiel getestet**: Umschauen, W/S richtig, Hotbar, Figur sichtbar, Warnung nach /damage |
| 2e | Base-ESP, Mace-Helfer, Ziele je Kampf-Hilfe, Aim-Assist-Stärke, Kill-Aura nur mit Linksklick | 1.37.0 – Base-ESP und Mace-Helfer **im Spiel getestet**, die neuen Einstellungen nicht |
| 2f | Mace-Helfer: Fallhöhe 1,5, Streitkolben aus der Leiste, Gleitflug nur zielen, Status-Anzeige | 1.37.1 – gegen Zombie getestet, gegen Spieler/Elytra nicht |
| 2g | Mace-Helfer: Maus-Drehung mit Beschleunigung, Vorhersage, Elytra-Wechsel (Landepunkt-Rechnung), Elytra danach wieder an | 1.38.0 – Fallen + Hauen getestet, Elytra-Wechsel **nicht** |
| 2h | Mace-Helfer: Grund-Anzeige je Wesen; gemeinsames Server-Team zählt nur ohne Friendly-Fire als verbündet (alle Kampf-Hilfen + Bot) | 1.38.1 – Anzeige getestet, Team nicht |
| 2i | Grab-Spuren-ESP; Base-ESP: Weg zur Base, Bauwerke erkennen, Fundstellen zusammenfassen, Block-Umrandungen, Verpasst-Warnung; ESP-Pfeile (Liste), Block-ESP mit Auswahl, Fly; Hole-ESP-Text | 1.39.0 – teils getestet (siehe README) |
| 2j | Hol-Bot Basen-Suche (!hol such base): melden, eingraben, verstecken vor Spielern, Ausloggen mit 20-s-Kampf-Sperre, Schild, Ersatz-Rüstung-Frage (!hol nein) | 1.40.0 – teils getestet (siehe README) |
| 2k | Pie-Chart im HUD (auffällige Blöcke + Einschätzung), Endstadt mit Schiff erkennen | 1.41.0 – im Overworld getestet |
| 2l | ESP-Ruckeln behoben, Farben je Block, kleine Namen, mehrere Pfeile, Base-Mobs, Verlies ohne Spawner | 1.42.0 – getestet (FPS nicht messbar) |
| 2m | Hell/Fullbright auf Servern (Nachtsicht im Client statt vom Server-Teil) | 1.42.1 – auf Test-Server getestet |
| 2n | Basen-Suche: feste Richtung, Boot fahren, mehr Angriff, Schild; Base-ESP: vergrabener Schatz, Verlies ohne Spawner | 1.43.0 – größtenteils getestet |
| 2o | ESPs schöner (Base, Item, Spieler), Wege zu wählbaren Bauwerken, Base ab 4 Punkten, Verliese immer | 1.44.0 – Spieler-ESP ungetestet |
| 2p | Mace-Helfer nur erreichbare Ziele + nur sichere Treffer + Wind-Charge-Pause, Hacks bleiben an, Weg-Luftlinie, Bot dreht mit Schwung | 1.45.0 – Wind-Charge-Pause ungetestet |
| 2q | Neues Aussehen (Menü, HUD, ESPs, Weg-Linie, Launcher), Übersicht-Stufen, weniger Lag, Erkennung an echten Bauwerken nachgemessen | 1.46.0 – Spieler-ESP ohne zweiten Spieler ungetestet |
| 2r | Bot-Fenster (Sicht vom Hol-Bot) in der Freecam, dünner Weg-Strich, Zeltlager keine Base | 1.47.0 – im Spiel getestet, mit und ohne Sodium |
| 2s | Flugbahn mit Treffer-Anzeige, PvP-Optik, leerere Übersicht, besuchte Orte ohne Weg | 1.48.0 – im Spiel getestet |
| 2t | Punkt 13 `!hol durchspielen`: Reise.java (Wegfindung mit Graben/Brücken), Durchspielen.java (Plan, Portal), NetherSchritte.java, EndSchritte.java, Ballast.java (Inventar aufräumen) | 1.49.0 – **etappenweise im Spiel getestet, mit gegebener Ausrüstung:** Obsidian, Portal, Nether, Lohenruten am Spawner, Rückweg, Enderaugen, Stronghold unter dem Meer, Kristalle, Drache besiegt (mit mehreren Toden dazwischen), Abspann. **Nicht getestet:** alles am Stück von null; volle 13 Enderperlen; Festung von weit weg finden |
| 2 | Skript-Motor: die Mod lädt kurze Skripte ohne Neustart, mit einer festen Befehlsliste | fertig (1.3.0, Lua/LuaJ, Befehle in `src/main/resources/assets/survivalhelfer/skripte/ANLEITUNG.md`) |
| 3 | KI-Steuerung: lokale KI (Ollama) schaltet Funktionen im Spiel und beantwortet Fragen | Grundlage fertig (1.11.0, `!ki` im Chat, `think:false` für schnellere Antworten); beim Nutzer mit echtem qwen3 getestet (antwortet auf Deutsch); Auto-Craften, Auto-Bibliothekar, X-Ray-Blöcke, Flug-Höhe, Werte der Rechtsklick-Fenster, Menü-Umbau mit Rückgängig und Skripte-Schreiben per KI nur mit Ersatz-Ollama getestet (Bibliothekar selbst im Spiel echt getestet) |
| 4 | KI schreibt Skripte: Idee im Spiel sagen, KI schreibt ein Skript, es läuft sofort | offen |
| 5 | Bild-KI (z. B. Stable Diffusion), nur wenn klar ist, wofür | vielleicht |

## Entscheidungen

- **Eigener Launcher** (`minecraft-launcher/`, gewünscht am 19.12.2026). Die eigene Microsoft-Anmeldung
  funktioniert erst, wenn Mojang die Azure-App-ID freigibt (muss der Nutzer selbst beantragen).
  Bis dahin trägt der Launcher ein Profil in den offiziellen Launcher ein. Kein Offline-Modus.
  Das Modpack für Modrinth-App / Prism bleibt als zweiter Weg.
- **Keine Kampf-Hacks**, keine Hacks für fremde Server.
- Die KI programmiert **keinen Java-Code** direkt, sondern nur Skripte mit der Befehlsliste.
  So kann ein kaputtes Skript Minecraft nicht kaputt machen, und es braucht keinen Neustart.

## Offen

- Genaue Grafikkarte prüfen (Task-Manager → Leistung → GPU). Wichtig für Stufe 3 und 5.
- Name für das Modpack.
- Launcher: Azure-App registrieren und bei Mojang Freigabe beantragen (siehe `minecraft-launcher/README.md`).
- Launcher: Windows-Installer mit Symbol bauen (braucht Windows oder Wine).
- Weitere Ideen aus dem Marlowww-Screenshot (ohne Combat/Blatant): Musik-Player.
