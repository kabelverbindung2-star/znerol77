# Gehirn-App aufs iPhone bringen (mit Expo Go)

Alles gratis. Du brauchst: deinen Mac (MacBook Pro 2017 mit macOS Ventura reicht) oder deinen Windows-PC, dein iPhone mit **Expo Go** (hast du schon) und dasselbe WLAN für beide.

## Einmalig: Node.js installieren (ca. 5 Minuten)

1. Auf dem Mac in Safari öffnen: https://nodejs.org/dist/v22.24.0/node-v22.24.0.pkg
   Das ist Node.js 22 (LTS). Es läuft ab macOS 11, also sicher auf Ventura.
2. Die heruntergeladene Datei doppelklicken und immer auf **Fortfahren** / **Installieren** tippen. Mac-Passwort eingeben.

## Einmalig: App herunterladen

1. Diese Datei öffnen: https://github.com/kabelverbindung2-star/znerol77/archive/refs/heads/claude/project-thread-yws0d8.zip
2. Im Ordner **Downloads** die ZIP doppelklicken. Es entsteht ein Ordner `znerol77-claude-project-thread-yws0d8`. Darin liegt der Ordner **gehirn-expo**.

## Starten (jedes Mal, wenn du die App benutzen willst)

1. Programm **Terminal** öffnen (Cmd + Leertaste, „Terminal“ tippen, Enter).
2. Tippe `cd ` (mit Leerzeichen danach), zieh dann den Ordner **gehirn-expo** aus dem Finder ins Terminal-Fenster und drück Enter.
3. Nur beim allerersten Mal: `npm install` tippen, Enter, warten (1–3 Minuten).
4. `npx expo start` tippen, Enter. Fragt es „Ok to proceed?“, tippe `y` und Enter.
   Fragt der Mac, ob „node“ eingehende Verbindungen erlauben darf: **Erlauben**.
5. Ein QR-Code erscheint. Mit der normalen **Kamera-App** auf dem iPhone scannen und auf den gelben Hinweis tippen. Expo Go öffnet die App.
6. Das Terminal-Fenster offen lassen, solange du die App nutzt.

Beim nächsten Mal reichen Schritt 1, 2, 4 und 5. In Expo Go steht die App dann auch unter „Recently opened“.

## Wenn etwas nicht klappt

- **„Could not connect“ in Expo Go**: Sind iPhone und Mac im selben WLAN? Läuft das Terminal noch? Sonst im Terminal `Ctrl + C` drücken und `npx expo start --tunnel` versuchen.
- **„npm: command not found“**: Node.js ist nicht installiert. Schritt „Node.js installieren“ wiederholen und das Terminal neu öffnen.
- **Expo Go sagt, die SDK-Version passt nicht**: Expo Go im App Store aktualisieren. Die App ist für Expo SDK 58 gebaut (das ist die Version, die Expo Go im App Store gerade kann).

## Was ehrlich gesagt nicht geht

- Die App läuft **nur, solange der Mac `npx expo start` laufen hat**. Expo Go ist ein Testprogramm, keine fertige App aus dem App Store. Eine richtige App ohne Computer bräuchte das Apple-Entwicklerkonto (99 € im Jahr).
- Die Kurzbefehle zeigen auf die Adresse deines Macs (z. B. `exp://192.168.0.23:8081/...`). Ändert sie sich, musst du die Links in den Automationen neu einfügen. Die App sagt dir Bescheid und zeigt dir die neuen Links unter **Mehr › Kurzbefehle einrichten**.
- Echte Bildschirmzeit lesen oder Apps sperren dürfen nur Apps aus dem App Store mit Sonder-Erlaubnis von Apple. Darum weiter über Kurzbefehle.
- Die Privat-KI (läuft ganz auf dem Handy), die Code-Werkstatt, Zeichenvideos und PDFs gibt es nur in der Web-Version. Expo Go kann diese Teile nicht.
- Daten liegen in Expo Go. Wenn du Expo Go löschst, ist alles weg (auch die Mappe). Code der geheimen Mappe vergessen = Geheimes weg.
