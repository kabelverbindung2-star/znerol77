import { copyFile, mkdir, readFile, stat, writeFile } from 'fs/promises'
import { homedir } from 'os'
import { join } from 'path'
import type { Pfade } from './pfade'
import type { VersionsDatei } from './mojang'

/**
 * Ersatz, solange Mojang die eigene Anmeldung nicht freigegeben hat:
 * Wir tragen ein Profil "Survival-Helfer" in den offiziellen Minecraft-Launcher ein.
 * Der meldet dich an und startet das Spiel mit unserem Spielordner (gleiche Mods, Welten, Einstellungen).
 */

export const PROFIL_ID = 'survival-helfer'

export function minecraftOrdner(): string {
  if (process.platform === 'win32') {
    return join(process.env.APPDATA ?? join(homedir(), 'AppData', 'Roaming'), '.minecraft')
  }
  if (process.platform === 'darwin') {
    return join(homedir(), 'Library', 'Application Support', 'minecraft')
  }
  return join(homedir(), '.minecraft')
}

/** Die Profil-Dateien, die es gibt (normaler Launcher und Microsoft-Store-/Xbox-Launcher). */
async function profilDateien(mcOrdner: string): Promise<string[]> {
  const gefunden: string[] = []
  for (const name of ['launcher_profiles.json', 'launcher_profiles_microsoft_store.json']) {
    try {
      await stat(join(mcOrdner, name))
      gefunden.push(join(mcOrdner, name))
    } catch {
      // gibt es nicht
    }
  }
  return gefunden
}

export async function eintragen(pfade: Pfade, fabric: VersionsDatei, ramMb: number, mcOrdner = minecraftOrdner()): Promise<string[]> {
  const dateien = await profilDateien(mcOrdner)
  if (dateien.length === 0) {
    throw new Error('Der offizielle Minecraft-Launcher wurde nicht gefunden. Starte ihn einmal und versuch es dann nochmal.')
  }
  // Die Fabric-Version, damit der offizielle Launcher sie kennt (Minecraft selbst lädt er dann selbst)
  const versionOrdner = join(mcOrdner, 'versions', fabric.id)
  await mkdir(versionOrdner, { recursive: true })
  await writeFile(join(versionOrdner, `${fabric.id}.json`), JSON.stringify(fabric, null, 2))

  const jetzt = new Date().toISOString()
  for (const datei of dateien) {
    const daten = JSON.parse(await readFile(datei, 'utf8')) as { profiles?: Record<string, Record<string, unknown>> }
    await copyFile(datei, `${datei}.vor-survival-helfer`)
    daten.profiles ??= {}
    const alt = daten.profiles[PROFIL_ID] ?? {}
    daten.profiles[PROFIL_ID] = {
      ...alt,
      name: 'Saskia Client',
      type: 'custom',
      icon: 'Grass',
      created: alt.created ?? jetzt,
      lastUsed: jetzt,
      lastVersionId: fabric.id,
      gameDir: pfade.instanz,
      javaArgs: `-Xmx${ramMb}M -Xms${Math.min(ramMb, 2048)}M`
    }
    await writeFile(datei, JSON.stringify(daten, null, 2))
  }
  return dateien
}

/** Mögliche Orte des offiziellen Launchers. Gibt den ersten gefundenen zurück. */
export async function launcherProgramm(): Promise<string | null> {
  const kandidaten: string[] = []
  if (process.platform === 'win32') {
    const pf86 = process.env['ProgramFiles(x86)'] ?? 'C:\\Program Files (x86)'
    const pf = process.env.ProgramFiles ?? 'C:\\Program Files'
    kandidaten.push(
      join(pf86, 'Minecraft Launcher', 'MinecraftLauncher.exe'),
      join(pf, 'Minecraft Launcher', 'MinecraftLauncher.exe'),
      join(minecraftOrdner(), 'launcher', 'MinecraftLauncher.exe')
    )
  } else if (process.platform === 'darwin') {
    kandidaten.push('/Applications/Minecraft.app', join(homedir(), 'Applications', 'Minecraft.app'))
  } else {
    kandidaten.push('/usr/bin/minecraft-launcher', join(homedir(), '.local', 'bin', 'minecraft-launcher'))
  }
  for (const k of kandidaten) {
    try {
      await stat(k)
      return k
    } catch {
      // weiter suchen
    }
  }
  return null
}
