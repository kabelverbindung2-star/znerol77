import { app, dialog, type BrowserWindow } from 'electron'
import { join } from 'path'
import electronUpdater from 'electron-updater'
import { appOrdner, austauschbar, macLaden, macSuchen, macTauschen } from './kern/macupdate'

const { autoUpdater } = electronUpdater

/** Der Mac hat seine eigene feste Release, so laden Windows und Mac nur ihre eigenen Updates. */
const MAC_URL = 'https://github.com/kabelverbindung2-star/znerol77/releases/download/launcher-mac'

export const UPDATE_URL = 'https://github.com/kabelverbindung2-star/znerol77/releases/download/launcher-update'

/**
 * Automatische Updates: Beim Start und alle 2 Stunden nachsehen, neue Version im Hintergrund laden und dann
 * fragen, ob neu gestartet werden soll. "Später" = beim Schließen installieren.
 * Quelle ist die feste GitHub-Release "launcher-update" (nicht die "neueste Release" des Repos: die gehört
 * einem anderen Programm, das sich darüber selbst aktualisiert).
 */
export function updatesStarten(fenster: () => BrowserWindow | null, spielLaeuft: () => boolean): void {
  if (!app.isPackaged) {
    return
  }
  if (process.platform === 'darwin') {
    macUpdates(fenster, spielLaeuft)
    return
  }
  autoUpdater.setFeedURL({ provider: 'generic', url: UPDATE_URL })
  autoUpdater.autoDownload = true
  autoUpdater.autoInstallOnAppQuit = true
  autoUpdater.on('error', (e) => console.error('Update:', e?.message ?? e))
  let gefragt = false
  autoUpdater.on('update-downloaded', async (info) => {
    if (gefragt) {
      return
    }
    gefragt = true
    if (spielLaeuft()) {
      return // nicht mitten im Spiel: wird beim Schließen des Launchers installiert
    }
    if ((await neuStartenFragen(fenster(), info.version)) && !spielLaeuft()) {
      autoUpdater.quitAndInstall(true, true)
    }
  })
  const pruefen = (): void => {
    autoUpdater.checkForUpdates().catch((e) => console.error('Update:', e?.message ?? e))
  }
  pruefen()
  setInterval(pruefen, 2 * 60 * 60 * 1000)
}

async function neuStartenFragen(f: BrowserWindow | null, version: string): Promise<boolean> {
  const optionen = {
    type: 'info' as const,
    title: 'Update bereit',
    message: `Version ${version} ist heruntergeladen.`,
    detail: 'Jetzt neu starten und installieren? Bei "Später" wird sie beim Schließen des Launchers installiert.',
    buttons: ['Jetzt neu starten', 'Später'],
    defaultId: 0,
    cancelId: 1
  }
  const antwort = f ? await dialog.showMessageBox(f, optionen) : await dialog.showMessageBox(optionen)
  return antwort.response === 0
}

let macPruefen: (() => Promise<string | null>) | null = null

/** Dasselbe für den Mac, mit eigenem Austausch der App (siehe macupdate.ts). */
function macUpdates(fenster: () => BrowserWindow | null, spielLaeuft: () => boolean): void {
  const app0 = appOrdner(process.execPath)
  let neu: string | null = null
  let geladen = ''
  let oeffnen = false
  let laedt: Promise<void> | null = null
  app.on('will-quit', () => {
    if (neu && app0) {
      macTauschen(neu, app0, oeffnen)
      neu = null
    }
  })
  const laden = async (info: Parameters<typeof macLaden>[1]): Promise<void> => {
    if (!app0 || !(await austauschbar(app0)) || geladen === info.version) {
      return
    }
    neu = await macLaden(MAC_URL, info, join(app.getPath('appData'), '.survival-helfer', 'launcher-update'))
    geladen = info.version
    if (!spielLaeuft() && (await neuStartenFragen(fenster(), info.version)) && !spielLaeuft()) {
      oeffnen = true
      app.quit()
    }
  }
  macPruefen = async () => {
    const info = await macSuchen(MAC_URL, app.getVersion())
    if (info) {
      laedt ??= laden(info)
        .catch((e) => console.error('Update:', (e as Error).message))
        .finally(() => (laedt = null))
    }
    return info?.version ?? null
  }
  const pruefen = (): void => {
    macPruefen?.().catch((e) => console.error('Update:', (e as Error).message))
  }
  pruefen()
  setInterval(pruefen, 2 * 60 * 60 * 1000)
}

/**
 * Mac: Aus dem Download-Ordner oder vom Abbild gestartet, kann sich der Launcher nicht selbst aktualisieren.
 * Darum bietet er an, sich in den Ordner „Programme“ zu legen. true = er startet dort gleich neu.
 */
export async function inProgrammeLegen(): Promise<boolean> {
  if (process.platform !== 'darwin' || !app.isPackaged || app.isInApplicationsFolder()) {
    return false
  }
  const antwort = await dialog.showMessageBox({
    type: 'question',
    message: 'Launcher in den Ordner „Programme“ legen?',
    detail: 'Nur dort kann er sich selbst aktualisieren.',
    buttons: ['Ja', 'Jetzt nicht'],
    defaultId: 0,
    cancelId: 1
  })
  try {
    return antwort.response === 0 && app.moveToApplicationsFolder({ conflictHandler: () => true })
  } catch (e) {
    console.error('Programme-Ordner:', (e as Error).message)
    return false
  }
}

/** Für den Knopf „Nach Updates suchen“: Version des neuen Launchers (lädt dann von selbst), null = keiner da. */
export async function launcherSuchen(): Promise<string | null> {
  if (!app.isPackaged) {
    return null
  }
  if (process.platform === 'darwin') {
    return macPruefen ? macPruefen() : null
  }
  const e = await autoUpdater.checkForUpdates()
  return e?.isUpdateAvailable ? e.updateInfo.version : null
}
