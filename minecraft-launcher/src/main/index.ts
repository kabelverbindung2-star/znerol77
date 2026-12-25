import { app, BrowserWindow, ipcMain, safeStorage, shell } from 'electron'
import { spawn, type ChildProcess } from 'child_process'
import { cp, mkdir, readdir, readFile, stat, writeFile } from 'fs/promises'
import { join } from 'path'
import { totalmem } from 'os'
import { installieren, installierte, loeschen, suchen } from './kern/modrinth'
import { nameOk, sichern, weltInfos } from './kern/welten'
import { absturzGrund } from './kern/absturz'
import { pfadeVon } from './kern/pfade'
import { vorbereiten, type Status } from './kern/installieren'
import { spielStarten } from './kern/starten'
import { fabricProfil, neuesterLoader } from './kern/fabric'
import { modsAuflisten, modsBereitstellen, modUmschalten } from './kern/mods'
import { eintragen, launcherProgramm, minecraftOrdner } from './kern/offiziell'
import { spielenDruecken } from './kern/autoklick'
import {
  aufCodeWarten,
  erneuern,
  geraeteCodeStarten,
  KontoFehler,
  minecraftAnmelden,
  type Konto
} from './kern/konto'
import { AbbruchFehler } from './kern/netz'
import { kiStand, kiStarten, modellLaden, MODELLE } from './kern/ki'
import { bildKiLaden, bildKiLoeschen, bildKiStand } from './kern/bildki'
import { besterModOrdner, modAktualisieren } from './kern/modupdate'
import { inProgrammeLegen, launcherSuchen, updatesStarten } from './update'

/** Die Minecraft-Version, für die die Mod gebaut ist. */
const MC_VERSION = '26.2'

const basis = join(app.getPath('appData'), '.survival-helfer')
const pfade = pfadeVon(basis)
const eigeneMods = app.isPackaged ? join(process.resourcesPath, 'mods') : join(app.getAppPath(), 'resources', 'mods')

/** Hier liegt die Mod, wenn der Launcher eine neuere als die eingebaute geladen hat. */
const geladeneMods = join(basis, 'mod-update')

/** Die Bilder-KI liegt außerhalb vom Launcher, damit sie Updates überlebt. */
const bildKiOrdner = join(basis, 'bild-ki')

interface Einstellungen {
  ramMb: number
  clientId: string
  /** Weltordner, in den "Spielen" direkt springt (leer = Titelbildschirm) */
  direktWelt: string
  launcherSchliessen: boolean
  autoKlick: boolean
  direktSpielen: boolean
  /** Vor dem Spielen Ollama mitstarten (für „!ki“ im Spiel), wenn es installiert ist */
  kiMitstarten: boolean
  /** Gesamte Spielzeit in Minuten (nur über diesen Launcher gestartet) */
  spielzeitMin: number
}

const STANDARD: Einstellungen = { ramMb: 4096, clientId: '', direktWelt: '', launcherSchliessen: false, autoKlick: true, direktSpielen: true, kiMitstarten: true, spielzeitMin: 0 }
let modVersion = ''
let einstellungen: Einstellungen = { ...STANDARD }

interface Gespeichert {
  refresh: string
  konto: Konto
}
let anmeldung: Gespeichert | null = null

let fenster: BrowserWindow | null = null
let spiel: ChildProcess | null = null
let arbeit: AbortController | null = null
let kontoArbeit: AbortController | null = null

function senden(kanal: string, daten: unknown): void {
  fenster?.webContents.send(kanal, daten)
}

// ------------------------------------------------------------------ Speichern

async function einstellungenLaden(): Promise<void> {
  try {
    einstellungen = { ...STANDARD, ...JSON.parse(await readFile(join(basis, 'launcher.json'), 'utf8')) }
  } catch {
    einstellungen = { ...STANDARD }
  }
}

async function einstellungenSpeichern(): Promise<void> {
  await mkdir(basis, { recursive: true })
  await writeFile(join(basis, 'launcher.json'), JSON.stringify(einstellungen, null, 2))
}

/** Das Anmelde-Token wird nur verschlüsselt gespeichert (Windows: an dein Benutzerkonto gebunden). */
async function anmeldungLaden(): Promise<void> {
  try {
    const roh = await readFile(join(basis, 'konto.dat'))
    // Erst nachsehen, ob es etwas gibt: Auf dem Mac fragt der Schlüsselbund sonst umsonst nach dem Passwort
    if (roh.length === 0 || !safeStorage.isEncryptionAvailable()) {
      return
    }
    anmeldung = JSON.parse(safeStorage.decryptString(roh)) as Gespeichert
  } catch {
    anmeldung = null
  }
}

async function anmeldungSpeichern(): Promise<void> {
  const datei = join(basis, 'konto.dat')
  await mkdir(basis, { recursive: true })
  if (!anmeldung || !safeStorage.isEncryptionAvailable()) {
    await writeFile(datei, '')
    return
  }
  await writeFile(datei, safeStorage.encryptString(JSON.stringify(anmeldung)))
}

function fehlerText(fehler: unknown): string {
  if (fehler instanceof AbbruchFehler) {
    return 'Abgebrochen.'
  }
  if (fehler instanceof KontoFehler) {
    return fehler.message
  }
  const text = fehler instanceof Error ? fehler.message : String(fehler)
  if (/fetch failed|ENOTFOUND|ECONNRE|ETIMEDOUT/.test(text)) {
    return 'Keine Verbindung zum Internet (oder der Server antwortet nicht).'
  }
  return text
}

// ------------------------------------------------------------------ Anmeldung

async function gueltigesKonto(): Promise<Konto> {
  if (!anmeldung) {
    throw new KontoFehler('Bitte zuerst mit Microsoft anmelden.')
  }
  if (Date.now() < anmeldung.konto.ablauf) {
    return anmeldung.konto
  }
  const tokens = await erneuern(einstellungen.clientId, anmeldung.refresh)
  const konto = await minecraftAnmelden(tokens.access_token)
  anmeldung = { refresh: tokens.refresh_token, konto }
  await anmeldungSpeichern()
  return konto
}

// ------------------------------------------------------------------ Fenster

function fensterOeffnen(): void {
  fenster = new BrowserWindow({
    width: 1120,
    height: 720,
    minWidth: 860,
    minHeight: 560,
    backgroundColor: '#07070a',
    autoHideMenuBar: true,
    // Moderne Titelleiste: eigene dunkle Fläche, die Fenster-Knöpfe zeichnet das System darüber
    titleBarStyle: 'hidden',
    titleBarOverlay: { color: '#07070a', symbolColor: '#d4d4d8', height: 40 },
    trafficLightPosition: { x: 14, y: 13 },
    title: 'SO₄²⁻',
    webPreferences: {
      preload: join(__dirname, '../preload/index.mjs'),
      sandbox: false,
      contextIsolation: true
    }
  })
  // Links öffnen im Browser, nie im Launcher-Fenster
  fenster.webContents.setWindowOpenHandler(({ url }) => {
    if (url.startsWith('https://')) {
      void shell.openExternal(url)
    }
    return { action: 'deny' }
  })
  if (!app.isPackaged && process.env.ELECTRON_RENDERER_URL) {
    void fenster.loadURL(process.env.ELECTRON_RENDERER_URL)
  } else {
    void fenster.loadFile(join(__dirname, '../renderer/index.html'))
  }
  fenster.on('closed', () => {
    fenster = null
  })
}

// ------------------------------------------------------------------ Befehle aus dem Fenster

function zustand(): unknown {
  return {
    einstellungen,
    konto: anmeldung ? { name: anmeldung.konto.name, uuid: anmeldung.konto.uuid } : null,
    mc: MC_VERSION,
    version: app.getVersion(),
    basis,
    laeuft: spiel !== null,
    beschaeftigt: arbeit !== null,
    // Der Mac hat immer einen Schlüsselbund; schon das Nachfragen kann dort ein Passwortfenster öffnen
    verschluesselung: process.platform === 'darwin' || safeStorage.isEncryptionAvailable(),
    system: process.platform,
    ramGesamtMb: Math.round(totalmem() / 1024 / 1024),
    modVersion
  }
}

/** Vor dem Spielen: neueste Mod holen (nur etwa 1 MB) und auf Wunsch Ollama für „!ki“ mitstarten. */
async function spielVorbereiten(): Promise<string> {
  if (einstellungen.kiMitstarten) {
    void kiStarten()
  }
  return modHolen()
}

let modArbeit: Promise<string> | null = null

/** Neue Mod holen, nie zweimal gleichzeitig. Ist eine neue da, sagt das Fenster Bescheid (sonst merkt man das Update gar nicht). */
function modHolen(streng = false): Promise<string> {
  modArbeit ??= (async () => {
    const vorher = modVersion
    try {
      return await modAktualisieren(eigeneMods, geladeneMods, MC_VERSION, undefined, streng)
    } finally {
      modArbeit = null
      await modVersionLesen()
      if (modVersion !== vorher) {
        senden('mod:neu', { version: modVersion, zustand: zustand() })
      }
    }
  })()
  return modArbeit
}

/** Knopf „Nach Updates suchen“. */
ipcMain.handle('updates', async () => {
  const vorher = modVersion
  try {
    await modHolen(true)
    const launcher = await launcherSuchen()
    return { ok: true, mod: modVersion !== vorher ? modVersion : null, launcher, modVersion }
  } catch (e) {
    console.error('Update-Suche:', (e as Error).message)
    return { ok: false, fehler: 'Ich komme gerade nicht an die Updates. Hast du Internet? Sonst versuch es gleich nochmal.' }
  }
})

/** Version der Mod, die beim Spielen benutzt wird, aus dem Dateinamen. */
async function modVersionLesen(): Promise<void> {
  try {
    const jar = (await readdir(await besterModOrdner(eigeneMods, geladeneMods))).find((d) => /^survival-helfer-[\d.]+\.jar$/.test(d))
    modVersion = jar ? jar.replace(/^survival-helfer-|\.jar$/g, '') : ''
  } catch {
    modVersion = ''
  }
}

ipcMain.handle('zustand', () => zustand())

ipcMain.handle('einstellungen:setzen', async (_e, teil: Partial<Einstellungen>) => {
  const neu = { ...einstellungen }
  if (typeof teil.ramMb === 'number') {
    neu.ramMb = Math.max(1024, Math.min(32768, Math.round(teil.ramMb / 256) * 256))
  }
  if (typeof teil.clientId === 'string') {
    neu.clientId = teil.clientId.trim()
  }
  if (typeof teil.direktWelt === 'string') {
    neu.direktWelt = teil.direktWelt
  }
  if (typeof teil.direktSpielen === 'boolean') {
    neu.direktSpielen = teil.direktSpielen
  }
  if (typeof teil.kiMitstarten === 'boolean') {
    neu.kiMitstarten = teil.kiMitstarten
  }
  if (typeof teil.autoKlick === 'boolean') {
    neu.autoKlick = teil.autoKlick
  }
  if (typeof teil.launcherSchliessen === 'boolean') {
    neu.launcherSchliessen = teil.launcherSchliessen
  }
  einstellungen = neu
  await einstellungenSpeichern()
  return zustand()
})

ipcMain.handle('konto:anmelden', async () => {
  kontoArbeit?.abort()
  kontoArbeit = new AbortController()
  const signal = kontoArbeit.signal
  try {
    const code = await geraeteCodeStarten(einstellungen.clientId, signal)
    senden('konto:code', { code: code.user_code, adresse: code.verification_uri })
    const tokens = await aufCodeWarten(einstellungen.clientId, code, signal)
    const konto = await minecraftAnmelden(tokens.access_token, signal)
    anmeldung = { refresh: tokens.refresh_token, konto }
    await anmeldungSpeichern()
    return { ok: true, zustand: zustand() }
  } catch (fehler) {
    return { ok: false, fehler: fehlerText(fehler) }
  } finally {
    kontoArbeit = null
  }
})

ipcMain.handle('konto:abbrechen', () => {
  kontoArbeit?.abort()
})

ipcMain.handle('konto:abmelden', async () => {
  anmeldung = null
  await anmeldungSpeichern()
  return zustand()
})

ipcMain.handle('abbrechen', () => {
  arbeit?.abort()
})

ipcMain.handle('spielen', async () => {
  if (spiel || arbeit) {
    return { ok: false, fehler: 'Läuft schon.' }
  }
  arbeit = new AbortController()
  try {
    // Erst anmelden (geht schnell), dann laden – so wartet man nicht umsonst
    const konto = await gueltigesKonto()
    const bereit = await vorbereiten({
      pfade,
      mc: MC_VERSION,
      eigeneMods: await spielVorbereiten(),
      melden: (s: Status) => senden('status', s),
      signal: arbeit.signal
    })
    senden('status', { schritt: 'Minecraft startet …', fertig: 1, gesamt: 1 })
    let welt: string | undefined
    if (einstellungen.direktWelt) {
      try {
        await stat(join(pfade.instanz, 'saves', einstellungen.direktWelt))
        welt = einstellungen.direktWelt
      } catch {
        welt = undefined
      }
    }
    const letzteZeilen: string[] = []
    const prozess = await spielStarten({
      pfade,
      ...bereit,
      ramMb: einstellungen.ramMb,
      spieler: { name: konto.name, uuid: konto.uuid, token: konto.mcToken, xuid: konto.xuid },
      clientId: einstellungen.clientId,
      welt,
      log: (z) => {
        letzteZeilen.push(z)
        if (letzteZeilen.length > 800) {
          letzteZeilen.shift()
        }
        senden('log', z)
      }
    })
    spiel = prozess
    const start = Date.now()
    senden('spiel', { laeuft: true })
    prozess.on('exit', (code) => {
      spiel = null
      einstellungen.spielzeitMin += (Date.now() - start) / 60000
      void einstellungenSpeichern()
      const grund = code ? absturzGrund(letzteZeilen, einstellungen.ramMb) : null
      senden('spiel', { laeuft: false, code, grund, zustand: zustand() })
      // Fenster schon zu: dann ist der Launcher fertig. Sonst wieder zeigen (falls versteckt).
      if (fenster === null) {
        app.quit()
      } else {
        fenster.show()
      }
    })
    if (einstellungen.launcherSchliessen) {
      fenster?.hide()
    }
    return { ok: true }
  } catch (fehler) {
    return { ok: false, fehler: fehlerText(fehler) }
  } finally {
    arbeit = null
  }
})

ipcMain.handle('offiziell', async () => {
  if (arbeit) {
    return { ok: false, fehler: 'Läuft schon.' }
  }
  arbeit = new AbortController()
  try {
    senden('status', { schritt: 'Fabric und Mods vorbereiten', fertig: 0, gesamt: 1 })
    const loader = await neuesterLoader(MC_VERSION, arbeit.signal)
    const fabric = await fabricProfil(pfade, MC_VERSION, loader, arbeit.signal)
    await modsBereitstellen(pfade, MC_VERSION, await spielVorbereiten(), arbeit.signal)
    await eintragen(pfade, fabric, einstellungen.ramMb)
    senden('status', { schritt: 'Profil „Saskia Client“ eingetragen', fertig: 1, gesamt: 1 })
    const programm = await launcherProgramm()
    let gestartet = false
    if (!programm && process.platform === 'win32') {
      // Launcher aus dem Microsoft Store / der Xbox-App: hat keine normale .exe, wird über den App-Ordner gestartet
      spawn('explorer.exe', ['shell:AppsFolder\\Microsoft.4297127D64EC6_8wekyb3d8bbwe!Minecraft'], {
        detached: true,
        stdio: 'ignore'
      }).unref()
      gestartet = true
    } else if (programm) {
      if (programm.endsWith('.app')) {
        gestartet = (await shell.openPath(programm)) === ''
      } else {
        spawn(programm, [], { detached: true, stdio: 'ignore' }).unref()
        gestartet = true
      }
    }
    if (gestartet && einstellungen.autoKlick && process.platform === 'win32') {
      // Im Minecraft-Launcher selbst auf "Spielen" drücken (läuft im Hintergrund weiter)
      void spielenDruecken().then((ok) =>
        senden('status', {
          schritt: ok ? 'Im Minecraft-Launcher auf „Spielen“ gedrückt' : 'Bitte im Minecraft-Launcher selbst auf „Spielen“ drücken',
          fertig: 1,
          gesamt: 1
        })
      )
    }
    return { ok: true, gestartet }
  } catch (fehler) {
    return { ok: false, fehler: fehlerText(fehler) }
  } finally {
    arbeit = null
  }
})

async function ordnerListe(ordner: string): Promise<string[]> {
  try {
    const eintraege = await readdir(ordner, { withFileTypes: true })
    return eintraege.filter((e) => e.isDirectory()).map((e) => e.name).sort((a, b) => a.localeCompare(b))
  } catch {
    return []
  }
}

ipcMain.handle('welten', async () => ({
  eigene: await weltInfos(join(pfade.instanz, 'saves')),
  normal: await ordnerListe(join(minecraftOrdner(), 'saves'))
}))

/** Kopiert eine Welt aus dem normalen Minecraft in den Launcher. Das Original bleibt, wie es ist. */
ipcMain.handle('welt:importieren', async (_e, name: string) => {
  if (typeof name !== 'string' || !name || name.includes('/') || name.includes('\\') || name.startsWith('.')) {
    return { ok: false, fehler: 'Ungültiger Name.' }
  }
  const ziel = join(pfade.instanz, 'saves', name)
  try {
    await stat(ziel)
    return { ok: false, fehler: 'Eine Welt mit diesem Namen gibt es im Launcher schon.' }
  } catch {
    // gut, noch nicht da
  }
  try {
    await mkdir(join(pfade.instanz, 'saves'), { recursive: true })
    await cp(join(minecraftOrdner(), 'saves', name), ziel, {
      recursive: true,
      filter: (quelle) => !quelle.endsWith('session.lock')
    })
    return { ok: true }
  } catch (fehler) {
    return { ok: false, fehler: fehlerText(fehler) }
  }
})

ipcMain.handle('welt:sichern', async (_e, name: unknown) => {
  if (!nameOk(name)) {
    return { ok: false, fehler: 'Ungültiger Name.' }
  }
  if (spiel) {
    return { ok: false, fehler: 'Erst Minecraft schließen, sonst ist die Sicherung vielleicht nicht vollständig.' }
  }
  try {
    return { ok: true, name: await sichern(join(pfade.instanz, 'saves'), join(basis, 'sicherungen'), name) }
  } catch (fehler) {
    return { ok: false, fehler: fehlerText(fehler) }
  }
})

ipcMain.handle('welt:ordner', async (_e, name: unknown) => {
  if (nameOk(name)) {
    await shell.openPath(join(pfade.instanz, 'saves', name))
  }
})

ipcMain.handle('mods', async () => {
  const titel = await installierte(pfade)
  return (await modsAuflisten(pfade)).map((m) => ({ ...m, titel: titel[m.datei.replace(/\.aus$/, '')]?.titel ?? '' }))
})

ipcMain.handle('modrinth:suchen', async (_e, text: unknown) => {
  try {
    return { ok: true, treffer: await suchen(MC_VERSION, typeof text === 'string' ? text.slice(0, 100) : '') }
  } catch (fehler) {
    return { ok: false, fehler: fehlerText(fehler) }
  }
})

ipcMain.handle('modrinth:installieren', async (_e, id: unknown, titel: unknown) => {
  if (typeof id !== 'string' || typeof titel !== 'string') {
    return { ok: false, fehler: 'Ungültig.' }
  }
  try {
    return { ok: true, namen: await installieren(pfade, MC_VERSION, id, titel.slice(0, 80)) }
  } catch (fehler) {
    return { ok: false, fehler: fehlerText(fehler) }
  }
})

ipcMain.handle('mod:loeschen', async (_e, datei: unknown) => {
  if (typeof datei !== 'string') {
    return { ok: false, fehler: 'Ungültig.' }
  }
  if (spiel) {
    return { ok: false, fehler: 'Erst Minecraft schließen (Windows sperrt die Datei, solange es läuft).' }
  }
  const launcherMods = (await modsAuflisten(pfade)).filter((m) => m.vomLauncher).map((m) => m.datei)
  if (launcherMods.includes(datei)) {
    return { ok: false, fehler: 'Dieser Mod gehört zum Launcher.' }
  }
  try {
    await loeschen(pfade, datei)
    return { ok: true }
  } catch (fehler) {
    return { ok: false, fehler: fehlerText(fehler) }
  }
})

ipcMain.handle('mod:umschalten', async (_e, datei: string) => {
  try {
    await modUmschalten(pfade, datei)
    return { ok: true }
  } catch (fehler) {
    return { ok: false, fehler: fehlerText(fehler) }
  }
})

const ORDNER: Record<string, string[]> = {
  spiel: [],
  mods: ['mods'],
  welten: ['saves'],
  skripte: ['config', 'survivalhelfer', 'skripte'],
  screenshots: ['screenshots']
}

// ------------------------------------------------------------------ KI (Ollama)

let modellArbeit: AbortController | null = null

ipcMain.handle('ki', async () => ({ ...(await kiStand()), auswahl: MODELLE, laedt: modellArbeit !== null }))

ipcMain.handle('ki:starten', async () => {
  const stand = await kiStarten()
  return { ok: stand.laeuft, fehler: stand.laeuft ? undefined : 'Ollama startet nicht. Öffne es bitte einmal selbst.' }
})

ipcMain.handle('ki:laden', async (_e, name: unknown) => {
  if (modellArbeit) {
    return { ok: false, fehler: 'Es wird schon ein Modell geladen.' }
  }
  modellArbeit = new AbortController()
  let zuletzt = 0
  try {
    await modellLaden(String(name), (fertig, gesamt) => {
      if (Date.now() - zuletzt > 250) {
        zuletzt = Date.now()
        senden('ki:fortschritt', { fertig, gesamt })
      }
    }, modellArbeit.signal)
    return { ok: true }
  } catch (fehler) {
    return { ok: false, fehler: modellArbeit.signal.aborted ? 'Abgebrochen. Beim nächsten Mal geht es da weiter.' : fehlerText(fehler) }
  } finally {
    modellArbeit = null
  }
})

ipcMain.handle('bildki', async () => ({ ...(await bildKiStand(bildKiOrdner)), laedt: bildArbeit !== null }))

let bildArbeit: AbortController | null = null

ipcMain.handle('bildki:laden', async () => {
  if (bildArbeit) {
    return { ok: false, fehler: 'Die Bilder-KI wird schon geladen.' }
  }
  const arbeit = new AbortController()
  bildArbeit = arbeit
  let zuletzt = 0
  try {
    await bildKiLaden(bildKiOrdner, (fertig, gesamt) => {
      if (Date.now() - zuletzt > 250) {
        zuletzt = Date.now()
        senden('bildki:fortschritt', { fertig, gesamt })
      }
    }, arbeit.signal)
    return { ok: true }
  } catch (fehler) {
    return { ok: false, fehler: arbeit.signal.aborted ? 'Abgebrochen. Beim nächsten Mal geht es da weiter.' : fehlerText(fehler) }
  } finally {
    bildArbeit = null
  }
})

ipcMain.handle('bildki:abbrechen', () => {
  bildArbeit?.abort()
})

ipcMain.handle('bildki:loeschen', async () => {
  if (bildArbeit) {
    return { ok: false, fehler: 'Erst den Download abbrechen.' }
  }
  try {
    await bildKiLoeschen(bildKiOrdner)
    return { ok: true }
  } catch {
    return { ok: false, fehler: 'Das geht gerade nicht. Mach Minecraft zu und versuch es nochmal.' }
  }
})

ipcMain.handle('ki:abbrechen', () => {
  modellArbeit?.abort()
})

ipcMain.handle('ordner', async (_e, welcher: string) => {
  const teile = ORDNER[welcher]
  if (!teile && welcher !== 'sicherungen') {
    return
  }
  const ordner = welcher === 'sicherungen' ? join(basis, 'sicherungen') : join(pfade.instanz, ...teile)
  await mkdir(ordner, { recursive: true })
  await shell.openPath(ordner)
})

ipcMain.handle('link', (_e, url: string) => {
  // Nur feste Microsoft-Seiten, keine beliebigen Links
  if (url === 'https://ollama.com/download') {
    void shell.openExternal(url)
    return
  }
  if (/^https:\/\/modrinth\.com\/mod\/[\w-]+$/.test(url) || /^https:\/\/(www\.)?microsoft\.com\/link|^https:\/\/login\.microsoft\.com\/device|^https:\/\/portal\.azure\.com\//.test(url)) {
    void shell.openExternal(url)
  }
})

// ------------------------------------------------------------------ Start

app.whenReady().then(async () => {
  if (await inProgrammeLegen()) {
    return
  }
  await einstellungenLaden()
  await anmeldungLaden()
  await modVersionLesen()
  fensterOeffnen()
  updatesStarten(() => fenster, () => spiel !== null)
  // Neue Mod gleich im Hintergrund holen, dann geht SPIELEN sofort los
  void modHolen()
  setInterval(() => void modHolen(), 30 * 60 * 1000)
})

// Mac: Klick aufs Symbol im Dock, während nur noch das Spiel läuft
app.on('activate', () => {
  if (app.isReady() && fenster === null && spiel) {
    fensterOeffnen()
  }
})

app.on('window-all-closed', () => {
  // Läuft das Spiel noch, bleibt der Launcher im Hintergrund, bis es zu ist
  if (!spiel) {
    app.quit()
  }
})
