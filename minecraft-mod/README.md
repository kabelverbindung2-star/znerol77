# Saskia Client

(Früher "Survival-Helfer". Intern heißt die Mod weiter `survivalhelfer`, damit Einstellungen und Updates erhalten bleiben.)

Eine Fabric-Mod für **Minecraft Java Edition 26.2** mit Hilfen für deine **eigene** Survival-Welt.

Die Hilfen funktionieren nur in Einzelspieler-Welten (auch wenn du sie für LAN öffnest, dann nur für dich).
Auf fremden Servern schaltet sich alles von selbst aus.

## Das Menü

Mit der **rechten Umschalttaste** (Shift rechts) öffnest du das Menü. Nochmal drücken oder Esc schließt es.

- **Links** sind die Bereiche: Favoriten, Sehen, Bewegen, Überleben, Aussehen, Skripte, Waypoints.
- **Rechts** sind die Kacheln. **Linksklick** schaltet an oder aus. Grün „AN“ und ein blauer Strich heißt: ist an.
- **Rechtsklick** auf eine Kachel öffnet ihr **Einstellungs-Fenster**: an/aus, die Einstellungen dieser Hilfe,
  die **Taste** (klicken, dann neue Taste drücken; Entf = keine Taste) und **Favorit** (gelber Stern, steht dann unter „Favoriten“).
  Kacheln mit drei kleinen Punkten oben links haben eigene Einstellungen. Alles gilt sofort, ohne Neustart.
  Regler kann man ziehen, anklicken oder mit dem Mausrad verstellen.
- **Oben rechts** ist eine **Suche**. Sie sucht in allen Bereichen. Sie findet auch versteckte Karten.
- Zeigst du mit der Maus auf eine Kachel, steht da, was sie macht und welche Taste dazu gehört.
- **HUD bearbeiten:** Hier ziehst du die Koordinaten, die Liste der aktiven Hilfen und das Mob-Radar mit der Maus an ihren Platz.
  R setzt alles zurück, Esc ist fertig.

## Was die Hilfen machen

**Sehen**
- **X-Ray** – nur noch Erze, antiker Schrott, Spawner und Lava sind zu sehen. Unter **X-Ray-Blöcke** steht, was gezeigt wird; ändern kannst du das mit der KI (z. B. nur Diamanten), ein Klick setzt es zurück auf alle Erze.
- **Hell** – alles ist hell, auch nachts und in Höhlen (unsichtbare Nachtsicht).
- **Truhen-ESP** – Truhen, Fässer, Shulkerkisten und Endertruhen in der Nähe bekommen eine Markierung mit Entfernung, auch durch Wände.
- **Mob-ESP** – die ausgewählten Mobs leuchten mit Umriss durch Wände (Monster rot, Tiere grün, Spieler blau).
- **Mob-Radar** – zeigt die nächsten ausgewählten Mobs (bis 32 Blöcke) als Liste mit Entfernung und Richtung,
  dazu kleine Pfeile ums Fadenkreuz. Pfeil oben = vor dir, rechts = rechts von dir. Rot = schon nah.
  Deine Kamera bewegt sich dabei **nie** von selbst.
- **Mob-Warnung** – kommt ein ausgewählter Mob näher als der Warn-Abstand, gibt es eine Meldung und einen Glockenton.
- **Mob-Auswahl** – hier stellst du ein, welche Mobs ESP, Radar und Warnung beachten (Standard: alle Monster).
  Knöpfe für Monster, Friedliche, Alle, Keine.
- **Warn-Abstand** – 4, 6, 8, 12 oder 16 Blöcke. Im Fenster von Mob-Warnung kannst du auch den Ton ausschalten.
- **Mob-Radar** (Rechtsklick) – Reichweite 8 bis 64 Blöcke und wie viele Mobs in der Liste stehen.
- **Truhen-ESP** (Rechtsklick) – Reichweite 16 bis 128 Blöcke.
- **Item-ESP** – Gegenstände am Boden leuchten in der Farbe ihrer Seltenheit (weiß, gelb, türkis, pink).
  Über jedem steht Name, Anzahl und Entfernung, und ein Lichtstrahl geht nach oben. Per Rechtsklick: Namen an/aus,
  Lichtstrahl an/aus, Reichweite (8 bis 64 Blöcke).
- **Spawn-Anzeige** – Kreuze auf dem Boden zeigen, wo Monster entstehen können. Rot: immer (dunkel, z. B. in
  Höhlen). Gelb: nur nachts (draußen). Stell dort Fackeln hin, dann verschwinden die Kreuze.
- **Freecam** – die Kamera fliegt frei herum (W/A/S/D, Leertaste, Shift), dein Spieler bleibt stehen. Tempo per Rechtsklick.
- **Koordinaten** – zeigt X, Y, Z, Himmelsrichtung und Waypoints mit Entfernung.
- **Zeit** – Normal, Immer Tag oder Immer Nacht. Das ändert nur, was **du** siehst, nicht die echte Uhrzeit.

**Bewegen**
- **Fliegen** – 2× schnell Leertaste, dann fliegst du wie im Kreativmodus. Unter **Flug-Höhe** stellst du ein, wie hoch du über dem Boden höchstens kommst (2, 5, 10, 20, 50 Blöcke oder unbegrenzt; im Rechtsklick-Fenster jede Höhe bis 64). Dort gibt es auch das **Flug-Tempo** (1x bis 5x).
- **Kein Fallschaden** – du kannst aus jeder Höhe fallen.
- **Auto-Sprint** – du sprintest immer, wenn du nach vorne läufst.
- **Sprung ohne Pause** – beim Gedrückthalten der Leertaste springst du ohne die kleine Pause dazwischen.
- **Speer-Taste** – Taste **X**: nimmt deinen Speer in die Hand (am liebsten einen mit **Ausfall**/Lunge).
  Zustechen machst du selbst, danach wechselt er zurück auf dein Item. Zweimal X: sofort zurück.
  Der Mod sticht oder schlägt nie selbst zu.

**Überleben**
- **Auto-Werkzeug** – wenn du einen Block anfängst abzubauen, nimmt er das beste Werkzeug aus deiner Leiste. Fast kaputte Werkzeuge werden übersprungen.
- **Flächen-Abbau** – mit dem richtigen Werkzeug baust du 3×3 Blöcke auf einmal ab (per Rechtsklick auch 5×5). Truhen und andere Blöcke mit Inhalt werden nicht mit abgebaut.
- **Auto-Essen** – bei wenig Hunger isst er automatisch das beste Essen aus deiner Leiste (kein verdorbenes Fleisch usw.).
  Per Rechtsklick: ab wie vielen Hungerkeulen gegessen wird (Standard 7 von 10) und ob Goldäpfel erlaubt sind (Standard: nein).
- **Todespunkt** – stirbst du, wird die Stelle als Waypoint „Tod 14:32“ gespeichert und im Chat steht, wo es war.
  Die letzten 3 Todespunkte bleiben, ältere werden gelöscht.
- **Haltbarkeits-Warnung** – Ton und rote Meldung, bevor dein Werkzeug oder deine Waffe kaputtgeht
  (bei etwa 10 % und nochmal kurz vor Schluss).
- **Mod-Server (Mehrspieler)** – auf einem Server läuft die Mod nur, wenn du ihn freigibst: im Mehrspieler-Menü oben
  links auf **Mod-Server**, Adresse eintragen (oder einen gespeicherten Server anklicken). Seit 1.17.0 gehen dort auch
  Fliegen (der Server muss Fliegen erlauben: `allow-flight=true`), Kein Fallschaden, Flächen-Abbau (Block für Block mit
  normaler Abbau-Zeit) und `!craft` (der Hol-Bot craftet wie ein Mensch). Nur der Auto-Bibliothekar geht weiter nur in
  der eigenen Welt. Achtung: Auf fremden
  Servern sind Hacks und Bots meist verboten und können zum Bann führen.
- **Auto-MLG** – fällst du tief, setzt er kurz vor dem Boden Wasser aus dem Eimer (Eimer in Leiste oder Inventar)
  und hebt es danach wieder auf. Er schaut dabei weich nach unten, nicht ruckartig. Seit 1.18.0 zielt er an Gras und
  Laubstreu vorbei auf den Boden (sonst landete das Wasser einen Block zu hoch), und liegt nur Laub unter dir, setzt er
  erst einen Block aus der Leiste darauf und dann das Wasser. Per Rechtsklick: ab welcher Fallhöhe (Standard 6 Blöcke)
  und ob das Wasser wieder in den Eimer soll.
- **Hol-Bot** – `!hol pickaxe`, `!hol steinpickaxe`, `!hol holz 10`, `!hol dirt 64`: er läuft selbst hin,
  baut ab, sammelt auf und craftet (für eine Spitzhacke: Holz, Bretter, Stöcke, Spitzhacke; für Stein auch
  Bruchstein). Auf geraden Stücken sprintet und springt er. Bei wenig Leben isst er. Nur im Überleben-Modus.
  Stoppen: `!hol stop` oder die Kachel **Hol-Bot**. Die KI kann ihn auch starten (`!ki hol mir eine Spitzhacke`).
  **Seit 1.16.0 spielt er wie ein Mensch** (er kann nichts, was ein normaler Spieler nicht kann):
  - Kein X-Ray: er nimmt nur Blöcke, die er vom Auge aus sieht. Ist Laub oder Erde im Weg, baut er das zuerst ab.
  - Sieht er nichts, läuft er herum und schaut sich um (mehrere Richtungen), statt sofort aufzugeben.
  - Kein Stein zu sehen: er gräbt eine Treppe nach unten (nie senkrecht). Lava und Löcher baut er zu; kommt er an ein
    Loch nicht ran, geht er einen Schritt flach und baut den Boden zu oder gräbt in eine andere Richtung.
  - `!hol eisen` (Höhe 16) und `!hol diamanten` (Höhe -58, braucht eine Eisenspitzhacke): Treppe runter, dann
    Strip-Mining (2 hoch, 1 breit, gerade Gänge). Nur Erz, das er wirklich sieht.
  - Craften wie ein Mensch: Bretter, Stöcke, Werkbank im Inventar (2x2), Werkzeuge nur an einer Werkbank, die er
    hinstellt und danach wieder abbaut. Klicks mit kleinen Pausen. Auch das KI-Craften geht so.
  - `!hol starter` (oder `!hol holztools`): Holzspitzhacke, -schwert, -axt, -schaufel, danach Essen (Tiere, Brot).
  - Hotbar wie bei dir: 1 Schwert, 2 Axt, 3 Spitzhacke, 8 Blöcke, 9 Wassereimer.
  - **Essen-Vorrat** (Rechtsklick auf die Kachel, Standard 10): hat er weniger, jagt er nebenbei ein Tier.
  - Monster: Standard ist **Verteidigen**, keine Rückfragen im Chat. Vor Creepern rennt er immer weg (nicht in
    Abgründe), bei 5 Herzen oder weniger auch; hilft das nicht, baut er sich hoch.
  - Du drückst W/A/S/D/Leertaste/Shift: er lässt sofort los, wartet und macht etwa 1 Sekunde nach dem Loslassen weiter.
  **Mehr Aufträge** (auch kurz als `!farm`, `!jagen`, `!verstauen`):
  - `!hol farm` – erntet reifes Weizen, Karotten, Kartoffeln und Rote Bete und pflanzt sofort neu. Auf dem
    Acker springt er nicht, damit nichts zertrampelt wird.
  - `!hol monster 5` (auch `!hol mobs`, `!hol zombies`, `!hol kill`) – tötet Monster, die er sieht (Zombies,
    Skelette, Spinnen …), mit Sprung-Krit. Creepern weicht er aus, Endermen und Zombie-Piglins lässt er in Ruhe.
    Bei 5 Herzen oder weniger läuft er weg und isst. `!hol verteidigen` stellt nur ein, dass er sich wehrt –
    seit 1.22.0 schlägt er dann auch **Spieler zurück, die ihn angreifen**.
  - `!hol durchspielen` (seit 1.49.0) – der Bot versucht, **das ganze Spiel durchzuspielen**: Ausrüstung, Netherportal,
    Lohenruten, Enderperlen, Enderaugen, Stronghold, Enderdrache. Er merkt sich pro Welt, wie weit er ist. Stirbt er oder
    stoppst du ihn, macht er beim nächsten Mal da weiter. Mit `!hol durchspielen neu` fängt er von vorne an.
  - `!hol besser` (seit 1.23.0) – Modus **„Immer besser werden“**: Der Bot plant selbst
    und macht immer weiter, bis du `!hol stop` schreibst: Holzwerkzeug → Essen → Steinwerkzeug → Eisen holen →
    **im Ofen schmelzen** (Ofen baut er selbst, Brennstoff: Kohle, Bretter oder Holz) → Eisenspitzhacke, -schwert,
    Eisenrüstung, Schild, Eimer → Diamanten → Diamantausrüstung → danach immer weiter Vorräte (Essen, Eisen, Holz,
    Diamanten, Ernte, Verstauen). Bessere Rüstung zieht er selbst an. Klappt ein Schritt nicht, sperrt er ihn
    3 Minuten und macht etwas anderes. Stirbt er, belebt er sich wieder und fängt von vorn an. Nether, Ende und
    Drache kann er noch nicht.
    Neu in 1.24.0 (noch ungetestet): Im Notfall isst er auch Verrottetes Fleisch, Spinnenaugen und Goldäpfel.
    Aus Knochen macht er Knochenmehl und düngt damit Getreide, danach erntet er.
  - **Neu in 1.90.0: Der Hol-Bot kommt öfter durch und bleibt seltener hängen.** Ist er angeschlagen und sieht ein Monster kommen, macht er sich zuerst ein Schwert, zur Not aus Holz. Gegen einen einzelnen Zombie oder eine Spinne wehrt er sich damit, statt nur wegzulaufen. Heranlaufenden Zombies rennt er nicht mehr entgegen, sondern bleibt stehen und schlägt zuerst zu. Auf seinem Notfall-Turm bleibt er so hoch, dass sie ihn nicht erreichen, achtet auf Blöcke daneben, auf die sie steigen könnten, und klettert mit wenig Leben nicht mehr von selbst zwischen sie hinunter. Schießt ein Skelett immer wieder auf dieselbe Stelle, sucht er sich einen anderen Weg.
    In der Höhle macht er sich zuerst Helm, Brustpanzer und Hose, sobald das Eisen dafür reicht, und sucht weiter Erz, während die Öfen laufen. Er räumt eine Erzader ganz aus, stellt nur so viele Öfen hin, wie er Brennstoff hat, und wartet ohne Essen nicht mehr minutenlang auf Heilung. Bergab schaut er hinunter, bergauf hinauf.
    Behoben: Mit einer fast kaputten Eisenspitzhacke hing er minutenlang im selben Schritt. Rutschender Kies, enge Ecken und Strömung halten ihn seltener auf.
  - **Neu in 1.89.0: Der Hol-Bot läuft und kämpft ruhiger.** Er schaut beim Laufen voraus statt auf jeden Knick im Weg und dreht für kleine Schritte nicht mehr den Kopf. Ohne gute Rüstung springt er im Kampf nicht mehr zu Monstern hinunter, sondern bleibt oben stehen und schlägt von dort zu. Auf schmalen Brücken schleicht er dabei. Kommt in einer Höhle eine ganze Gruppe, geht er früh den Weg zurück in einen engen Gang und mauert zu oder nimmt sie dort einzeln. Ein Zombie, an den er erst nicht herankam, zählt sofort wieder als Gegner, sobald er vor ihm steht.
    Eisen sucht er erst weiter unten, wo es mehr gibt. Bei Lag klickt er langsamer und wartet auf das Fenster, statt die Werkbank immer wieder zu öffnen. In der Mesa geht er für Stein ins Tal, statt durch Terrakotta zu graben. Er schaut nicht mehr reihum in alle Öfen und zielt beim Öffnen nicht mehr knapp daneben.
    Im Bericht (`!hol bericht`) steht jetzt auch, wo er lange stand, was er zuletzt gemacht hat und ob der Server Blöcke zurückgesetzt hat.
  - **Neu in 1.88.0: Der Hol-Bot stürzt nicht mehr von seiner eigenen Brücke.** Er baut nie den einzigen Block ab, auf dem er über einer Schlucht oder Lava steht. Im Wasser gräbt er sich nicht mehr fest, sondern sucht eine trockene Stelle.
    Bei viel Eisen stellt er mehr Öfen auf, auch im engen Gang. Mit leerem Magen holt er zuerst Essen, um Plünderer macht er einen weiten Bogen, und vom Baum klettert er herunter, bevor er gräbt.
  - **Neu in 1.87.0: Der Hol-Bot lernt von dir.** Steuerst du selbst und findest klar schneller Erz, merkt er sich, wie, und macht es beim nächsten Mal auch so (`!hol was hast du gelernt`). Oben im Bericht steht jetzt kurz, was besser werden soll (`!hol bericht`).
    Neues Haus mit Satteldach, `!haus besser` macht Treppendach, Vordach, Fensterläden und einen Weg; alte Häuser behalten ihre Form. Er macht Lava neben sich zu, gräbt sich bei langer Vergiftung ein, geht aus der Schusslinie von Skeletten und baut den Schild schneller. In der Freecam stören die Fenster vom Bot nicht mehr.
  - **Neu in 1.86.1:** Der Hol-Bot kommt mit ganzen Monstergruppen klar: Er weicht zurück, bis der Schlag geladen ist, und haut dann alle zusammen weg. Direkt vor Skeletten kämpft er zu Ende. Ohne Cheats baut er sich aus dem ersten Eisen einen Schild.
Er merkt sich Dörfer und baut die Base oben gleich daneben. `!baue weiter` geht da weiter, wo er zuletzt gebaut hat. Schlafen, Tür, Fenster und Bett gehen jetzt auch, wenn etwas im Weg steht, und er stellt keinen zweiten Ofen mehr ins Zimmer.
  - **Neu in 1.86.0: **Der Hol-Bot merkt sich Sachen.** Er vergisst seinen Ofen nicht mehr, holt alles heraus und nimmt den Ofen wieder mit. Bewegst du die Maus oder klickst du, hält er an.
    - Holz, Stein und Erz baut er am Stück ab und sammelt danach alles ein. Er macht nur noch das Werkzeug, das er braucht, und bleibt unten, wenn er unten ist.
    - "Voll Cheats" macht ihn nicht mehr schneller. Er weiß nur, wo Eisen und Diamanten liegen, und gräbt sich auf dem kürzesten Weg hin.
    - Verlässt du die Welt, zeigt ein Fenster alles, was schiefging, mit einem Knopf zum Kopieren. Jederzeit: `!hol bericht`.
    - In der Freecam bleiben die Fenster vom Bot unsichtbar.
    - In der eigenen Welt baut er die Base oben auf dem Land, auf Servern unter der Erde. Oder du sagst es ihm: `!baue eine Base unter der Erde`.
  - **Neu in 1.85.5: **Die große Stash wird fertig, und die Technik geht:** Perlenplatz, Auto-Regear und Dropper sind im Spiel nachgeprüft.
    - Gibt es keine Spitzhacke zu kaufen, macht er sich welche aus Eisenbarren oder wartet auf neue Angebote, statt aufzuhören
    - Er rechnet vor jedem Stück nach, ob das Geld reicht, und spart an den Blöcken statt an den Kisten
    - Geld alle? Er sagt Bescheid. Mehr geben: `!baue die Stash mit 200 Tausend weiter`
    - Fertige Blöcke reißt er nicht mehr heraus, wenn er auf Ersatz wechselt
  - **Neu in 1.85.4: **Der Hol-Bot bleibt seltener hängen.**
    - Lag Schnee, Gras oder eine Blume vor einem Block, stand er manchmal nur da. Das ist behoben.
    - Beim Eingraben baut er Brücken über große Höhlen, statt aufzugeben, und er gräbt sich nicht mehr auf Eisbergen ein.
    - Er rechnet aus, welche Spitzhacke sich für die Stash lohnt: viele billige oder eine mit Effizienz.
    - Wird er in einem Menü angegriffen, macht er es zu und wehrt sich, auch gegen Eisbären und Wölfe.
    - Kommen viele Monster, läuft er nicht mehr mitten hinein.
  - **Neu in 1.85.3: **Die große Stash baut er jetzt etwa doppelt so schnell** und läuft dabei weniger herum.
    - Er schaut sich erst die Preise im Auktionshaus an und nimmt dann überall dasselbe Material. Gibt es etwas nicht, kauft er gleich den Ersatz.
    - Kisten, Spitzhacken und die Technik gehen nicht mehr leer aus, wenn das Geld knapp wird.
    - Nach jedem Stück sagt er, wie lange es noch dauert.
    - Viele Hänger behoben: Gerüst auf Glasscheiben, Höhle unter dem Pearl-Schacht, Wasser läuft aus dem Aquarium, klettert zum Schluss durch die eigene Decke.
  - **Neu in 1.85.2: **Stash: weniger Hänger, Technik geht wirklich**
- Der Bot bleibt nicht mehr hängen, wenn sein Inventar voll ist oder wenn er beim Bauen außen um die Halle herumläuft.
- Fehlt am Auto-Regear ein Stück Redstone, macht er die Stelle noch einmal auf und legt es nach.
- Das Aquarium wird überall voll, nicht nur zur Hälfte.
- Er schätzt vorher, ob dein Geld für die große Stash reicht. Wird es knapp, nimmt er billigere Blöcke und sagt dir Bescheid.
- Beim Bauen schaut er schon zum nächsten Block.
  - **Neu in 1.85.1: **Der Bot bleibt beim Bau der großen Stash nicht mehr hängen.** Stirbt er, kauft er sich neue Ausrüstung und baut weiter. Fällt er in eine Höhle, findet er zurück.

- Craften großer Mengen geht viel schneller
- Volles Inventar hält ihn nicht mehr auf
- Zum Schluss bessert er oben mit einem Gerüst aus und baut es wieder ab
- Auto-Regear und Pearl-Platz klappen auch über Höhlen
- Am Ende sagt er ehrlich, wie viele Fehler man noch sieht
  - **Neu in 1.85.0: **Große Stash im Überleben:** Der Bot baut die große Halle jetzt auch ohne Kreativmodus fertig: Auto-Regear, Gamble-Teil, Pearl-Platz, Aquarium und Rüstungsständer.
Er wirft sein eigenes Baumaterial nicht mehr weg, kauft auch mit fast vollem Inventar nach und befreit sich, wenn er sich eingebaut hat.
Einzelne Blöcke hinter Glas oder in der Wand können fehlen, er sagt am Ende, wie viele.
  - **Neu in 1.84.0: **Im Kreativ-Modus baut dir der Bot eine riesige Stash:** `!baue eine Stash`. Er fliegt, holt sich alles aus dem Kreativ-Inventar, höhlt tief unter dir den Raum aus und baut in etwa 7 Minuten eine zweistöckige Halle: 168 Doppelkisten, Galerie, große Treppe, Kuppel mit Kristall-Leuchter, Aquarium mit Axolotln.
    - Auto-Regear unter dem Balkon: Rüstung und Items in die 6 Werfer legen, hineinstellen, Notenblock rechts anklicken – schon bist du ausgerüstet.
    - Pearl-Platz: an den Rand stellen, gerade nach unten werfen, weggehen. Klappt jemand die Falltür zu, bist du wieder da.
    - Gamble-Ecke: zwei Dropper, ein Knopf.
    - `!baue eine Stash hier` baut genau da, wo du stehst. Stoppen: `!hol stop`. Stehen da schon Kisten, sagt er Bescheid statt sie zu zerstören.
  - **Neu in 1.83.0: **Versteckte Base bauen:** Sag `!hol baue eine sichere Base mit 100 Mio` (oder „einfache“, „schöne“, „schöne sichere“). Der Bot liest die Befehle deines Servers, kauft im Shop und Auktionshaus, bestellt über `/orders`, was es nicht gibt, geht weit weg, gräbt sich ein, macht den Eingang zu und baut den Raum aus.
    Nennst du kein Geld, fragt er groß auf dem Bildschirm; antworte mit `!hol 100 Mio`. Mehr gibt er nie aus. Ohne Shop macht er alles selbst. Weiterbauen nach einer Pause: `!hol baue weiter`.
    Getestet nur mit einem nachgebauten Shop-Server: Auf deinem echten Server können die Menüs anders aussehen. Fang dort mit wenig Geld an.
  - **Neu in 1.82.0: **Höhlen statt Strip-Mine:** Der Hol-Bot sucht jetzt zuerst Höhlen und holt auch Erz oben an den Wänden. Frag ihn mit `!hol wie hast du das gefunden`.

**Schnelles Durchspielen:** `!hol durchspielen` macht nur noch das Nötigste (Holzspitzhacke, Steinspitzhacke, Axt, ein Schild, etwas Eisen). Mit `!hol durchspielen sicher` geht es wie früher mit voller Rüstung.

**Drei Cheat-Modi** (nur eigene Welt und Mod-Server): `!hol modus 1` = voll, `!hol modus 2` = etwas, `!hol modus 3` = ohne Cheats (Standard). Auch per Rechtsklick auf den Hol-Bot im Menü.

**Besser im Kampf:** Schild gegen Creeper und Skelette, enge Gänge mauert er vor Monstergruppen zu. Er merkt sich außerdem, wobei er viel Zeit verloren hat, und macht es beim nächsten Mal anders.

**Ehrlich:** Ganz durchgespielt ohne Tod hat er in den Tests noch nicht.
  - **Neu in 1.81.0: **Hol-Bot überlebt mehr und hängt seltener fest.** Er ertrinkt nicht mehr an Kanten unter Wasser, findet ganz unten schneller Lava für das Obsidian und kann auch von Seelensand aus Brücken bauen.
    - Vor Skeletten geht er von Klippen weg. Ist sein Rucksack voll, wirft er überflüssige Steine weg, statt an Ofen oder Werkbank stehen zu bleiben.
    - Er merkt sich, wo Lohen und Wasser waren. Kommt er beim Graben nicht voran, versucht er es woanders. Erz durch Wände zählt er nicht mehr mit.
    - Das ganze Spiel schafft er von null an noch nicht ohne Tod.
  - **Neu in 1.80.0: **Der Hol-Bot ist viel schneller unterwegs und stirbt seltener im Nether (ohne Hacks).** Mit dem Boot fährt er um Inseln herum statt auszusteigen, an Land läuft er außen herum statt sich durch Berge zu graben, und liegt das Endportal unter dem Meer, taucht er direkt darüber. Im Nether sucht er im offenen Gelände statt in Tunneln. Er sammelt alle Enderperlen am Stück, lässt friedliche Zombie-Piglins in Ruhe, baut sich vor wütenden Gruppen hoch und duckt sich an Lavakanten. Im Erdloch isst er jetzt wirklich.
  - **Neu in 1.79.0: **Der Hol-Bot spielt schlauer (ohne Hacks).** Er schläft nachts in einem kleinen Zimmer unter der Erde, benutzt bis zu 4 Öfen auf einmal und gräbt sich zur Lava hinunter, wenn er oben keine sieht. Witherskelette besiegt er jetzt mit Schild und Abstand, auch zwei auf einmal. Er merkt sich, wo die Netherfestung ist und welche Teile er schon abgesucht hat, und erkennt einen Spawner sofort. Bei der Suche nach Tieren läuft er nicht mehr im Kreis.
  - **Neu in 1.78.0: **Der Hol-Bot kämpft gegen Endermen wie ein Profi – und holt wieder Enderperlen.** In 1.77.0 konnte er wegen eines Fehlers keine Perlen holen, das ist behoben. Er fängt den Schlag mit dem Schild ab und schlägt dann selbst zu (im Test 10 Endermen hintereinander besiegt, ohne zu sterben).
  - Er passt beim Kämpfen auf Abgründe und Lava auf und baut sich auf Brücken nicht mehr den Boden weg.
  - **Neu in 1.77.0: **Der Hol-Bot besiegt den Enderdrachen allein – ohne Hacks.** Er nutzt nur noch, was ein normaler Spieler auch sieht. Er schießt die Kristalle ab, bricht die Käfige auf und geht danach durchs Portal nach Hause (im Test 2 Siege hintereinander, der letzte in gut 7 Minuten).
  - Hexen greift er jetzt an, statt wegzulaufen, und er isst auch direkt nach dem Blocken mit dem Schild.
  - Zuckerrohr, Ton und Sand sucht er am Ufer.
  - **Neu in 1.76.0: **Der Hol-Bot findet aus dem Nether zurück:**
- Die Mod merkt sich jetzt jedes Netherportal, durch das du gehst, auch ohne Bot.
- Vor langen Brücken zählt er, wie viele Blöcke er braucht, und holt sie zuerst.
- Bei Lag hält er eine Stelle nicht mehr fälschlich für einen geschützten Bereich.
- Steht er hoch oben auf einer dünnen Brücke, gräbt er sich nicht mehr selbst den Boden weg.
  - **Neu in 1.75.0: **Der Hol-Bot überlebt im Nether länger:**
- **Lava:** Er schwimmt zum Ufer oder baut sich mit Blöcken heraus. In der Oberwelt löscht er danach das Feuer mit dem Wassereimer.
- **Endermen:** Er baut ein kleines Dach, unter das sie nicht passen, lockt sie an und kämpft von dort.
- Er baut keine langen Brücken über Lava mehr, nur um einen Enderman zu holen.
- Hängt er an einer zu hohen Stufe, merkt er es schneller.
  - **Neu in 1.74.0: **der Hol-Bot baut Ausrüstung auf Zuruf.** `!hol eisenspitzhacke`, `!hol eisenrüstung`, `!hol diamantschwert`, `!hol schild`, `!hol steinschwert`: Alles, was er dafür braucht, holt und schmilzt er selbst und hört auf, wenn es fertig ist. Bei `!hol diamanten`, `gold` oder `redstone` ohne passende Spitzhacke baut er sie jetzt zuerst, statt abzulehnen. Neu ist auch `!hol schmelzen`. Dasselbe geht mit `!ki mach mir eine Eisenrüstung`.
    Behoben: Steht ein Tier im Weg, stellt er den Ofen woanders hin.
  - **Neu in 1.73.0: **eigener Musik-Player und der Hol-Bot kämpft gegen Lohen mit Pfeil und Bogen.** Musik (mp3, ogg, wav) in den Ordner `config/survivalhelfer/musik` legen (`!musik ordner` öffnet ihn), dann `!musik`, `!musik <Name>`, `weiter`, `zurück`, `lauter`, `leiser`, `zufall`, `liste`, `stopp`. Eine Karte zeigt das Lied, verschiebbar im HUD-Editor. mp3 liest die Bibliothek JLayer (LGPL).
    Vor dem Nether besorgt sich der Bot beim Durchspielen jetzt Bogen und Pfeile. In der Lohen-Falle schießt er aus der Deckung und holt die Ruten in kurzen Ausfällen.
  - **Neu in 1.72.0: **Neu in 1.72.0:** Das Menü hat jetzt Spalten: Jede Zeile hat ihren Schalter, Rechtsklick klappt die Einstellungen direkt darunter auf (Regler, Taste, Schalter). Die anderen Ansichten gibt es weiter, umschalten mit Tab. Die Anzeigen im Spiel sind ruhiger.

**`!haus bewohner`:** Der Hol-Bot holt einen Dorfbewohner nach Hause. Er setzt ihn in ein Boot, zieht es an einer Leine heim, baut einen Zaun und stellt einen Arbeitsblock dazu. Danach geht `!hol handeln` direkt am Haus.
  - **Neu in 1.71.0: **Neu in 1.71.0:** Das Menü hat ein neues Aussehen: Reiter oben, darunter ruhige Karten mit Schaltern und kurzer Erklärung.
Mit Tab (oder unter Einstellungen → Ansicht) wechselst du zwischen Reitern, Spalten und Karten.
Unter „Einstellungen“ gibt es jetzt Configs: Speichere, was an ist und wie es eingestellt ist, und lade es später mit einem Klick.
  - **Neu in 1.70.0: **Neu in 1.70.0:** Der Hol-Bot lernt aus seinen Fehlern. Stirbt er oder wird es knapp, merkt er sich, woran es lag, und ist dort beim nächsten Mal vorsichtiger.
Um gefährliche Stellen macht er einen Bogen, und was er zweimal nicht erreicht hat, lässt er aus.
Ansehen: `!hol was hast du gelernt`. Löschen: `!hol vergiss was du gelernt hast`. Ausschalten geht im Menü mit Rechtsklick auf den Hol-Bot.
  - **Neu in 1.69.0: **Neu in 1.69.0:** Viele neue Hacks: Scaffold, Safe-Walk, Parkour, Schnell-Klettern, No-Slow, Inventar-Laufen, Elytra-Wechsel, Auto-Rüstung, Truhen-Leerer, Nachfüllen, Auto-Angeln, Auto-Ernte, Ader-Abbau, Schnell-Perle, Kein Rückstoß, Reichweite, Anker-Helfer und Kein Nebel.
Das Menü (Rechts-Shift) zeigt jetzt alle Bereiche nebeneinander als Spalten. Mit Tab wechselst du zur Karten-Ansicht und zurück.
Neue Anzeigen unter „Aussehen“: Ziel, Rüstung, Tasten mit CPS und eine Status-Leiste. Verschieben geht mit „HUD bearbeiten“.
Die Crystal-Aura rechnet den Schaden aus und passt auf dein Leben auf.
  - **Neu in 1.68.0: **Der Hol-Bot macht jetzt, was du sagst.** `!hol such ein Dorf` (auch Fluss, Meer, Strand, Wald, Wüste, Berge, Dschungel … oder Tiere: `such Schafe`), `!hol geh im Fluss schwimmen`, `!hol geh schlafen`, `!hol geh nach hause`. Bisher sagte die KI Ja, und es passierte nichts.
    Mit `!ki` geht dasselbe, klare Sätze starten sofort ohne langes Nachdenken. Kann er etwas nicht, sagt er das jetzt ehrlich.
    Lange Suche: Nachts gräbt er sich ein (wenn er keine gute Rüstung hat) und sucht am Morgen weiter. Alle 3 Minuten sagt er, wie weit er ist.
    „Ich bin da“ kommt nicht mehr, wenn er noch gar nicht da ist.
  - **Neu in 1.67.0: **`!sauber`: Vom Client ist nichts mehr zu sehen.** Keine Anzeigen, Markierungen und Meldungen, kein X-Ray. Der Hol-Bot arbeitet weiter. Nochmal `!sauber`: alles wieder da (auch als Kachel unter Aussehen, mit eigener Taste). Das ändert nur dein Bild, für den Server bleibt alles gleich.
    Hol-Bot: bridgt etwa viermal so schnell (über Lava weiter vorsichtig) und springt mit einem Wassereimer von Klippen, statt außen herum zu laufen.
    Kill-Aura: legt erst los, wenn du die Angriffstaste länger als 0,5 Sekunden hältst, und hört beim Loslassen auf (Rechtsklick auf die Kachel: Zeit ändern, ganz links = haut immer).
    `!hol handeln`: gibt Dorfbewohnern ohne Beruf einen (Pfeilmachertisch, Komposter) und verkauft dem Pfeilmacher Stöcke.
    Bilder-KI: Klappt ein Bild nicht, steht deine Beschreibung nicht mehr im Protokoll.
  - **Neu in 1.66.0: **`!hol handeln`: Der Hol-Bot handelt im Dorf.** Er geht von einem Dorfbewohner zum nächsten, verkauft, was übrig ist (Weizen, Karotten, Kartoffeln, Stöcke, Kohle …), und kauft dafür bessere Rüstung und besseres Werkzeug, Essen, Enderperlen und Pfeile. Neue Rüstung zieht er gleich an. Diamanten, Werkzeug und Bücher verkauft er nie. Steht dein Haus neben einem Dorf (`!haus dorf`), macht er das bei `!haus besser` mit.
    Bambus: Braucht er bei `!hol besser` oder `!hol durchspielen` Holz und steht Bambus näher als ein Baum, macht er daraus Bretter. Den allerersten Stamm holt er immer vom Baum, denn Bambusblöcke gehen nur an der Werkbank.
    Im Meer schwimmt er jetzt zum nächsten Land, statt im Wasser zu graben.
  - **Neu in 1.65.0: **Der Hol-Bot kann fliegen.** Hat er eine Elytra und mindestens 4 Raketen (ohne Sterne) dabei, fliegt er in der Oberwelt Strecken ab 150 Blöcken: Er zieht die Elytra an, startet, gleitet weit, landet und zieht den Brustpanzer wieder an. Beim Essensuchen landet er, wenn er unterwegs Tiere oder Felder sieht.
    `!hol flieg 100 200` schickt ihn zu x=100 z=200. `!hol benutz nicht die Elytra` verbietet es, `!hol du darfst die Elytra wieder benutzen` erlaubt es wieder.
    Behoben: Bei `!hol essen` blieb er manchmal stehen, wenn ein Tier hinter einer Wand war.
  - **Neu in 1.64.0: **Der Hol-Bot denkt mehr mit.** `!hol essen` nimmt jetzt Felder, Heu, Melonen, Beeren und Tiere, backt Brot und zieht mit Knochen selbst Weizen. Er macht weiter, bis das Inventar voll ist oder du `!hol stop` schreibst; mit Zahl (`!hol essen 30`, `!hol brot 20`) hört er dort auf.
    Mit ihm reden: `!hol keine Tiere töten`, `!hol keine Höhlen`, `!hol du darfst wieder Tiere jagen`, `!hol was machst du`, `!hol notizen`. Er merkt sich je Welt, wo er Tiere und Felder gesehen hat.
    Für Erz geht er zuerst durch Höhlen und gräbt nur, wenn es keine gibt. Liegt das Eisen im Loch, macht er sich den Weg frei. Klappt ein klarer Auftrag an einer Stelle nicht, geht er woanders hin.
    Es steht nirgends mehr, was er gerade macht (wieder einschalten: Rechtsklick auf die Kachel oder `!hol anzeige an`).
  - **Neu in 1.63.0: **Der Hol-Bot überlebt mehr.** Am Lohen-Spawner baut er schneller eine Deckung, schlägt mit kritischen Treffern zu, lockt die Lohen an und holt die Ruten, ohne hinauszulaufen. Das dauert aber noch lange.
    Behoben: Hatte er einen Block nur angefangen abzubauen, konnte er manchmal weder essen noch den Schild heben.
    Im Loch mauert er sich jetzt auch in einer Ecke ein, wenn die Monster noch weit genug weg sind.
  - **Neu in 1.62.0: **Bücherregale und Haus am Dorf.** „!haus besser“ holt Leder und Zuckerrohr und baut jedes Mal bis zu 3 Bücherregale in die Wand um den Zaubertisch (höchstens 14, damit gehen Zauber bis Level 29). Dafür muss schon ein Zaubertisch stehen („!haus zaubern“).
    „!haus dorf“ sucht ein Dorf und baut dein Haus daneben. Die Häuser der Dorfbewohner bleiben ganz.
    Der Hol-Bot stellt die Werkbank jetzt auch auf Schnee hin und versteht mehr deutsche Blocknamen wie Erde und Kies.
  - **Neu in 1.61.0: **Hol-Bot kämpft klüger.** Im Loch tut er nicht mehr so, als würde er weglaufen: Er wehrt sich, baut sich hoch oder macht das Loch zu. Fernen Pfeilen weicht er aus, im Wasser haut er einmal zu und schwimmt weiter, und mit Blöcken mauert er sich in einer Ecke ein.
    Er kämpft jetzt mit Kill-Aura (Schalter „Kill-Aura im Kampf“ im Rechtsklick-Menü der Kachel) und hüpft nicht mehr herum, wenn er eingebaut ist.
    Er arbeitet weiter, wenn du das Menü (rechte Umschalttaste), den Chat oder ein anderes Fenster offen hast.
    **Mace-Helfer:** zielt voraus, wo der Gegner gleich ist, und dreht sich weicher.
  - **Neu in 1.60.2: **Kein „[Behalten]“ mehr bei den KI-Bildern.** Die Mod speichert sie jetzt gar nicht mehr. „[Groß ansehen]“ zeigt sie nur an, und beim Verlassen der Welt sind sie weg.
  - **Neu in 1.60.1: **Rutscht nicht mehr in Lava:** Baute der Hol-Bot einen Block direkt an einer Kante ab, konnte er beim Aufsammeln hinunterfallen. Jetzt schleicht er dort durchgehend und geht am Ende erst zurück auf festen Boden.
  - **Neu in 1.60.0: **`!haus besser` legt ein Zuckerrohrbeet an:** Hat der Hol-Bot einen Eimer, gräbt er neben dem Haus ein Wasserloch und pflanzt vier Zuckerrohre rundherum.
    **Sicherer im Wasser:** Vor Ertrunkenen schwimmt er sofort weg, statt im tiefen Wasser zu kämpfen. Beim Suchen läuft er nicht mehr hinaus aufs Meer.
    **Hausbau am Hang:** Er füllt jetzt auch Löcher direkt an der Kante und baut nicht mehr dreimal hintereinander am selben Haus.
    **Dein altes Haus bleibt stehen:** Nach `!haus neu` nimmt er es nicht mehr als Steinbruch. Und er gräbt nicht mehr im Haus oder direkt vor der Tür los.
    Das Gehege baut er dreimal so schnell, und statt „Gestoppt“ steht da jetzt, dass er erst etwas anderes macht.
  - **Neu in 1.59.0: **`!haus besser` baut ein Gehege mit Kühen:** Der Hol-Bot baut einen Zaun mit Doppeltor, lockt zwei Kühe mit Weizen hinein, füttert sie und schlachtet nur, was zu viel ist.
    **`!haus zaubern`** holt sich jetzt auch ohne Vorrat alles selbst. Findet er Schafe, baut er ein Bett. Sonst wartet er die Nacht im Haus ab.
    **Er lebt länger:** Kommt im engen Gang eine Gruppe Monster, mauert er hinter sich zu. Er fällt nicht mehr beim Hochbauen in Höhlen, macht sich früh einen Schild und gräbt sich nicht mehr im Wasser ein.
    **Kein Ruckeln mehr:** Minecraft hat die Bildrate nach einer Minute ohne Maus auf 30 und nach zehn Minuten auf 10 gebremst. Solange der Bot läuft, passiert das nicht mehr.
    Dazu viele kleine Hänger behoben (Dach, Werkbank im Dschungel, volles Inventar, Samen am Hang, Wasser im Feld).
  - **Neu in 1.58.0: **Neuer Modus `!haus`.** Der Hol-Bot sucht einen Platz, holt das Material und baut ein Haus
    mit Tür, Kisten, Ofen, Fackeln und Weizenfeld. `!haus besser` macht es schöner (Holzboden, Fenster, Licht, Bett; nachts schläft er
    dort). `!haus zaubern` baut einen Zaubertisch und verzaubert deine Ausrüstung (einfache Verzauberungen, noch ohne Bücherregale).
    Dazu: `!hol lapis` und `!hol redstone` graben jetzt gezielt in der richtigen Tiefe. Der Bot treibt beim Obsidian nicht mehr in die
    Lava ab, macht sein Schutzloch erst auf, wenn oben kein Monster mehr wartet, und hält das eigene Feld nicht mehr für geschützt.
  - **Neu in 1.57.0: **Auto-MLG ist viel zuverlässiger.** Er rechnet jeden Sturz genau voraus. Windkugel: im Test 28 von 28 Stürzen ohne
    Schaden (vorher ging es ab 30 Blöcken meistens schief). Süßbeeren, Netz, Ranken und Pulverschnee setzt er früher und legt wenn nötig ein
    bis zwei Blöcke drunter. Der Hol-Bot nimmt jetzt auch Boote, die herumliegen oder am Ufer schwimmen, und merkt Spawn-Schutz sofort.
  - **Neu in 1.25.0 (ungetestet):** Findet er unter der Erde nichts und kommt nicht weg, gräbt er sich eine Treppe
    nach oben und sucht dort weiter. Er bewegt sich ruhiger: kein Zittern mehr, wenn er schon auf etwas schaut,
    direkter Weg ohne Schlenker, gleichmäßiges Sprinten, gegen Monster läuft er gerade drauf (Kreisen nur gegen Spieler).
  - **Neu in 1.56.0: Bilder der Bilder-KI sind privat.** Sie werden nicht mehr gespeichert: Beim Verlassen der Welt sind Bild und
    Frage weg, und beides steht auch nicht im Protokoll. Nur „[Behalten]“ unter dem Bild legt es zu den Screenshots.
    Menschen sehen jetzt wie auf einem Foto aus, nicht mehr wie Puppen, und sind von Kopf bis Fuß drauf (1.56.1).
  - **Neu in 1.55.0: echte Bilder-KI.** Im SO₄²⁻-Launcher unter „KI“ einmal laden (etwa 9,4 GB, Windows, bleibt bei Updates da).
    Danach malt „!ki mal mir …“ alles Mögliche: Die KI (Z-Image-Turbo über stable-diffusion.cpp) malt auf dem eigenen PC, die Mod
    zeigt das Bild als farbige Pixel im Chat. „[Groß ansehen]“ zeigt es ganz.
    Ohne die Bilder-KI gibt es weiter die eingebauten Bilder, die auch mit „Pixelbild“ im Satz kommen.
  - **Neu in 1.54.0: `!ki` malt farbige Bilder.** „!ki mach ein Bild“ zeigt etwas Zufälliges, sonst einfach sagen, was: jedes Item,
    viele Blöcke, alle Mobs (mit „ganz“ oder „groß“ einige von Kopf bis Fuß), dazu Baum, Auto, Haus, Herz, Regenbogen und mehr. Das geht sofort
    und ohne Ollama. Menschen kann man beschreiben („eine Frau mit blonden Haaren und blauem Kleid“) und danach ändern („mach die
    Haare rot“, „gib ihr eine Brille“). Unter jedem Bild steht die Frage, ob es in den öffentlichen Chat soll; dort sehen es die
    anderen ohne Farben, als Punktmuster.
  - **Neu in 1.53.0: `!ki` ist viel schneller und startet Ollama selbst.** Bei jeder Frage geht nur noch die Anleitung mit, die
    dazu passt. Vorher war sie so lang, dass `!ki` ohne passende Grafikkarte nach drei Minuten abbrach. Läuft Ollama nicht,
    startet die Mod es. Klare Sätze wie „!ki mach Fullbright an“ oder „!ki der Hol-Bot soll Mending holen und danach Netherit“
    gehen sofort, ohne KI. Dauert es lange, sagt die Mod, ob Ollama deine Grafikkarte benutzt.
    **Auto-MLG** klappt auch auf Blättern (schleicht dafür) und mit Beeren, Leiter, Netz, Schleim, Heu, Pulverschnee und Enderperle.
    **Simple Voice Chat** ist beim SO₄²⁻-Launcher dabei (sprechen geht nur auf Servern, die es auch haben).
  - **Neu in 1.53.0: Der Hol-Bot kämpft und läuft besser, und der Bildschirm ist ruhiger.** Gegen Monster schlägt er
    aus voller Reichweite zuerst zu und weicht zurück, bis der nächste Schlag geht. Creeper stößt er weg und rennt, sobald sie
    zischen. Er läuft schräg und in Kurven statt von Block zu Block, geht nur noch ins Wasser, wenn der Weg außen herum viel
    länger wäre, und krault dort. Die Sicht folgt beim Bot weich in jedem Bild. Beim Durchspielen macht er keine Denkpausen und
    sucht nicht mehr planlos nach Tieren. Solange er läuft, siehst du nur noch Basen, sonst nichts (abschaltbar), und deine
    eigenen Lauf- und Kampf-Helfer machen Pause. Pie-Chart: winzig, ohne Kasten, nur noch Kisten, Spawner und Ähnliches.
    Item-Namen mit Anzahl beim Schleichen. Freecam: Taste **B** steuert deine Figur wie bei einer Drohne, 2x W schneller, 2x S langsamer.
  - **Neu in 1.52.0: Lohen.** Das Häuschen zum Erholen steht jetzt gut 17 Blöcke vom Lohen-Spawner entfernt und außer Sicht:
    So macht der Spawner Pause, während der Hol-Bot isst. Er bleibt an einer Lohe dran, bis sie besiegt ist, greift nur
    einzelne an und läuft weg, sobald zwei direkt an ihm sind. Den Schild hebt er erst kurz vor dem Einschlag.
    Im Test: 22 besiegte Lohen und 11 Ruten in acht Läufen, mit 1.51.1 eine Lohe und keine Rute in drei Läufen.
    Ehrlich: Er stirbt am Spawner noch etwa so oft wie vorher, sieben Ruten in einem Leben sind weiter die Ausnahme.
  - **Neu in 1.51.1: Endermen.** Der Hol-Bot lässt gegen wütende Endermen den Schild oben und senkt ihn nur zum Zuschlagen.
    Er isst und baut nicht mehr, während einer neben ihm steht, und bleibt nicht mehr minutenlang auf einem Turm stehen,
    wenn seine Schläge nicht ankommen.
  - **Neu in 1.51.0: Der Hol-Bot kämpft und überlebt im Nether besser.**
    - Schild-Reflex: Fliegt ein Feuerball oder Pfeil auf ihn zu, dreht er sich hin und hebt den Schild.
    - Gegen Lohen hält er den richtigen Abstand, läuft aktiv zu ihnen hin und baut sich am Spawner ein kleines
      Häuschen, in dem er isst und sich erholt.
    - Lavagrube ohne Rand: Er setzt sich einen Block in die Lava und steigt darauf heraus.
    - Vor tiefen Kanten und Lava bremst er ab, statt mit Schwung hineinzulaufen.
    - Stirbt er direkt am Lohen-Spawner, läuft er nicht ohne Rüstung dorthin zurück.
    - Wird er geschlagen, macht er das Inventar sofort zu und nimmt die Waffe in die Hand.
    - Enderperlen im Wirrwald: im letzten Test drei Stück in sechs Minuten, ohne zu sterben (dreizehn sind das Ziel).
    - Ehrlich: Der Kampf am Lohen-Spawner klappt noch nicht zuverlässig. Im Test hat er einmal alle sieben Ruten geholt,
      in den meisten Versuchen aber nur wenige oder keine, und oft ist er dabei gestorben.
  - **Neu in 1.50.0: Der Hol-Bot kommt jetzt von null bis in die Netherfestung.** Im Test (Testwelt, ohne Hilfe): Holz,
    Stein, Essen, Eisen, volle Eisenrüstung, Diamanten. Danach (mit neuer Ausrüstung) Goldstiefel, Feuerstein, zehn
    Obsidian, Portal bauen und anzünden, in den Nether, Festung finden.
    - Vorsorge: Vor dem Abstieg nimmt er Essen, Holz und drei Steinspitzhacken mit und schont die gute Spitzhacke.
    - Luft holen: Bevor er ertrinkt, schwimmt er immer zur nächsten Luft. Aus Lava und Feuer geht er sofort heraus.
    - Creeper: Mit Schild und Schwert kämpft er gegen einen einzelnen Creeper, statt nur wegzulaufen.
    - Wege: findet durch dicken Stein, meidet offene Höhlen, gräbt nicht mehr am Wasser los und nicht in Lavataschen.
    - Nach dem Tod baut er erst Werkzeug und holt dann seine Sachen, auch tief unten und im Nether.
    - Feuerstein: Er stellt Kies hin und baut ihn ab, bis einer herausfällt. Fahrten über breites Wasser macht er mit dem Boot.
    - Kein Platz für Werkbank oder Ofen? Dann gräbt er sich eine kleine Nische.
    - Nether: Er geht nie halb verletzt weiter, gräbt sich bei wenig Leben ein, isst und kämpft dann weiter.
    - Fangnetz: Ein Fehler in einer Funktion der Mod lässt nicht mehr das ganze Spiel abstürzen.
    - Auto-Essen öffnet nicht mehr aus Versehen die Kiste oder den Ofen, auf den du schaust.
  - **Neu in 1.49.0: Der Hol-Bot kann (fast) alles, was man zum Durchspielen braucht**
    - **`!hol durchspielen`**: eigener Modus mit 7 Etappen. Er sucht Lava und Obsidian, baut das Portal, sucht eine
      Netherfestung, sammelt Lohenruten und Enderperlen, stellt Enderaugen her, findet mit zwei Würfen das Stronghold, gräbt
      sich zum Endportal (auch unter dem Meer), schießt die Endkristalle ab, besiegt den Drachen und geht nach Hause.
    - **Neue Wegfindung** für lange Strecken: läuft, springt, schwimmt, gräbt, baut Brücken und baut sich hoch.
    - **Klüger kämpfen**: baut sich gegen starke Gegner einen kleinen Turm und schlägt von oben, schaut Endermen nicht mehr
      aus Versehen an, trägt im Nether Goldstiefel und lässt Piglins dann in Ruhe.
    - **Aufräumen**: Wird das Inventar voll, wirft er unnützen Kram weg. Vorher konnten beim Craften Sachen verloren gehen.
    - Beim Graben macht er keine Kisten, Öfen und Portalrahmen mehr kaputt.
  - **Neu in 1.48.0: Flugbahn mit Treffer-Anzeige, PvP-Optik, weniger voll, Besuchte Orte**
    - **Flugbahnen** neu: Trifft dein Schuss jemanden, leuchtet er grün und es steht „Trifft: …“ dran (Freunde orange). Sonst wird
      der Block markiert, auf dem er landet. Der Bogen fängt an der Hand an. Tränke und Erfahrungsflaschen stimmen jetzt auch.
    - **PvP-Optik** (Seite Aussehen): Kleine Offhand, Low Fire, Keine Explosion, Kein Totem-Bild, Kein Wackeln. Nur Optik.
    - **Übersicht „einfach“** ist viel leerer: Namen und kräftige Farben nur da, wo du hinschaust. Spieler, neue Basen und der Weg
      bleiben immer beschriftet. Pfeile nur zu Dingen, die nicht schon im Bild sind. Die Liste rechts kommt nur kurz beim Umschalten.
    - **Besuchte Orte:** Warst du schon in einer Base oder bei einem Spawner, zeigen Weg und Pfeil nicht mehr dorthin
      (je Welt/Server gemerkt; Rechtsklick auf Base-ESP: ausschalten oder alles vergessen).
  - **Neu in 1.47.0: Bot-Fenster in der Freecam, dünner Weg-Strich, Zeltlager**
    - **Bot-Fenster:** Arbeitet der Hol-Bot, während du in der Freecam bist, zeigt ein kleines Fenster unten rechts live,
      was er sieht, was er macht und wie viele Herzen er hat. Größe, Bilder pro Sekunde und aus: Rechtsklick auf Freecam.
      Geht auch mit Sodium (getestet mit 0.9.2).
    - **Weg-Strich** ist jetzt ganz dünn und halb durchsichtig, mit sanftem Schimmer statt hellem Licht.
    - **Zeltlager** (Zelt, Bett, Lagerfeuer oder Trampelpfad, höchstens 3 Kisten, keine Werkbank, kein Ofen) aus Datapacks
      und Struktur-Mods zählen nicht mehr als Base.
    - Die Freecam zoomt nicht mehr mit, wenn deine Figur rennt.
  - **Neu in 1.46.0: weniger Lag, schönere Anzeigen, bessere Erkennung, übersichtlicher**
    - **Viel weniger Lag:** Die Weg-Suche läuft jetzt neben dem Spiel statt mittendrin, Grab-Spuren und Base-ESP merken
      sich, was sie schon geprüft haben. Im Test (13 Anzeigen an) brauchte die Mod rund 90 % weniger Rechenzeit.
    - **Schönere ESPs:** glatte, leicht gefüllte Kästen (Doppeltruhe = ein Kasten), glatte Pfeile, Item-ESP mit weichem
      Lichtstrahl in der Farbe vom Item (Diamant türkis, Netherit lila …), runde Karten.
    - **Übersichtlicher:** Neue Kachel „Übersicht“ (Aussehen): einfach (6 Schilder, 3 Pfeile, das Wichtigste zuerst),
      mehr oder alles. Schilder liegen nicht mehr übereinander oder über den Anzeigen am Rand.
    - **Weg-Linie:** leuchtendes Band am Boden ohne Pfeile; das Licht läuft in die richtige Richtung. Neu: „Nur leichte
      Wege“ (Rechtsklick auf Base-ESP) zeigt den Weg nur, wenn du weniger als 5 Blöcke abbauen musst (Zahl einstellbar).
    - **Bessere Erkennung:** neue Chunks werden zuerst geprüft. Neu erkannt: Waldanwesen, Hexenhütte, Iglu, Pfadruine,
      Schiffswrack, Wüstenbrunnen. Basen auch an Betten, Beton, Äckern, Schienen, Gemälden …; dabei steht, was es ist
      (Haus, Lager, Feld, Redstone-Anlage, Portal).
    - **Menü und Launcher** im neuen Aussehen. Das Mausrad verstellt in den Einstellungen keine Regler mehr aus
      Versehen (nur noch mit Strg).
  - **Neu in 1.45.0: Mace-Helfer genauer und unauffälliger, Hacks bleiben an, Weg-Linie zuverlässiger, Bot dreht wie mit der Maus**
    - **Mace-Helfer:** Nimmt nur noch Gegner, die du beim Fallen wirklich erreichst (nicht den, der weit daneben steht);
      von denen den, bei dem du am wenigsten danebenlandest. Schlägt nur zu, wenn der Schlag jetzt sicher trifft
      (Fadenkreuz drauf, echte Reichweite) – kein Hauen in die Luft mehr. Dreht ruhiger und erst kurz vor dem
      Aufprall. **Wind Charge:** Hast du sie in der Hand und wirfst (Rechtsklick), zielt er nicht – du kannst nach unten
      schauen; erst wenn du wieder fällst, hilft er weiter.
    - **Hacks bleiben an:** Was an war (Fly, ESPs, Mace-Helfer …), ist nach Verlassen und Wiederbetreten (und nach einem
      Neustart) wieder an – nur auf erlaubten Servern. Freecam nicht.
    - **Weg-Linie:** Findet jetzt auch Wege durch viel Fels (sucht ein zweites Mal schneller). Findet er gar keinen, zeigt
      er wenigstens eine gestrichelte Luftlinie (orange, „kein Weg gefunden“); während der Suche „Weg wird gesucht …“.
      Vorher war dann einfach nichts zu sehen.
    - **Verlies/Mine:** Spawner mit Höhlenspinnen oder Schienen daneben = Mine, nicht Verlies.
    - **Bot menschlicher:** Drehen mit Schwung wie mit einer Maus (anfahren, abbremsen, manchmal leicht drüber), beim
      Laufen Kurven statt Ecken, die Hand wandert leicht statt zu zittern. Gilt für Hol-Bot, Kampf, Basen-Suche, Boot.
    *Getestet: Mace-Helfer (naher Gegner getötet, weiter in Ruhe gelassen), Hacks nach Neustart wieder an, Weg durch
    Fels (51 m, 44 Blöcke graben), Mine/Verlies, Bot holt Holz und tötet einen Zombie mit der neuen Drehung.
    Nicht getestet: Wind-Charge-Pause (geht hier nicht gut, das Spiel läuft im Test nur mit 2–3 FPS), Wiederbetreten
    eines echten Servers (nur Neustart getestet), Elytra-Mace.*
  - **Neu in 1.44.0: schönere ESPs, Wege zu Bauwerken, Basen schon ab ein paar Kisten**
    - **Base-ESP schöner:** Schilder mit Farbstreifen, Titel („BASE“ / „Base?“ / Bauwerk) und kleiner Zeile (Entfernung,
      Punkte); weit entfernte Bauwerke (über 100 m) nur klein.
    - **Weg zu Bauwerken:** In der Base-ESP-Kachel Haken „Weg zu: …“ für Basen, Verliese (mit oder ohne Spawner),
      vergrabenen Schatz, Trial Chamber, Ruined Portal, Tempel, Dorf, Mine, Stronghold, Antike Stadt, Netherfestung,
      Bastion, Endstadt … – die Linie führt zum nächsten angehakten Ziel. Standard: Basen, Verliese, Schatz.
      „Weg zeigen ab“ ist jetzt standardmäßig an (25 Punkte). Linie mit Farbverlauf, Schatten, kleinen Pfeilen in
      Laufrichtung; Blöcke zum Graben rot umrandet; am Ziel ein Schild mit Metern, Schritten und Graben.
    - **Verliese werden immer angezeigt** (mit oder ohne Spawner), Bauwerke liegen jetzt genau an den typischen Blöcken
      (z. B. am Spawner) statt in der Chunk-Mitte.
    - **Base schon ab wenig:** Standard-Schwelle 4 Punkte (vorher 12) – 2 Kisten + 1 Fass reichen. Kisten, die über zwei
      Chunks verteilt sind, werden zusammengezählt. In Bauwerken braucht es weiter deutliche Spieler-Zeichen (12 Punkte),
      Sachen weit über/unter einem Bauwerk (Kisten an der Oberfläche über einer Stronghold) zählen trotzdem als Base.
      Neu erkannt: Kisten unter Wasser = „Schiffswrack/Ozean-Ruine“.
    - **Item-ESP schöner:** kleine Karte mit Item-Bild, Name, Anzahl (gleiche Items dicht beieinander zusammengezählt) und
      Entfernung, Farbe nach Seltenheit.
    - **Spieler-ESP schöner:** dünner Rahmen und Karte mit Name, Item in der Hand, Leben (Balken), Rüstung, Entfernung,
      „schleicht“; grün = dein Team, sonst nach Leben.
    *Getestet: Schilder, Weg zum Schatz, Verliese, 2 Kisten + Fass als Base, kein Fehlalarm in der Trial Chamber,
    Item-Karten. Nicht getestet: Spieler-ESP (braucht einen zweiten Spieler), Schiffswrack-Erkennung, Wege zu den anderen
    Bauwerk-Arten. Hinweis: Mit der niedrigen Schwelle meldet er auch mal Kleines wie einen einzelnen Braustand mit Kiste
    (z. B. Dorf-Haus) – Regler „Ab Punkten“ höher stellen, wenn es zu viel wird.*
  - **Neu in 1.43.0: Basen-Suche läuft weiter, fährt Boot, kämpft mehr; Schatz und Verlies ohne Spawner**
    - **Feste Richtung:** `!hol such base west` (auch ost, nord, süd, nordwest …) – er läuft stur in diese Richtung,
      weicht nur kurz aus und kehrt dann auf Kurs zurück. Ohne Richtung behält er seine Richtung jetzt auch nach Pausen
      (Essen, Weglaufen, Ausgraben), statt jedes Mal eine neue zu würfeln. Strecken bis 48 Blöcke am Stück.
    - **Boot:** Wasser voraus und ein Boot dabei → Boot aufs Wasser, einsteigen, geradeaus fahren, am Ufer aussteigen,
      Boot abbauen und einsammeln. Sitzt er aus Versehen in einem Boot, fährt er weiter bis ans Ufer.
    - **Mehr Angriff:** Ein Monster, das ~2 s nervt, wird angegriffen (bis 3 Monster, ab 4 Herzen, mit Waffe; nie Creeper).
    - **Schild:** kommt bei jedem Bot-Auftrag in die zweite Hand und wird auch gegen Monster im Nahkampf zwischen den
      eigenen Schlägen hochgehalten.
    - Fehler behoben: Seine eigene Meldung „Kampf-Sperre“ hat die Kampf-Sperre immer wieder verlängert.
    - **Base-ESP:** Vergrabener Schatz (Kiste bei Chunk-Block 9/9 im Sand, gold) und „Verlies (Spawner abgebaut?)“
      werden jetzt immer angezeigt. Liegt der Spawner im Nachbar-Chunk, gilt es als normales Verlies (kein Fehlalarm).
    *Getestet: Schatz (echter, per /locate) und Verlies ohne Spawner sichtbar; Boot: setzen, 125 Blöcke nach Norden
    fahren, aussteigen, abbauen, einsammeln, weiterlaufen; feste Richtung „nord“; Kampf gegen 2 Zombies (getötet).
    Nicht sicher gesehen: das Schild-Blocken gegen Monster. Nicht getestet: alle anderen Richtungswörter.*
  - **Neu in 1.42.1: „Hell“ geht jetzt auch auf Servern.** Die Nachtsicht kam bisher vom Server-Teil des Mods – das
    ging nur im Einzelspieler (auf Aternos & Co. ist der Mod nicht auf dem Server). Jetzt setzt dein Spiel die Nachtsicht
    selbst (ohne Partikel/Symbol), nur auf freigegebenen Mod-Servern. Gilt auch für X-Ray (macht mit hell).
    *Getestet: auf einem Test-Server ohne Mod nachts an (hell) und aus (wieder dunkel).*
  - **Neu in 1.42.0: kein Ruckeln mehr bei vielen Kisten, Farben je Block, mehr Base-Erkennung**
    - **Ruckeln behoben:** Die Rahmen um Blöcke wurden Pixel für Pixel gezeichnet. Bei vielen Kisten (Spawn!) waren das
      ~15 000–19 000 Zeichen-Befehle pro Bild, jetzt ~600–1000 (ein gedrehter Strich pro Kante). Zusammenfassen der Basen
      nur noch alle 0,5 s.
    - **Eigene Farbe je Block** (Truhen-, Base- und Block-ESP), Aussehen bleibt gleich (dünne, hohle Rahmen): Truhe braun,
      Redstone-Truhe rot, Fass dunkelbraun, Endertruhe dunkellila, Shulker in ihrer Farbe, Kolben grün, Obsidian lila …
    - **Namen kleiner**, jede Sorte nur einmal beschriftet. **Mehrere Pfeile**: einer pro Sorte (höchstens 4), in Ringen
      nach außen, damit sich die Texte nicht überdecken.
    - **Base-Markierung auf der richtigen Höhe** (Mitte der verdächtigen Blöcke statt darüber).
    - **Base-ESP zeigt Mobs, die dazugehören:** Dorfbewohner (grün), Eisengolem (weiß), gezähmte Tiere, Tiere mit Namen
      oder an der Leine (blau), Rüstungsständer – mit Rahmen und kleinem Namen.
    - **Verlies ohne Spawner** (bemooster Bruchstein + 1–2 Kisten): „Verlies (Spawner abgebaut?)“.
    - Fehler behoben: Ein Eisengolem/Dorfbewohner neben einem Kistenlager machte das Lager zum „Dorf“ (Eisenfarm,
      Handelshalle). Jetzt zählen Golem/Dorfbewohner nur bei wenigen Kisten als Dorf.
    - Fehler behoben: Nach einem Teleport kam die Warnung „Base verpasst?“ für eine weit entfernte Base.
    *Getestet: Zählung der Zeichen-Befehle beim Kistenfeld, Farben, kleine Namen, mehrere Pfeile, Markierungshöhe,
    Dorfbewohner/Golem/gezähmter Wolf, Verlies ohne Spawner (Pie-Chart), Golem neben Lager, Teleport ohne Warnung.
    Nicht gemessen: die echten FPS (der Test-Rechner hat keine Grafikkarte und läuft immer mit 2–3 FPS).*
  - **Neu in 1.41.0: Pie-Chart** (Bereich Sehen): Tortendiagramm im HUD mit dem Auffälligen in der Nähe (Kisten,
    Shulker, Endertruhen, Kolben, Rahmen, Köpfe, Obsidian, Kupfer, Sculk …), Legende mit Anzahl. Darunter die
    Einschätzung: „BASE!“ (klare Spieler-Zeichen), „Base?“, „Kann sein“, ein Bauwerk („Wohl: Trial Chamber“, „Endstadt mit
    Schiff (Elytra?)“ bei Drachenkopf/Rahmen) oder „nichts Besonderes“ (im Nether/End mit Vorsilbe). Zählt alle 10 s neu
    (2–30 s), Reichweite 1–6 Chunks, Ecke wählbar. Stücke nach Wurzel der Anzahl, damit 3 Endertruhen neben 2000
    Netherrack sichtbar bleiben. *Getestet: Kistenlager (Base?), mit Endertruhe/Shulker/Kolben (BASE!), Test-Base
    (BASE!). Nicht getestet: Nether, End, Bauwerk-Urteile im Diagramm.*
  - **Neu in 1.40.0: Basen-Suche für den Hol-Bot** (`!hol such base`). Nur in diesem Modus:
    - Läuft lange gerade Strecken, Base-ESP und Grab-Spuren sind automatisch an. Unsichere Base: Meldung mit
      Koordinaten, weitersuchen. Sichere Base (ab 25 Punkten bzw. doppelter Schwelle): Bildschirm leuchtet, Glocke,
      er gräbt sich ein, schleicht und wartet, bis du übernimmst.
    - Unter 16 Essen: nebenbei jagen; Hunger und nichts dabei: kurz jagen, dann weitersuchen.
    - Monster: lieber weglaufen; nervt eins lange und er schafft es (höchstens 2, über 6 Herzen, Waffe): kämpfen.
      Schild kommt automatisch in die zweite Hand.
    - Anderer Spieler zu sehen: eingraben + schleichen (Name unsichtbar). Kommt er näher (unter 24 m, immer näher):
      ausloggen. Kein Spieler mehr für 60 s: weiter.
    - **Kampf-Sperre:** 20 s nach einem Schlag von/gegen einen Spieler (oder einer Meldung mit „combat“/„Kampf“/„PvP“)
      loggt er nicht aus, sondern läuft erst weg und loggt danach aus. Greift ein Spieler an: wehren (über 5 Herzen)
      oder weglaufen.
    - Fast tot (2 Herzen) und wird weiter getroffen: ausloggen (auch erst nach der Kampf-Sperre).
    - Kommt er nicht weiter (z. B. Spawn-Schutz): sagt Bescheid und dreht um. Eingraben erkennt, wenn kein Block
      kaputtgeht, und bleibt dann schleichend stehen.
    - **Ersatz-Rüstung** (immer, wenn der Bot läuft): geht ein Teil kaputt und Ersatz ist dabei, 10 s blaue Frage
      „Ersatz-Rüstung anziehen?“ – `!hol nein` = nicht, sonst zieht er an.
    *Getestet (Einzelspieler): Start, Schild in die zweite Hand, Base gefunden → gemeldet → eingegraben, Rüstungs-Frage
    mit Anziehen und mit „!hol nein“. Nicht getestet (geht nur auf einem Server mit zweitem Spieler): Verstecken vor
    Spielern, Ausloggen, Kampf-Sperre, Wehren gegen Spieler; auch nicht: Spawn-Schutz, Essen holen in diesem Modus.*
  - **Neu in 1.39.0:**
    - **Grab-Spuren** (neu, Bereich Sehen): zeigt unter der Erde, wo ein Spieler gegraben hat – gerade 1×2-Gänge
      (blau), 1×1-Schächte nach unten (rot), Treppen (orange). Fackeln/Schienen im Gang stören nicht. Weite und
      Mindestlänge einstellbar.
    - **Base-ESP: Weg zur Base** (Rechtsklick → „Weg zeigen ab“, Standard aus): grüne Linie zur nächsten Base ab der
      eingestellten Punktzahl, am liebsten durch Höhlen und schon gegrabene Gänge; rot = müsstest du abbauen.
      „Graben vermeiden“ 1–10.
    - **Base-ESP: Bauwerke erkennen**: Trial Chamber (Kupfer/Tuff, Spawner), Dorf (Glocke, Dorfbewohner), Ruined
      Portal (Obsidian/Weinender Obsidian, Netherrack, Gold, höchstens 1 Kiste), Antike Stadt, Stronghold, Mine,
      Verlies, Netherfestung, Bastion, Endstadt, Tempel, Ozeanmonument, Ruinen. Die zählen nicht mehr als Base (außer
      bei klaren Spieler-Zeichen wie Shulker, Endertruhe, Schilder, Rahmen) und stehen grau als „… (keine Base)“ da.
    - **Base-ESP: Zusammenfassen**: Fundstellen im Radius (Standard 25 Blöcke, 0–64) sind EINE Base, Punkte werden
      addiert, nur eine Chat-Meldung.
    - Hole-ESP-Text erklärt jetzt, wofür es ist (Kristall-PvP: sichere Obsidian-Löcher).
    - Unsicher, ob Bauwerk? Dann steht „Struktur/Base? (…)“ da (gelblich).
    - **Base-ESP: echte Block-Umrandungen** (die nächsten 24 verdächtigen Blöcke, jede Sorte einmal mit Namen) statt
      vieler Quadrate. Truhen-ESP umrandet jetzt auch die Blöcke.
    - **Pfeile am Fadenkreuz** zum nächsten Ziel, für Base-, Bauwerke-, Truhen-, Block-, Mob-, Spieler-, Item-ESP und
      Grab-Spuren. Neue Kachel **„ESP-Pfeile“**: an/aus insgesamt, Rechtsklick = Haken-Liste je ESP (+ „Alle“).
      Bauwerke standardmäßig ohne Pfeil.
    - **Block-ESP** (neu): eigene Blöcke aussuchen (Rechtsklick → „Blöcke wählen“, mit Suchfeld), werden umrandet.
    - **Verpasst-Warnung** (Base-ESP): Base nie angeschaut und sie kommt an den Rand der Sichtweite → kurzes helles
      Leuchten in der Mitte mit Pfeil „Base verpasst?“. Immer noch nicht hingeschaut und sicher (ab 25 Punkten bzw.
      doppelter Schwelle) → leiser Glocken-Ton. Einstellbar: aus / Leuchten / Leuchten + Ton.
    - „Fliegen“ heißt jetzt **„Fly“**.
    *Getestet: Pfeile (Base, Truhe, Block), Block-Umrandungen, Block-ESP mit Diamanterz (Auswahl über die
    Einstellungsdatei – das Auswahl-Fenster selbst nicht geöffnet), Verpasst-Leuchten und zweite Stufe (Ton nicht
    gehört, nur ausgelöst gesehen). Gang (26 lang) erkannt, keine Fehlalarme in frischer Landschaft (ein Blick), Weg-Linie zur Test-Base,
    Kistenlager aus 286 Kisten = 1 Base mit 1 Meldung, Bauwerk-Schild erscheint. Nicht einzeln geprüft: jede
    Bauwerk-Art, Treppen-/Schacht-Erkennung, Weg auf Servern mit Anti-X-Ray.*
  - **Neu in 1.38.1:** Mace-Helfer sagt jetzt beim nächsten Wesen, **warum** er es nicht nimmt (z. B. „Steve 12m: 70°
    daneben (erlaubt 58°)“, „nicht unter dir“, „keine Sicht“, „dein Team“, „Ziel Spieler ist aus“). Außerdem: Viele
    Server stecken alle Spieler in ein gemeinsames Team (für die Tab-Liste oder gegen Zusammenstoßen) – dann galten bisher
    alle als „Verbündete“ und wurden nie angegriffen. Jetzt zählt das gemeinsame Team nur noch, wenn es Schläge
    untereinander wirklich verbietet. Gilt für alle Kampf-Hilfen und den Bot. *Getestet: Anzeige im Spiel. Die
    Team-Änderung nicht (geht nur mit einem zweiten Spieler).*
  - **Neu in 1.38.0:** Mace-Helfer stärker und menschlicher: dreht wie eine echte Maus (beschleunigt, bremst ab,
    leichtes Zittern, Zielpunkt wandert), rechnet voraus, wo der Gegner ist, wenn du unten ankommst (aus seiner Bewegung –
    wichtig bei Spielern, deren Tempo dein Spiel sonst nicht kennt), sucht Gegner bis 40 Blöcke. Neu: **Elytra-Wechsel** –
    im Gleitflug berechnet er, wo du landen würdest, wenn du jetzt die Elytra ausziehst; passt das auf den Gegner, zieht er
    den Brustpanzer aus der Leiste an (nur ohne Gleitflug gibt es den Sturz-Schlag), nimmt den Streitkolben und haut. Danach
    zieht er die Elytra wieder an (beides abschaltbar). *Getestet: Zielen + Hauen beim Fallen (Zombie getötet). Der
    Elytra-Wechsel ist nicht getestet – im Test-Fenster startete der Gleitflug nicht zuverlässig.*
  - **Neu in 1.37.1:** Mace-Helfer repariert: Er lief nur, wenn du schon über 2,5 Blöcke gefallen warst und den
    Streitkolben in der Hand hattest – im Gleitflug (Elytra) nie, weil das Spiel dort die Fallhöhe zurücksetzt. Jetzt:
    ab 1,5 Blöcken Fall (wie der Sturz-Schlag selbst), Streitkolben darf auch nur in der Leiste sein (er wechselt zum
    Schlag), im Gleitflug zielt er schon, haut aber erst ohne Elytra (Minecraft-Regel: im Gleitflug gibt es keinen
    Sturz-Schlag). Neu: Status über der Leiste („zielt auf …“, „kein Gegner fast vor dir“, „Server nicht freigegeben“).
    *Getestet: Zombie mit Schwert in der Hand, Streitkolben in der Leiste, aus 25 Blöcken – gewechselt, getroffen, tot.
    Gegen Spieler und mit Elytra nicht getestet.*
  - **Neu in 1.37.0:** **Base-ESP** (Bereich Sehen): sucht in den geladenen Chunks nach Zeichen einer Base (Shulker,
    Endertruhen, Zaubertische, Ambosse, Schilder, Trichter, viele Kisten, Redstone, Beton, Rahmen, Rüstungsständer, zahme
    Tiere …) und markiert sie mit Punkten, Entfernung und – nah dran – den einzelnen Blöcken; neue Basen auch im Chat.
    Dörfer, Verliese, antike Städte zählen kaum. Liest nur, was dein Spiel schon geladen hat, und schickt nichts an den
    Server – ein Anti-Cheat merkt davon nichts. Mit Anti-X-Ray findet er vergrabene Basen erst aus der Nähe.
    *Getestet: eigene Test-Base (Shulker, Zaubertisch, Amboss, Kiste) in 30 m gefunden und markiert.*
    **Mace-Helfer** (Bereich Kampf): fällst du mit dem Streitkolben, dreht er leicht und weich zum Gegner unter dir und
    haut im richtigen Moment. Einstellbar: Was er macht (Zielen + Hauen / Nur zielen / Nur hauen), Stärke 1–5 (1: nur bei
    Gegnern fast genau vor dir, sonst nichts). *Getestet: Zombie aus 25 Blöcken Fall getroffen und getötet.*
    **Ziele für jede Kampf-Hilfe einzeln** (Kill-Aura, Trigger-Bot, Aim-Assist, Mace-Helfer): Spieler, feindliche Mobs,
    friedliche Mobs; Standard Spieler + feindliche Mobs, eigene zahme Tiere nie. Aim-Assist: Stärke 1–5. Kill-Aura:
    „Nur mit Linksklick“. *Diese Einstellungen sind nicht im Spiel getestet.*
  - **Neu in 1.36.0 (im Spiel getestet):** Freecam komplett neu: Die Kamera hängt nicht mehr an einer unsichtbaren
    Figur, sondern wird direkt gesetzt. Kein Wackeln, Umschauen und Fliegen gehen, Hotbar/Leben/Hunger bleiben sichtbar,
    deine Figur ist zu sehen. Wirst du in der Freecam getroffen, leuchtet der Bildschirmrand (blau oder rot) und oben
    steht „Du wirst angegriffen: Zombie!“ mit deinen Herzen. Einstellbar (Rechtsklick auf Freecam): Tempo,
    Angriffs-Warnung an/aus, Farbe.
  - **Neu in 1.35.0 (ungetestet):** Freelook: Taste halten (Standard linke Alt-Taste), dann dreht die Maus nur die
    Kamera um dich herum (3. Person). Deine Figur schaut und läuft weiter geradeaus. Loslassen: zurück wie vorher.
    Wie alle Hilfen nur in deiner Welt und auf freigegebenen Servern.
  - **Neu in 1.34.0 (ungetestet):** Freecam neu: immer aus der Ich-Sicht (in F5 von vorne waren vorne/hinten und
    links/rechts vertauscht), nichts wird in Wänden weggeschnitten (bessere Sicht), weiches Anfahren, schneller
    (Standard-Tempo 4, bis 20), Sprint-Taste = 3x so schnell, Mausrad ändert das Tempo. Shift = runter, Leertaste = hoch.
  - **Neu in 1.33.0 (ungetestet):** Kill-Aura einstellbar (Rechtsklick auf die Karte): „Nur ein Ziel“ (bleibt bei einem
    Gegner, bis er tot oder weg ist), Reichweite 2,5–6 Blöcke (Standard 3,6; über ca. 3,5 merken Anti-Cheats es leicht),
    Ziele (Spieler + Monster / nur Spieler / nur Monster) und „Menschlich“ (Aus / Leicht / Normal / Stark: dreht sich zum
    Gegner, Reaktionszeit, haut nur mit dem Gegner im Blick, unregelmäßig, ab und zu daneben).
  - **Neu in 1.32.0 (ungetestet):** Erz-Gespür: Beim Gänge-Graben spürt er grob, in welcher Richtung viel Erz ist
    (kein genauer Ort, etwas Zufall – kein X-Ray), und gräbt dorthin. Sieht er beim Erz-Suchen eine Höhle in der Nähe,
    geht er zuerst dort hinein (schneller als graben). Hat er keine passende Spitzhacke (kaputt oder nie gehabt), baut er
    erst eine und macht dann weiter, statt Stein mit der Hand zu schlagen. Beim Jagen lässt er nicht mehr „die letzten 2“
    übrig. Sieht er unter der Erde keine Tiere, gräbt er sich zuerst nach oben.
  - **Neu in 1.31.0 (ungetestet):** Rechts-Shift auf einem nicht freigegebenen Server fragt zuerst: „Darfst du hier
    Mods benutzen?“ – „Ja“ gibt den Server frei (dauerhaft), „Nein“ öffnet das Menü, die Hilfen bleiben dort aus
    (bis zum Spielende fragt es dann nicht nochmal).
  - **Neu in 1.30.0 (ungetestet):** Im Modus „Immer besser werden“: Hat er großen Hunger (3 Keulen oder weniger, dann
    kann man nicht sprinten) und nichts zu essen dabei, unterbricht er die Arbeit und holt zuerst Essen.
  - **Neu in 1.29.0 (ungetestet):** Der Bot ist ruhiger: kein Sprint-Hüpfen mehr (springt nur bei Hindernissen oder im
    Wasser), schaut sich seltener und langsamer um.
  - **Neu in 1.28.0 (ungetestet):** `!c` (auch `!befehle`, `!hilfe`) listet alle Chat-Befehle auf. Die Tasten des
    Clients sind unter Optionen → Steuerung versteckt (wieder zeigen: Menü → Aussehen → „Tasten in Steuerung“).
    Menü → Aussehen → „Mod-Server“: Liste der freigegebenen Server, oder – wenn du auf einem gesperrten Server bist –
    diesen Server mit Nachfrage freigeben. Einen Schalter „Schutz aus“ gibt es bewusst nicht.
  - **Neu in 1.27.0 (ungetestet):** Beim Suchen läuft er lange geradeaus in eine Richtung (vorher drehte er sich
    jedes Mal weit weg und lief im Kreis), im Modus „Immer besser werden“ bis etwa 900 Blöcke weit. Er isst früher
    (wenn die Hungerleiste unter 7 Keulen ist). Du kannst selbst essen, während er läuft (rechte Maustaste: er wartet).
    Stirbt er mit wertvollen Sachen (Diamant, Netherit, Totem, Verzaubertes), läuft er nach dem Wiederbeleben zurück
    und sammelt sie ein (nur in den ersten 5 Minuten, danach sind sie weg). Sieht er Kohle und hat wenig, baut er sie
    gleich ab (für das Schmelzen später).
  - **Neu in 1.26.0 (ungetestet):** Freecam geht jetzt, während der Bot läuft: die Figur läuft weiter, du fliegst mit
    der Kamera und schaust zu (deine Tasten steuern nur die Kamera). Im Modus „Immer besser werden“ kämpft er mit
    Waffe gegen Monster bis 3 Herzen statt schon bei 5 wegzulaufen, holt erst Holz- und Steinwerkzeug und Essen nur
    bei echtem Hunger, und sucht Holz und Tiere nicht mehr in Höhlen.
  - **Selbstschutz (1.24.0, ungetestet):** Fliegt ein Pfeil auf den Bot zu, macht er einen Schritt zur Seite.
    Spannt ein Skelett den Bogen, läuft er im Zickzack. Sind nachts zu viele Monster in Sicht (4 oder mehr, am Tag
    6), gräbt er sich 3 Blöcke tief ein, macht über sich zu und wartet bis zum Morgen. Dann baut er sich wieder hoch.
    Monster hinter Erde oder Wänden beachtet er nicht mehr (vorher lief er unter der Erde vor Monstern weg, die oben
    standen), und unter einer niedrigen Decke springt er nicht mehr.
  - `!hol pvp` / `!hol spieler Steve 3` (seit 1.22.0) – kämpft gegen Spieler (alle oder nur den genannten), nur auf
    freigegebenen Servern, nie gegen Verbündete oder Kreativ-Spieler. Er sucht sie bis 96 Blöcke weit und läuft hin.
  - **Neue Kampf-Steuerung (1.22.0)** für Monster und Spieler: beste Waffe (Axt gegen Schilde, Streitkolben im
    Fallen), kreist um den Gegner, Sprung-Krits, W-Tap und Abstand halten gegen Spieler, Jump-Reset bei Treffern,
    Schild gegen gespannte Bögen und Creeper, **ein** Goldapfel und Totem in die zweite Hand bei wenig Leben, Bogen
    mit Vorhalt für Gegner ab 9 Blöcken. Damit es menschlich aussieht: Reaktionszeit beim Zielwechsel, Maus mit
    Überdrehen und Zittern, zielt mal auf Brust, mal auf Kopf, klickt nicht im gleichen Takt und verfehlt selten.
  - `!hol jagen 3` – jagt Tiere fürs Essen (Kuh, Schwein, Schaf, Huhn, Hase). Babys und Tiere mit Namen
    lässt er in Ruhe, und von jeder Art bleiben mindestens 2 Erwachsene übrig.
  - `!hol verstauen` – bringt deine Sachen in die nächste Kiste oder das nächste Fass. Werkzeug, Waffen,
    Rüstung, Essen, Eimer, Fackeln, Totems und Enderperlen behält er. Geht auch hinterher: `!hol holz 64 verstauen`.
  Er isst auch, wenn er Hunger hat (nicht nur bei wenig Leben), schwimmt im Wasser nach oben und macht Laub
  weg, das im Weg ist. Menschlich: Er schaut sich in Pausen um, zögert manchmal kurz, sprintet nicht immer
  und dreht sich manchmal ein Stück zu weit und korrigiert dann.
  **Bei Monstern** (Rechtsklick auf die Kachel, mit `!hol weglaufen` / `anhalten` / `weiter` / `verteidigen`
  oder mit den Knöpfen, die im Chat erscheinen, wenn ein Monster kommt):
  - **Weglaufen** (Standard)
  - **Anhalten, du kämpfst** – er bleibt stehen und fasst nichts an, bis das Monster weg ist
  - **Weitermachen** – er läuft nur weg, wenn eins ganz nah ist
  - **Verteidigen** – er wehrt sich gegen Monster (nie gegen Spieler), mit Schwert oder Axt und nur mit voll
    aufgeladenem Schlag. Vor Creepern und bei wenig Leben (4 Herzen) läuft er weg.
  **Plan zeigen** (Standard an): Du siehst vorher, was er macht. Der Weg ist eine Linie (orange = hier sprintet er),
  „Springen“ steht dort, wo er hochspringt, das Ziel hat einen Rahmen, Monster einen roten Rahmen mit
  „Gleich angreifen“ oder „Weglaufen“, und oben steht ein Satz wie „läuft zu Holz (12 m), sprintet“.
  Er bewegt sich wie ein Mensch: weich drehen, leicht krumme Wege, kurze Pausen, nie genau die Blockmitte.
  Er ist einfach gebaut: Er baut sich keine Treppen und gräbt keine Tunnel, er holt nur Blöcke, an die er
  herankommt.
- **Leben-Warnung** – bei 3 Herzen oder weniger blinkt „WENIG LEBEN!“ und es piept. Herzen (1 bis 10) und Ton per Rechtsklick.

**Kampf** (neu in 1.19.0, nur in deiner Welt und auf Servern aus der Liste „Mod-Server“)
- **Shield-Breaker** – blockt dein Gegner mit dem Schild, nimmt der Mod die Axt aus deiner Leiste. Ein Schlag, und sein Schild ist 5 Sekunden aus. Danach geht es zurück zum vorherigen Platz.
- **Auto-Totem** – legt immer ein Totem aus dem Inventar in die zweite Hand.
- **Kill-Aura** – haut automatisch Spieler (zuerst) und Monster bis 3,6 Blöcke, die du siehst, sobald dein Schlag aufgeladen ist. Spieler im Kreativ-/Zuschauermodus und Leute aus deinem Team nicht.
- **Trigger-Bot** – haut automatisch, wenn dein Fadenkreuz auf einem Gegner ist.
- **Kritische Treffer** – jeder Schlag im Stehen zählt als kritischer Treffer (nicht beim Sprinten, nicht im Wasser).
- **Spieler-ESP** – andere Spieler leuchten durch Wände.
- **Aim-Assist** (1.20.0) – zieht dein Fadenkreuz sanft auf einen Gegner (bis 6 Blöcke), der schon fast im Fadenkreuz ist.

**Bewegen, dazu in 1.20.0** (auch nur in deiner Welt und auf Mod-Servern)
- **Auto-Laufen** – du läufst von selbst geradeaus.
- **Speed** – am Boden schneller laufen.
- **Jesus** – über Wasser und Lava laufen, Schleichen = untertauchen.
- **Spider** – gegen eine Wand laufen, dann kletterst du hoch.
- **Elytra-Fly** – mit der Elytra ohne Raketen fliegen: W in Blickrichtung, Leertaste hoch, Schleichen runter, loslassen = schweben.
- **Boot-Fly** – im Boot oder auf dem Pferd: Leertaste hoch, Schleichen runter.
- **Auto-Schleichen** (1.21.0) – du schleichst die ganze Zeit.

**Neu in 1.21.0** (auch nur in deiner Welt und auf Mod-Servern)
- Sehen: **Tracers** (Linien zu Spielern), **Nametags** (Name, Leben, Entfernung durch Wände), **Hole-ESP** (sichere Obsidian-/Bedrock-Löcher), **Flugbahnen** (wo Perle, Pfeil, Dreizack, Trank landen), **Ziel-ESP** (dein letzter Gegner).
- Kampf: **Crystal-Aura** (End-Kristalle setzen und zerschlagen – die Explosion trifft dich auch!), **Mace-Swap** (im Fallen zum Streitkolben), **W-Tap**, **Jump-Reset**, **Auto-Clicker** (Maustaste halten), **Treffer-Partikel**.
- Überleben: **Fast-Use** (Rechtsklick ohne Pause, z. B. Erfahrungsflaschen), **Wetter-Melder**, **Auto-Reconnect** (nach 5 Sekunden neu verbinden, nur zu einem Mod-Server).
- Aus der Anubis-Liste **nicht** eingebaut: die „Donut“-, „Macro“- und „Base Finding“-Sachen (für einen fremden großen Server und gegen dessen Moderatoren), Discord/Spotify-Anzeige, Fake-Lag, Click-TP (der Server lässt das nicht zu) und reine Schmuck-Effekte wie 3D-Hand oder Pharao-Kopfschmuck.

**Aussehen**
- **Zoom** – Taste **C** gedrückt halten. Mit dem **Mausrad** zoomst du weiter rein oder raus (1,5x bis 50x),
  weich und ohne dass der Slot wechselt. Beim Zoomen dreht die Maus langsamer, damit du genau zielen kannst.
- **Hilfen-Liste** – zeigt am Rand, welche Hilfen gerade an sind.
- **Sichtfeld** – von Normal bis 150.
- **Fadenkreuz** – Normal, Kreuz, Punkt, Kreuz mit Lücke oder Kreis, in 6 Farben.

## Mods laden (Sodium, JEI, Minimap …)

Im Menü gibt es den Bereich **Mods**. Dort sind bekannte Mods, die fast jeder hat:

| Mod | Was |
|---|---|
| Sodium, Lithium, ImmediatelyFast, Entity Culling | mehr FPS |
| Mod Menu | Knopf „Mods“ im Hauptmenü |
| Minimap, Weltkarte (Xaero) | Karte oben links, große Karte auf **M** |
| AppleSkin | zeigt Sättigung beim Essen |
| JEI | alle Rezepte nachschauen (**R** / **U** im Inventar) |
| Jade | zeigt, worauf du schaust |
| Mouse Tweaks, Shulker-Vorschau | Inventar bequemer |
| Fackel-Licht, 3D-Skins, Continuity, Iris (Shader) | Aussehen (nicht bei „Empfohlene“ dabei) |

- **Klick auf eine Karte** lädt den Mod von modrinth.com in den Mods-Ordner. **„Empfohlene“** lädt alle aus den ersten drei Gruppen auf einmal.
- Danach **Minecraft neu starten**, erst dann ist der Mod da.
- Jede Datei hat eine feste Prüfsumme. Stimmt sie nicht, wird die Datei sofort gelöscht.
- **Ausschalten** geht im Launcher unter „Mods“, bei geschlossenem Spiel (Windows sperrt die Dateien, solange das Spiel läuft).
- Alle Mods zusammen sind mit diesem Mod getestet. X-Ray geht auch mit Sodium.
- Haben ein anderer Mod und eine Hilfe dieselbe Taste (Weltkarte auf **M**, Iris auf **K**), gibt die Hilfe ihre Taste einmal ab und sagt das im Chat. Im Menü per Rechtsklick kannst du ihr eine neue geben.
- Ist die Minimap da, rutschen unsere Koordinaten einmal nach links in die Mitte (im HUD-Editor verschiebbar).

## Menü umbauen (mit der KI) und Rückgängig

Die KI kann das Menü umbauen, zum Beispiel:
- `!ki mach Flächen-Abbau raus` → Karte verstecken (die Suche findet sie noch, Rechtsklick → „Im Menü zeigen“ holt sie zurück)
- `!ki statt Flächen-Abbau will ich da Auto-Craften` → Karte verstecken und eine neue Karte anlegen
- `!ki mach eine Karte, die 16 Fackeln craftet` → neue Karte mit dem Befehl `!craft torch 16`
- `!ki nenn X-Ray Erz-Blick`, `!ki schieb Zoom nach Bewegen`, `!ki mach einen Bereich Bauen`
- `!ki mach das Menü lila` → Farben

**Eigene Karten** führen beim Klick einen Befehl aus: Befehle des Helfers (`!craft …`, `!bib …`, Skript-Befehle) oder
Minecraft-Befehle (`/time set day`). Endet der Befehl mit einem Leerzeichen (z. B. `!craft `), öffnet der Klick den Chat
zum Ergänzen. Soll eine Karte etwas ganz Neues können, schreibt die KI zuerst ein Lua-Skript und macht dann eine Karte dafür.
Rechtsklick auf eine eigene Karte → „Löschen“.

**Rückgängig:** Vor jeder Änderung durch die KI wird der Stand gemerkt (bis zu 20 Schritte, bis du das Spiel beendest).
`!ki rückgängig` oder die Karte **Rückgängig** im Bereich KI nimmt die letzte Änderung zurück: Menü, Einstellungen,
Skripte der KI, Waypoints der KI und an/aus. Gecraftete Items und gehandelte Bücher bleiben aber.
**Standard-Menü** (Bereich KI) macht das ganze Menü wieder wie am Anfang, das geht auch wieder rückgängig.

Was die KI nicht kann: umprogrammieren, wie eine eingebaute Hilfe innen funktioniert. Dafür müsste die Mod neu gebaut werden.

## Auto-Craften

Im Chat: `!craft Item [Anzahl]`, zum Beispiel `!craft iron_block 2`, `!craft Fackel 16` oder `!craft Bett`.
Gecraftet wird in deiner eigenen Welt direkt aus deinem Inventar, ohne Werkbank. Auf einem freigegebenen Server (Mod-Server) craftet stattdessen der Hol-Bot wie ein Mensch (Inventar oder Werkbank).
Fehlen Zutaten, steht im Chat, was fehlt. Verzauberte oder umbenannte Items werden nie als Zutat benutzt.
Die KI kann das auch (`!ki craft mir …`), und Lua-Skripte mit `craften("iron_block", 1)`.

## Auto-Bibliothekar

Sucht ein bestimmtes Verzauberungsbuch beim Bibliothekar. Stell dich vor das Lesepult (der Dorfbewohner
muss in der Nähe sein, darf noch nie gehandelt haben und auf dem Pult darf kein Buch liegen) und schreib
`!bibliothekar Reparatur` oder `!bibliothekar Effizienz 5`. Das Lesepult wird immer wieder kurz entfernt
und genau so wieder hingestellt (es geht nichts verloren), bis das Buch angeboten wird. Dann kommt ein Ton
und eine Nachricht. Stoppen: `!bibliothekar stop`. Im Menü unter **Überleben**: Karte **Bibliothekar**
(an/aus) und **Buch** (welche Verzauberung). Nach 500 Versuchen hört er auf, denn manche Bücher gibt es
je nach Biom vielleicht gar nicht. Die KI kann ihn auch starten: `!ki such mir Mending beim Villager`.

**Echt abbauen** (Rechtsklick auf **Bibliothekar**, Standard: an): Das Lesepult wird wirklich abgebaut
(mit Axt, wenn du eine hast), aufgesammelt und wieder hingestellt, so wie du es von Hand machen würdest.
Stell dich dafür direkt vor das Pult. Rollt das Lesepult weg, läuft er kurz hin und zurück.
Aus = schneller Modus, das Pult verschwindet nur kurz.

## KI (lokal, auf deinem PC)

Im Menü gibt es den Bereich **KI**. Die KI läuft mit **Ollama** auf deinem eigenen PC, nichts geht ins Internet.

**Einrichten (einmal):**
1. Ollama installieren: <https://ollama.com>
2. Ein Modell holen, das **Werkzeuge** (tools) kann. Welches passt, hängt vom Grafikspeicher (VRAM) ab.
   Im Terminal zum Beispiel:

| Grafikspeicher | Beispiel |
|---|---|
| 4 GB | `ollama pull qwen3:4b` |
| 6–8 GB | `ollama pull qwen3:8b` |
| 12–16 GB | `ollama pull qwen3:14b` |

   Das sind Beispiele. Welche Modelle gerade am besten sind, ändert sich schnell. Auf ollama.com kann man nach „tools“ filtern.
   Ob deine Grafikkarte von Ollama benutzt wird (vor allem bei AMD), steht auf ollama.com. Sonst läuft es auf dem Prozessor, nur langsamer.
3. Minecraft starten → Menü → **KI**. Dort sollte „Verbunden“ stehen. Ein Klick auf **Modell** wechselt das Modell.

Einfacher geht es im Launcher auf der Seite **KI**: Er zeigt, was noch fehlt, lädt ein Modell mit einem Klick und startet
Ollama vor dem Spielen mit. Läuft Ollama im Spiel nicht, startet die Mod es bei `!ki …` auch selbst.

**Aufträge für den Hol-Bot (gehen auch ohne Ollama):**
- `!ki der Hol-Bot soll Mending holen und danach Netherit` → er macht eins nach dem anderen
- `!hol eisen 8 dann diamanten 3` → dasselbe kürzer. `!hol stop` löscht die ganze Liste.
- **Bücher** (Mending, Effizienz, Glück …): Er geht zum nächsten Lesepult mit Dorfbewohner (höchstens etwa 80 Blöcke), sucht das
  Buch und kauft es, wenn genug Smaragde und ein normales Buch da sind. Nur in der eigenen Welt.
- **Netherit**: Ausrüstung bis zur Diamantspitzhacke, Netherportal, auf Höhe 15 graben, zurück, schmelzen, Barren craften.
  Die Schmiedevorlage zum Aufwerten holt er nicht.

**Benutzen (im Chat):**
- `!ki wie baue ich eine Eisenfarm?` → Antwort im Chat
- `!ki mach X-Ray an` → die KI schaltet die Hilfe (nur in der eigenen Welt)
- `!ki speicher hier einen Waypoint Mine` → Waypoint an deiner Position
- `!ki zeig im X-Ray nur Diamanten` / `!ki zeig alle Erze außer Kohle` → X-Ray-Blöcke
- `!ki zeig nur Creeper und Zombies` → Mob-Auswahl für Mob-ESP, Radar und Warnung
- `!ki ich will nur 2 Blöcke hoch fliegen` → Flug-Höhe
- `!ki mach immer Nacht` / `!ki rotes Fadenkreuz` / `!ki Sichtfeld 110` → Einstellungen
- `!ki iss erst ab 5 Keulen` / `!ki flieg 3x so schnell` / `!ki warn mich ab 5 Herzen` → Werte aus den Rechtsklick-Fenstern
- `!ki craft mir 2 Eisenblöcke` / `!ki mach mir ein Bett` → Auto-Craften
- `!ki such mir Mending beim Villager` → Auto-Bibliothekar
- `!ki schreib ein Skript, das aus 9 Eisenbarren automatisch einen Block macht` → die KI schreibt ein Lua-Skript,
  die Mod prüft es, und bei einem Fehler verbessert die KI es. Es läuft sofort und steht im Menü unter **Skripte**
  (Beschreibung endet mit „(von der KI)“). Deine eigenen Skripte überschreibt oder löscht die KI nie.
  `!ki lösch das Skript wieder` löscht ein KI-Skript.
- `!ki neu` vergisst das Gespräch, `!ki modell` zeigt die Modelle

Die KI weiß deine Position, Leben, Hunger, ob Tag oder Nacht ist, was du in der Hand hast und welche Hilfen an sind.
Sie kann Hilfen schalten, Waypoints setzen, craften, den Bibliothekar starten, Skripte schreiben, X-Ray-Blöcke, Mob-Auswahl, Flug-Höhe, Zeit, Sichtfeld,
Fadenkreuz, Warn-Abstand, die Werte aus den Rechtsklick-Fenstern und das Menü einstellen, sonst nichts. Laufen, abbauen und kämpfen macht der Hol-Bot, ihn kann sie losschicken. **KI-Antworten können falsch sein**, vor allem bei Rezepten und Zahlen.
Die Adresse von Ollama steht in `config/survivalhelfer.json` (`kiAdresse`, normal `http://127.0.0.1:11434`).

## KI-Bilder

`!ki mal mir ein Haus` – die KI zeichnet ein Bild aus Zeichen (/ \ _ # …) in den Chat. Darunter stehen zwei Knöpfe:
**[Kopieren]** (in die Zwischenablage, z. B. für Discord) und **[In Chat senden]** (schickt das Bild Zeile für Zeile
in den Chat, sodass andere es sehen). Bei dir sieht das Bild gerade aus. Bei anderen kann es etwas schief sein,
weil im normalen Minecraft-Chat das Leerzeichen schmaler ist als die anderen Zeichen.
Einfache Formen kommen aus festen, großen Vorlagen und sind immer richtig: Viereck, Rechteck, Dreieck, Kreis,
Herz, Stern, Haus, Smiley, Creeper. Alles andere malt die KI selbst. Wie gut das wird, hängt vom KI-Modell ab.

## Skripte

Eigene kleine Erweiterungen schreibst du als **Skript** in der Sprache Lua.
Die Dateien liegen im Ordner `.minecraft/config/survivalhelfer/skripte`.
Im Menü unter **Skripte** gibt es „Ordner öffnen“. Dort liegt auch die **ANLEITUNG.md** mit allen Befehlen.

- Speicherst du eine Datei, lädt die Mod sie nach ein bis zwei Sekunden neu. **Kein Neustart.**
- Im Menü schaltest du jedes Skript an oder aus. Hat ein Skript einen Fehler, steht dort rot „FEHLER“,
  und wenn du mit der Maus drauf zeigst, siehst du, was falsch ist.
- Chat-Befehle aus Skripten fangen mit `!` an, zum Beispiel `!pos`. `!skripte` zeigt alle.
- Skripte laufen nur in deiner eigenen Welt. Sie kommen **nicht** an deine Dateien, das Internet oder deinen PC.
  Hängt ein Skript (zum Beispiel eine Endlosschleife), wird es gestoppt.

**Skripte von der KI schreiben lassen:** Sag einfach im Chat, was das Skript machen soll, zum Beispiel
`!ki schreib ein Skript, das mir Bescheid sagt, wenn ich Diamanten finde` oder
`!ki mach ein Skript: wenn ich !heim schreibe, zeig mir die Koordinaten von meinem Bett`.
Die KI liest die Anleitung, schreibt das Skript, speichert es und startet es sofort. Hat es einen Fehler,
verbessert sie es selbst. Danach steht es im Menü unter **Skripte** (an/aus). Kleine Modelle schaffen nur
einfache Skripte; mit `!ki rückgängig` machst du die letzte Änderung der KI rückgängig.

**Makros:** Mit `taste("f7", function() … end)` bekommt ein Skript eine eigene Taste, und `benutzen()` macht
einen Rechtsklick. Beispiel: F7 nimmt den Wassereimer und leert ihn aus. Makros können nie angreifen.

Zwei Beispiele sind dabei:

| Skript | Was es macht |
|---|---|
| `diamant_jubel` | Jubelt und zählt mit, wenn du Diamanten bekommst. |
| `befehle` | `!pos` zeigt deine Position, `!licht` schaltet „Hell“ an oder aus. |

So sieht ein Skript aus:

```lua
-- Meldet, wenn du Diamanterz abbaust.
wenn("block_abgebaut", function(block, x, y, z)
  if block == "diamond_ore" or block == "deepslate_diamond_ore" then
    nachricht("Diamanterz bei " .. x .. ", " .. y .. ", " .. z)
    ton(2.0)
  end
end)
```

## Tasten

| Taste | Was |
|---|---|
| **Shift rechts** | Menü |
| **C** (halten) | Zoom |
| **J** | X-Ray |
| **H** | Hell |
| **V** | Fliegen |
| **M** | Kein Fallschaden |
| **N** | Auto-Sprint |
| **K** | Koordinaten |
| **X** | Speer nehmen |

Die anderen Hilfen haben keine Taste, du schaltest sie im Menü. Du kannst ihnen aber eine geben:
Optionen → Steuerung → Tastenbelegung → „Survival-Helfer“.

Sichtfeld, Fadenkreuz, Zeit, Favoriten und die Plätze der Anzeigen werden gespeichert (`config/survivalhelfer.json`).
Waypoints werden pro Welt im Welt-Ordner gespeichert. Die An/Aus-Schalter sind nach einem Neustart wieder aus.

## Einbauen als Modpack (am einfachsten)

Du brauchst die **Modrinth-App** (https://modrinth.com/app) oder **Prism Launcher** (https://prismlauncher.org).
Beide sind kostenlos, und du meldest dich dort ganz normal mit deinem Microsoft-Konto an.

1. Die Datei `survival-helfer-1.21.1.mrpack` herunterladen: https://github.com/kabelverbindung2-star/znerol77/releases/tag/saskia-client
2. **Modrinth-App:** neue Instanz anlegen und dort „aus Datei importieren“ wählen.
   **Prism Launcher:** „Instanz hinzufügen“ → „Importieren“.
   Dann die `.mrpack`-Datei auswählen.
3. Der Launcher lädt Minecraft 26.2, Fabric und Fabric API von selbst. Danach die Instanz starten.

## Einbauen von Hand

1. **Fabric Loader** für 26.2 installieren: Installer von https://fabricmc.net/use/installer/ herunterladen,
   starten, Version **26.2** wählen, „Installieren“.
2. **Fabric API** für 26.2 herunterladen (z. B. von https://modrinth.com/mod/fabric-api, Version `0.161.2+26.2` oder neuer für 26.2).
3. Beide Dateien in den `mods`-Ordner legen:
   - Fabric API (`fabric-api-…+26.2.jar`)
   - diese Mod (`survival-helfer-1.21.1.jar`, zum Herunterladen hier: https://github.com/kabelverbindung2-star/znerol77/releases/tag/saskia-client)

   Den Ordner findest du so: Windows-Taste + R, `%appdata%\.minecraft` eingeben, Enter. Falls es dort keinen Ordner `mods` gibt, leg ihn an.
   Eine ältere `survival-helfer-….jar` vorher löschen.
4. Im Minecraft Launcher das Profil **„fabric-loader-26.2“** starten.

## Selbst bauen

Dafür brauchst du Java 25.

```bash
./gradlew build
```

Die fertige Datei liegt danach in `build/libs/survival-helfer-1.21.1.jar`.

Das Modpack baust du mit:

```bash
./gradlew mrpack
```

Es liegt danach in `build/distributions/survival-helfer-1.21.1.mrpack`.

## Gut zu wissen

- X-Ray, ESP und Zeit verändern nur, was du **siehst**. Die Welt selbst bleibt gleich.
- X-Ray geht auch mit Sodium (getestet mit der Version aus dem Mods-Bereich). Bei einer viel neueren Sodium-Version kann X-Ray ausfallen, das Spiel läuft dann aber trotzdem.
- „Hell“ entfernt beim Ausschalten nur die eigene Nachtsicht, nicht die von einem Trank.
- In der Freecam ist die Leiste unten ausgeblendet, das macht Minecraft selbst so.
- Für die Skripte steckt **LuaJ** (MIT-Lizenz) in der Mod-Datei.
