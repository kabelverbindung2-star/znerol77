import { contextBridge, ipcRenderer, type IpcRendererEvent } from 'electron'

function abonnieren<T>(kanal: string, cb: (daten: T) => void): () => void {
  const zuhoerer = (_e: IpcRendererEvent, daten: T): void => cb(daten)
  ipcRenderer.on(kanal, zuhoerer)
  return () => {
    ipcRenderer.removeListener(kanal, zuhoerer)
  }
}

const api = {
  zustand: () => ipcRenderer.invoke('zustand'),
  einstellungenSetzen: (teil: Record<string, unknown>) => ipcRenderer.invoke('einstellungen:setzen', teil),
  anmelden: () => ipcRenderer.invoke('konto:anmelden'),
  anmeldenAbbrechen: () => ipcRenderer.invoke('konto:abbrechen'),
  abmelden: () => ipcRenderer.invoke('konto:abmelden'),
  spielen: () => ipcRenderer.invoke('spielen'),
  offiziell: () => ipcRenderer.invoke('offiziell'),
  abbrechen: () => ipcRenderer.invoke('abbrechen'),
  welten: () => ipcRenderer.invoke('welten'),
  weltImportieren: (name: string) => ipcRenderer.invoke('welt:importieren', name),
  mods: () => ipcRenderer.invoke('mods'),
  modLoeschen: (datei: string) => ipcRenderer.invoke('mod:loeschen', datei),
  modSuchen: (text: string) => ipcRenderer.invoke('modrinth:suchen', text),
  modInstallieren: (id: string, titel: string) => ipcRenderer.invoke('modrinth:installieren', id, titel),
  weltSichern: (name: string) => ipcRenderer.invoke('welt:sichern', name),
  weltOrdner: (name: string) => ipcRenderer.invoke('welt:ordner', name),
  modUmschalten: (datei: string) => ipcRenderer.invoke('mod:umschalten', datei),
  ordner: (welcher: string) => ipcRenderer.invoke('ordner', welcher),
  updates: () => ipcRenderer.invoke('updates'),
  beiModNeu: (cb: (s: unknown) => void) => abonnieren('mod:neu', cb),
  ki: () => ipcRenderer.invoke('ki'),
  kiStarten: () => ipcRenderer.invoke('ki:starten'),
  kiLaden: (name: string) => ipcRenderer.invoke('ki:laden', name),
  kiAbbrechen: () => ipcRenderer.invoke('ki:abbrechen'),
  beiKi: (cb: (s: unknown) => void) => abonnieren('ki:fortschritt', cb),
  bildKi: () => ipcRenderer.invoke('bildki'),
  bildKiLaden: () => ipcRenderer.invoke('bildki:laden'),
  bildKiAbbrechen: () => ipcRenderer.invoke('bildki:abbrechen'),
  bildKiLoeschen: () => ipcRenderer.invoke('bildki:loeschen'),
  beiBildKi: (cb: (s: unknown) => void) => abonnieren('bildki:fortschritt', cb),
  link: (url: string) => ipcRenderer.invoke('link', url),
  beiStatus: (cb: (s: unknown) => void) => abonnieren('status', cb),
  beiLog: (cb: (z: string) => void) => abonnieren('log', cb),
  beiSpiel: (cb: (s: unknown) => void) => abonnieren('spiel', cb),
  beiCode: (cb: (c: unknown) => void) => abonnieren('konto:code', cb)
}

contextBridge.exposeInMainWorld('launcher', api)
export type LauncherApi = typeof api
