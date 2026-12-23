import { app, dialog, type BrowserWindow } from 'electron'
import electronUpdater from 'electron-updater'

const { autoUpdater } = electronUpdater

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
    const f = fenster()
    const optionen = {
      type: 'info' as const,
      title: 'Update bereit',
      message: `Version ${info.version} ist heruntergeladen.`,
      detail: 'Jetzt neu starten und installieren? Bei "Später" wird sie beim Schließen des Launchers installiert.',
      buttons: ['Jetzt neu starten', 'Später'],
      defaultId: 0,
      cancelId: 1
    }
    const antwort = f ? await dialog.showMessageBox(f, optionen) : await dialog.showMessageBox(optionen)
    if (antwort.response === 0 && !spielLaeuft()) {
      autoUpdater.quitAndInstall(true, true)
    }
  })
  const pruefen = (): void => {
    autoUpdater.checkForUpdates().catch((e) => console.error('Update:', e?.message ?? e))
  }
  pruefen()
  setInterval(pruefen, 2 * 60 * 60 * 1000)
}

/** Für den Knopf „Nach Updates suchen“: Version des neuen Launchers (lädt dann von selbst), null = keiner da. */
export async function launcherSuchen(): Promise<string | null> {
  if (!app.isPackaged) {
    return null
  }
  const e = await autoUpdater.checkForUpdates()
  return e?.isUpdateAvailable ? e.updateInfo.version : null
}
