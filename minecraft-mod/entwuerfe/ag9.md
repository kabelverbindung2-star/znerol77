# Bericht Agent 9: Blick, Laufen, Abbauen, Aufheben

Alles nur kompiliert, nichts davon im Spiel getestet. Zahlen "Rechnung" = Regler in Python nachgerechnet, ohne Zittern.

## 1. Mensch.java, schwung / neue Methode angleichen: kein Hinausschießen beim Wechsel schnell -> gemütlich
- Was: Das Tempo des Blicks darf schneller sinken als steigen (mindestens 45 % je Tick).
- Warum: Beim Wechsel mitten in der Drehung (Zielen mit 18-48 Grad/Tick, dann Laufen mit 13-16) war nur ein Abbau von 2,6-3,2 Grad je Tick erlaubt. Der Blick lief weit übers Ziel und kam zurück.
- Beleg: mh.kopie.log Zeile 31616: Yaw-Tempo 18,15,12,9,6,3,-1,-5,-9 (genau die Bremsgrenze), danach 55 Grad zurück. Ähnlich Zeile 52707 (18,17,13,10,6,3,-1,-4,-9). Dass dort genau dieser Wechsel vorlag, ist aus dem Tempoverlauf geschlossen, nicht im Log vermerkt.
- Rechnung (22 Grad/Tick, dann drehenWeich mit 13): Ziel 5 Grad weg: 18 statt 77 Grad drüber, 15 statt 27 Ticks. Ziel 40 Grad weg: 0 statt 42 Grad drüber.
- Test: Block abbauen lassen, der seitlich liegt, dann weiterlaufen: kein Schwenk über den Weg hinaus.
- Risiko: gering, wirkt auf alle Drehungen beim Abbremsen.

## 2. Mensch.java, drehen: gleichmäßig bremsen, letzte Grade schneller
- Was: Bremsfaktor fest 0,45 statt 0,35 und je Tick zufällig (1/6) 0,5 ab 45 Grad.
- Warum: Der Zufall je Tick machte Tempostöße; mit 0,35 krochen die letzten Grade.
- Beleg: Bei "gräbt sich durch"/"baut sich hoch" steht im Log immer wieder Pitch 63,71,77,80,83,84,85 (z. B. Zeilen 6183, 9031, 11705): 5 Ticks für die letzten 14 Grad.
- Rechnung (22 Grad/Tick): 40 Grad 9 -> 7 Ticks, 130 Grad 13 -> 11 Ticks, kein Überschwingen bei 6 bis 60 Grad/Tick.
- Test: hochbauen/graben lassen, GT-Zeilen vergleichen.
- Risiko: mittel, weil auch Kampf und Bauen drehen() benutzen (Höchsttempo und Anfahren unverändert).

## 3. Griff.java, aufheben: nahSeit bei neuem Item auf null
- Was: Der Zähler "schon 18 Ticks nah dran" beginnt bei jedem neuen Item neu.
- Beleg: Zeile 30449: ein Tick nach Beginn des Aufhebens startet schon eine Reise (aufheben:334) zu einem Item im Nachbarfeld; Zeile 23815: nach 7 Ticks. Normal sind 18 (23608, 40413).
- Test: mehrere Erze nebeneinander abbauen lassen, er soll einfach hinlaufen, ohne "überlegt den Weg".
- Risiko: Liegt das Item wirklich hinter einer Ecke, dauert es bis zu 18 Ticks länger als mit dem alten Zählerstand.

## Nur gemeldet (nicht meine Dateien oder nicht belegt)
- Ofen gegen Kampf: Zeilen 28735-28780, "schmilzt im Ofen" und "kämpft gegen Skeleton" wechseln sich ab, der Blick springt mehrfach 80-180 Grad hin und her (HolBot/Kampf: entweder kämpfen oder Ofen).
- Auf dem Turm ("erholt sich", "kämpft von oben"): größte Quelle für Hin und Her, Pitch 45 <-> 85 alle 10-20 Ticks (Zeilen 1170, 4170, 7469). Liegt im Turm-Code, nicht im Drehen.
- Fernblick.java:66: dreht relativ zum aktuellen Yaw, kommt also nur auf Bremsfaktor x 12 Grad je Tick: bisher rund 134 Grad statt 360, mit Änderung 2 rund 173. Das Rundumschauen sieht also weiter nicht alles.
- Pflücken: Zeilen 22822-22949, der Weg zu einer Beere (14 Felder) wird zweimal begonnen und fürs Pflücken wieder abgebrochen.
- Volles Inventar: aufheben prüft nicht, ob Platz ist, und versucht es bis zu 15 s. Nicht geändert, weil Ballast gerade in dieser Zeit Platz machen könnte.
- Sicht.essen: wegschauen zielt über -50 Grad auf -60, darunter auf +20; am Umschaltpunkt könnte der Blick pendeln. Nicht im Log gefunden.
