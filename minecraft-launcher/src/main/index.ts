import { app, BrowserWindow, ipcMain, safeStorage, shell } from 'electron'
import { spawn, type ChildProcess } from 'child_process'
import { cp, mkdir, readdir, readFile, stat, writeFile } from 'fs/promises'
import { join } from 'path'
import { pfadeVon } from './kern/pfade'
import { vorbereiten, type Status } from './kern/installieren'
import { spielStarten } from './kern/starten'
import { fabricProfil, neuesterLoader } from './kern/fabric'
import { modsAuflisten, modsBereitstellen, modUmschalten } from './kern/mods'
import { eintragen, launcherProgramm, minecraftOrdner } from './kern/offiziell'
import {
  aufCodeWarten,
  erneuern,
  geraeteCodeStarten,
  KontoFehler,
  minecraftAnmelden,
  type Konto
} from './kern/konto'
import { AbbruchFehler } from './kern/netz'

/** Die Minecraft-Version, für die die Mod gebaut ist. */
const MC_VERSION = '26.2'

const basis = join(app.getPath('appData'), '.survival-helfer')
const pfade = pfadeVon(basis)
const eigeneMods = app.isPackaged ? join(process.resourcesPath, 'mods') : join(app.getAppPath(), 'resources', 'mods')

interface Einstellungen {
  ramMb: number
  clientId: string
  /** Weltordner, in den "Spielen" direkt springt (leer = Titelbildschirm) */
  direktWelt: string
  launcherSchliessen: boolean
}

const STANDARD: Einstellungen = { ramMb: 4096, clientId: '', direktWelt: '', launcherSchliessen: false }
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
  if (!safeStorage.isEncryptionAvailable()) {
    return
  }
  try {
    const roh = await readFile(join(basis, 'konto.dat'))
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
    width: 1040,
    height: 660,
    minWidth: 860,
    minHeight: 560,
    backgroundColor: '#111318',
    autoHideMenuBar: true,
    title: 'Survival-Helfer Launcher',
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
    verschluesselung: safeStorage.isEncryptionAvailable()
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
      eigeneMods,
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
    const prozess = await spielStarten({
      pfade,
      ...bereit,
      ramMb: einstellungen.ramMb,
      spieler: { name: konto.name, uuid: konto.uuid, token: konto.mcToken, xuid: konto.xuid },
      clientId: einstellungen.clientId,
      welt,
      log: (z) => senden('log', z)
    })
    spiel = prozess
    senden('spiel', { laeuft: true })
    prozess.on('exit', (code) => {
      spiel = null
      senden('spiel', { laeuft: false, code })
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
    await modsBereitstellen(pfade, MC_VERSION, eigeneMods, arbeit.signal)
    await eintragen(pfade, fabric, einstellungen.ramMb)
    senden('status', { schritt: 'Profil „Survival-Helfer“ eingetragen', fertig: 1, gesamt: 1 })
    const programm = await launcherProgramm()
    let gestartet = false
    if (programm) {
      if (programm.endsWith('.app')) {
        gestartet = (await shell.openPath(programm)) === ''
      } else {
        spawn(programm, [], { detached: true, stdio: 'ignore' }).unref()
        gestartet = true
      }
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
  eigene: await ordnerListe(join(pfade.instanz, 'saves')),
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

ipcMain.handle('mods', () => modsAuflisten(pfade))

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

ipcMain.handle('ordner', async (_e, welcher: string) => {
  const teile = ORDNER[welcher]
  if (!teile) {
    return
  }
  const ordner = join(pfade.instanz, ...teile)
  await mkdir(ordner, { recursive: true })
  await shell.openPath(ordner)
})

ipcMain.handle('link', (_e, url: string) => {
  // Nur feste Microsoft-Seiten, keine beliebigen Links
  if (/^https:\/\/(www\.)?microsoft\.com\/link|^https:\/\/login\.microsoft\.com\/device|^https:\/\/portal\.azure\.com\//.test(url)) {
    void shell.openExternal(url)
  }
})

// ------------------------------------------------------------------ Start

app.whenReady().then(async () => {
  await einstellungenLaden()
  await anmeldungLaden()
  fensterOeffnen()
})

app.on('window-all-closed', () => {
  // Läuft das Spiel noch, bleibt der Launcher im Hintergrund, bis es zu ist
  if (!spiel) {
    app.quit()
  }
})
