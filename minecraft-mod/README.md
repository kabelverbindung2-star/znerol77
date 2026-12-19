# Survival-Helfer

Eine Fabric-Mod für **Minecraft Java Edition 26.2** mit Hacks für deine **eigene** Survival-Welt.

Die Hacks funktionieren nur in Einzelspieler-Welten (auch wenn du sie für LAN öffnest, dann nur für dich).
Auf fremden Servern schaltet sich alles von selbst aus.

## Tasten

| Taste | Hack | Was passiert |
|---|---|---|
| **J** | X-Ray | Nur noch Erze, antiker Schrott, Spawner und Lava sind zu sehen. |
| **H** | Hell | Alles ist hell, auch nachts und in Höhlen (unsichtbare Nachtsicht). |
| **V** | Fliegen | Danach 2× schnell die Leertaste drücken, dann fliegst du wie im Kreativmodus. |
| **M** | Kein Fallschaden | Du kannst aus jeder Höhe fallen. |
| **N** | Auto-Sprint | Du sprintest immer, wenn du nach vorne läufst. |
| **K** | Koordinaten | Zeigt X, Y, Z, Himmelsrichtung und die aktiven Hacks über der Leiste. |

Jede Taste schaltet an und wieder aus. Im Chat steht dann `AN` oder `AUS`.
Die Tasten kannst du ändern: Optionen → Steuerung → Tastenbelegung → „Survival-Helfer“.

## Einbauen

1. **Fabric Loader** für 26.2 installieren: Installer von https://fabricmc.net/use/installer/ herunterladen,
   starten, Version **26.2** wählen, „Installieren“.
2. **Fabric API** für 26.2 herunterladen (z. B. von https://modrinth.com/mod/fabric-api, Version `0.161.2+26.2` oder neuer für 26.2).
3. Beide Dateien in den `mods`-Ordner legen:
   - Fabric API (`fabric-api-…+26.2.jar`)
   - diese Mod (`survival-helfer-1.0.0.jar`)

   Den Ordner findest du so: Windows-Taste + R, `%appdata%\.minecraft` eingeben, Enter. Falls es dort keinen Ordner `mods` gibt, leg ihn an.
4. Im Minecraft Launcher das Profil **„fabric-loader-26.2“** starten.

## Selbst bauen

Dafür brauchst du Java 25.

```bash
./gradlew build
```

Die fertige Datei liegt danach in `build/libs/survival-helfer-1.0.0.jar`.

## Gut zu wissen

- X-Ray verändert nur, was du **siehst**. Die Welt selbst bleibt gleich.
- Nutzt du andere Mods, die das Zeichnen der Welt ändern (z. B. Sodium), funktioniert X-Ray damit eventuell nicht.
- „Hell“ entfernt beim Ausschalten nur die eigene Nachtsicht, nicht die von einem Trank.
