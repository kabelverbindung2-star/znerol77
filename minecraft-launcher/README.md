# Survival-Helfer Launcher

Ein eigener Minecraft-Launcher für **Minecraft Java 26.2** mit Fabric und der Survival-Helfer-Mod.
Ein Klick auf **Spielen**, und er holt alles, was fehlt:

- Minecraft 26.2 direkt von Mojang (mit Prüfsummen)
- Java 25, genau die Version, die auch der offizielle Launcher nimmt
- Fabric-Loader (neueste stabile Version), Fabric API und Simple Voice Chat (von Modrinth)
- die Survival-Helfer-Mod (ist im Launcher eingebaut)

Alles liegt in einem **eigenen Ordner** (`%APPDATA%\.survival-helfer`). Dein normales `.minecraft` bleibt unberührt.

## Auf dem Mac

1. [SO4-Launcher-Mac.zip](https://github.com/kabelverbindung2-star/znerol77/releases/download/launcher-mac/SO4-Launcher-Mac.zip) laden und doppelt anklicken (entpacken).
2. Rechtsklick auf **SO4-Launcher** → **Öffnen** → **Öffnen** (nur beim ersten Mal, weil die App nicht bei Apple angemeldet ist).
3. Bei „In den Ordner Programme legen?“ auf **Ja** klicken, nur dort kann sich der Launcher selbst aktualisieren.
4. Den offiziellen Minecraft-Launcher installieren, einmal öffnen, anmelden und wieder schließen. Danach im SO₄²⁻-Launcher auf **SPIELEN**.

Getestet auf einem Intel-Mac bei GitHub: Launcher startet, holt sich Updates selbst, lädt Minecraft mit Fabric und Mod. Das Spielfenster ließ sich dort nicht testen (keine echte Grafikkarte).

## Seiten

| Seite | Was |
|---|---|
| Spielen | Großer Spielen-Knopf, Fortschritt beim Laden, Version der Mod, deine Spielzeit, Protokoll vom Spiel. Stürzt Minecraft ab, steht dort in einfachen Worten der wahrscheinliche Grund (zu wenig RAM, Mod fehlt oder passt nicht, Grafiktreiber …). |
| Welten | Welten mit Bild, „zuletzt gespielt“ und Größe. ★ = Spielen startet direkt in dieser Welt. **Sichern** legt eine Kopie in `sicherungen` an. Welten aus dem normalen Minecraft kopieren (Original bleibt). |
| Mods | Mods von Modrinth suchen und mit einem Klick installieren (nur passende für Fabric und 26.2, ohne Suche die beliebtesten). Was ein Mod unbedingt braucht, wird mitinstalliert. Update, Löschen, an/aus. Fabric API, Simple Voice Chat und Saskia Client hält der Launcher selbst aktuell (Voice Chat geht nur auf Servern, die es auch installiert haben). |
| Konto | Anmelden mit Microsoft (Code auf microsoft.com/link eingeben, Passwort nur auf der Microsoft-Seite) |
| Einstellungen | RAM mit Empfehlung passend zu deinem PC, Launcher beim Spielen verstecken, Azure-App-ID, Spielordner |

## Anmeldung: der Haken

Ein **neuer** Launcher darf sich nicht einfach bei Minecraft anmelden. Mojang muss ihn erst freigeben.
Bis dahin antwortet der Minecraft-Server mit „403“, und der Launcher sagt „noch nicht freigegeben“.

**Bis zur Freigabe:** Auf „Spielen“ → **„Über offiziellen Launcher spielen“**.
Der Launcher trägt dann im normalen Minecraft-Launcher ein Profil **„Survival-Helfer“** ein
(mit unserem Spielordner, also gleichen Mods und Welten). Dort meldet dich der offizielle Launcher an.
Vorher wird eine Sicherung der Profil-Datei angelegt (`launcher_profiles.json.vor-survival-helfer`).
Tipp: Den offiziellen Launcher dabei geschlossen haben, sonst überschreibt er das Profil vielleicht.

**Freigabe beantragen** (musst du selbst machen, das kann ich nicht für dich):

1. Auf <https://portal.azure.com> mit einem Microsoft-Konto anmelden → **App-Registrierungen** → **Neue Registrierung**.
   - Name: z. B. „Survival-Helfer Launcher“
   - Unterstützte Kontotypen: **Nur persönliche Microsoft-Konten**
   - Umleitungs-URI: leer lassen
2. In der App unter **Authentifizierung**: **„Öffentliche Clientflows zulassen“ → Ja**.
3. Die **Anwendungs-ID (Client)** kopieren (sieht so aus: `12345678-abcd-…`).
4. Bei Mojang die Freigabe für die Minecraft-API beantragen. Dafür gibt es ein Formular von Mojang/Minecraft
   (Name, E-Mail, App-Name, Client-ID, Tenant-ID). Den genauen Link konnte ich nicht prüfen,
   such auf der Minecraft-Hilfeseite nach „Minecraft API access“ / „Azure app review“.
   Ob und wie schnell Mojang Hobby-Projekte freigibt, weiß ich nicht.
5. Wenn freigegeben: im Launcher unter **Einstellungen** die App-ID eintragen → **Konto** → **Mit Microsoft anmelden**.

Was die Fehlermeldungen bedeuten, steht direkt im Launcher (z. B. „App-ID gibt es nicht“,
„Öffentliche Clientflows einschalten“, „Kinderkonto: in der Microsoft-Familie erlauben“).

Einen Offline-Modus ohne gekauftes Minecraft gibt es **nicht** und wird es auch nicht geben.

## Bauen

Erst die Mod bauen (`minecraft-mod`: `./gradlew build`), dann hier:

```bash
npm install
```

```bash
npm run build
```

```bash
npx electron-builder --win zip --x64 -c.win.signAndEditExecutable=false
```

`npm run build` kopiert die neueste Mod aus `../minecraft-mod/build/libs` nach `resources/mods`.
Unter Windows geht auch `npm run dist:win` (Installer mit Symbol). Unter Linux braucht der Installer Wine,
deshalb dort die ZIP-Version.

## Updates

Der installierte Launcher (Name: **SO₄²⁻**) aktualisiert sich selbst (electron-updater). Ändert sich der Launcher, baut GitHub einen neuen
Installer (Version 0.4.<Laufnummer>) und legt ihn in die feste Release **launcher-update**. Der Launcher schaut beim
Start und alle 2 Stunden dort nach, lädt neue Versionen im Hintergrund und fragt dann "Jetzt neu starten?".
Bei "Später" (oder wenn Minecraft gerade läuft) wird beim Schließen installiert. Die Mod steckt im Installer.

**Nur die Mod ist neu?** Dann lädt der Launcher auch nur die Mod (etwa 1 MB statt 80 MB): beim Öffnen und vor dem Spielen
schaut er in die Release **saskia-client** (`mod.json`: Dateiname, Minecraft-Version, Prüfsumme). Eine Mod mit falscher Prüfsumme
oder für eine andere Minecraft-Version nimmt er nicht. Minecraft, Java, Mods und KI-Modelle bleiben bei jedem Update liegen.

## KI

Die Seite **KI** kümmert sich um Ollama für `!ki` im Spiel: zeigt, was fehlt, lädt ein Modell mit Fortschritt und startet Ollama
vor dem Spielen im Hintergrund (abschaltbar). Ollama selbst installiert man einmal von ollama.com.

Die Release wird absichtlich nicht als "neueste" markiert: Die neueste Release des Repos gehört ZnerolMonitor,
das sich darüber aktualisiert. Ein privates Repo würde dessen Updates kaputt machen, deshalb sind die
Launcher-Updates öffentlich.

## Aufbau

| Datei | Was |
|---|---|
| `src/main/kern/netz.ts` | Downloads mit Prüfsumme, mehrere gleichzeitig, 3 Versuche |
| `src/main/kern/mojang.ts` | Versionsdateien, Bibliotheken, Spieldaten |
| `src/main/kern/regeln.ts` | Mojangs Regeln (welches Betriebssystem was braucht) |
| `src/main/kern/java.ts` | Java von Mojang |
| `src/main/kern/fabric.ts` | Fabric-Loader und -Profil |
| `src/main/kern/mods.ts` | Fabric API, eigene Mod, Mods an/aus |
| `src/main/kern/modupdate.ts` | Nur die Mod aktualisieren, ohne neuen Launcher |
| `src/main/kern/ki.ts` | Ollama finden, starten, Modell laden |
| `src/main/kern/starten.ts` | Startbefehl bauen und Minecraft starten (Token wird im Protokoll versteckt) |
| `src/main/kern/konto.ts` | Microsoft → Xbox → Minecraft-Anmeldung |
| `src/main/kern/offiziell.ts` | Profil im offiziellen Launcher eintragen |
| `src/main/index.ts` | Fenster und Verbindung zur Oberfläche |
| `src/renderer/src/App.tsx` | Oberfläche |
| `test/kern-test.ts` | Test ohne Fenster: alles laden und Startbefehl bauen |
