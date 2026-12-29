# Agent 3: BotKampf, Mauer, Rand, Fernwaffe
Geändert ist nur BotKampf.java. Kompiliert ("geprueft: OK"), NICHT im Spiel getestet. Patch: ag3.patch

1. **BotKampf.java:331 (neu: anhalten, Zeile 261)** – In den 1–7 Ticks "Reaktion" bei einem neuen Ziel wurden die Lauftasten nie losgelassen. W vom Weg blieb gedrückt, während er den Kopf zum Monster drehte: Er lief darauf zu oder ohne Kantenprüfung weiter.
   Beleg: Bei 10 von 32 geloggten KAMPF-Zeilen mit reakt>0 (jagd_j9*, mh.kopie) steht im nächsten GT "up=true". Beispiele: jagd_j97_4 10:56:11 (GT 8570–8576, reakt=3, W an, fällt 2 Blöcke zum Zombie, wird 2 s später getroffen, 9→6), jagd_j97_3 10:54:00 (GT 5956/5957, W an, danach 4 Blöcke tief gefallen, 6→5). Im zweiten Fall war er schon in der Luft; ob das Loslassen den Sturz verhindert hätte, ist offen.
   Auch an zwei weiteren Stellen: Goldapfel (859) und Bogen (898) erst aus dem Inventar holen (nur im Code gesehen, kein Log).
   Test: Bot unterwegs, Zombie in 6–10 Blöcken Entfernung seitlich spawnen; im GT-Log muss während reakt>0 up=false stehen.
   Risiko: steht bis zu 7 Ticks. Mitten in einem Lückensprung (Reise.imSprung) bleibt alles, wie es war; im Wasser bleibt Springen an.
2. **BotKampf.java:573/591** – Gruppe ab drei Nahkämpfern im Freien: "vor" wurde neu berechnet und überschrieb das Warten ("es kommt von selbst", "eben weggestoßen"). Er lief also gerade bei Gruppen auf sie zu. Jetzt gilt das Warten auch dort, mit derselben Obergrenze (40 bzw. 100 Ticks).
   Beleg: Code (Kommentar sagt "nicht hineinlaufen, sie kommt von selbst"). In den j97-Logs gibt es keinen Kampf mit drei Nahkämpfern.
   Test: drei Zombies auf freier Fläche, Treffer mit vorher vergleichen. Risiko: Kämpfe dauern etwas länger.
3. **BotKampf.java:356** – Monster zu hoch (Lohe), Schild hoch und warten: S, A und D blieben aus dem Tick davor gedrückt, er ging beim Warten rückwärts weiter. Beleg: Code. Test: Lohe über ihm, er muss stehen bleiben. Risiko: weicht dort nicht mehr zufällig aus.
4. **BotKampf.java:376** – schildSeit nach Weltwechsel/Tod größer als tickCount: Die 50-Tick-Grenze griff nicht, der Schild konnte vor einem nahen Enderman oben bleiben. Beleg: Code. Nur wenn der erste Kampf in der neuen Welt gleich unter 3,6 Blöcken beginnt. Risiko: keins erkennbar.
5. **BotKampf.java:564** – "seitlich" (Schritt zur Seite, bis 20 Ticks) blieb aus dem letzten Kampf stehen. Jetzt nach 20 Ticks Kampfpause 0. Beleg: Code. Kleine Wirkung.

## Geprüft, in Ordnung
Andere Tick-Vergleiche (letzterSchlag, stossOhne, getroffenUm, axtBis, hieb, kanteUm, duellZeit, Rand.bis, Mauer.fangPause, haltlosBis) halten den Sprung auf 0 aus. Mauer.unten/rest prüft Abstand und Block. Schild zwischen den Schlägen passt zu Log 10:20–10:40.

## Nur gemeldet, nicht geändert
- Fernwaffe.planen: huehner++ und kies++ zählen beim Planen, nicht beim Ausführen (versuche++ zählt richtig). Ist der Schritt gesperrt oder kommt etwas davor, sind die drei Versuche verbraucht, ohne dass er losging. Nicht einfach verschieben: Dann bliebe der gesperrte Schritt im Plan und könnte den Rest aufhalten.
- Witherskelette laufen durch aufAbstand, sind aber keine "nahkaempfer": das Warten gilt für sie nicht.
- jagd_j97_1 (Tod 10:49:01): kämpft mit 3 Leben und leerer Hand in der Ecke weiter, verlässt dann um 10:49:00 seinen Platz und stirbt. Der Lauf begann vor 4231b38, das diesen Fall angeht. Entscheidung zum Weiterkämpfen liegt in HolBot.
- jagd_j97_4 10:56:13: Der Treffer kam wahrscheinlich vom zweiten Zombie um die Ecke, den er nicht sah.
