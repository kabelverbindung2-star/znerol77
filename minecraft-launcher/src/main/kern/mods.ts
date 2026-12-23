import { copyFile, mkdir, readdir, readFile, rename, unlink, writeFile } from 'fs/promises'
import { basename, join } from 'path'
import type { Pfade } from './pfade'
import { holeJson, ladeDateien, type Datei } from './netz'

const MODRINTH = 'https://api.modrinth.com/v2'
/** Diese Liste merkt sich, welche Mods der Launcher selbst hingelegt hat. Andere Mods bleiben unberührt. */
const LISTE = '.launcher-mods.json'

interface ModrinthVersion {
  version_number: string
  version_type: string
  files: { filename: string; primary: boolean; size: number; url: string; hashes: { sha1: string } }[]
}

export interface ModInfo {
  name: string
  datei: string
  version: string
}

/** Neueste passende Version eines Mods für Fabric und diese Minecraft-Version (von Modrinth). */
async function neueste(projekt: string, titel: string, mc: string, signal?: AbortSignal): Promise<{ datei: Datei; version: string }> {
  const q = new URLSearchParams({ loaders: JSON.stringify(['fabric']), game_versions: JSON.stringify([mc]) })
  const versionen = await holeJson<ModrinthVersion[]>(`${MODRINTH}/project/${projekt}/version?${q}`, signal)
  const v = versionen.find((x) => x.version_type === 'release') ?? versionen[0]
  if (!v) {
    throw new Error(`${titel} gibt es noch nicht für Minecraft ${mc}`)
  }
  const f = v.files.find((x) => x.primary) ?? v.files[0]
  return { datei: { url: f.url, ziel: f.filename, sha1: f.hashes.sha1, groesse: f.size, genauPruefen: true }, version: v.version_number }
}

async function alteListe(ordner: string): Promise<string[]> {
  try {
    return JSON.parse(await readFile(join(ordner, LISTE), 'utf8')) as string[]
  } catch {
    return []
  }
}

const VOICE_CHAT = /^voicechat-fabric-(.*)\.jar(\.aus)?$/

/**
 * Simple Voice Chat (Sprechen im Spiel). Hast du es schon selbst installiert, bleibt deine Datei, sonst wäre es doppelt da
 * und das Spiel startet nicht. Klappt das Laden nicht, geht es ohne (oder mit der alten Version) weiter.
 */
async function voiceChat(ordner: string, mc: string, signal?: AbortSignal): Promise<ModInfo | null> {
  const vomLauncher = await alteListe(ordner)
  const da = (await readdir(ordner)).filter((d) => VOICE_CHAT.test(d))
  if (da.some((d) => !vomLauncher.includes(d))) {
    return null
  }
  try {
    const v = await neueste('simple-voice-chat', 'Simple Voice Chat', mc, signal)
    await ladeDateien([{ ...v.datei, ziel: join(ordner, v.datei.ziel) }], undefined, signal)
    return { name: 'Simple Voice Chat', datei: v.datei.ziel, version: v.version }
  } catch (fehler) {
    if (signal?.aborted) {
      throw fehler
    }
    return da[0] ? { name: 'Simple Voice Chat', datei: da[0], version: VOICE_CHAT.exec(da[0])?.[1] ?? '' } : null
  }
}

/**
 * Legt Fabric API, Simple Voice Chat und die eigenen Mods (aus dem Launcher) in den mods-Ordner.
 * Alte Versionen, die der Launcher selbst hingelegt hat, werden entfernt.
 */
export async function modsBereitstellen(
  pfade: Pfade,
  mc: string,
  eigeneModOrdner: string,
  signal?: AbortSignal
): Promise<ModInfo[]> {
  const ordner = join(pfade.instanz, 'mods')
  await mkdir(ordner, { recursive: true })
  const info: ModInfo[] = []
  const jetzt: string[] = []

  try {
    const api = await neueste('fabric-api', 'Fabric API', mc, signal)
    const dateiname = api.datei.ziel
    await ladeDateien([{ ...api.datei, ziel: join(ordner, dateiname) }], undefined, signal)
    jetzt.push(dateiname)
    info.push({ name: 'Fabric API', datei: dateiname, version: api.version })
  } catch (fehler) {
    // Ohne Internet die vorhandene Fabric API weiter benutzen
    const vorhanden = (await alteListe(ordner)).find((d) => d.startsWith('fabric-api-'))
    if (!vorhanden) {
      throw fehler
    }
    jetzt.push(vorhanden)
    info.push({ name: 'Fabric API', datei: vorhanden, version: vorhanden.replace(/^fabric-api-|\.jar$/g, '') })
  }

  const stimme = await voiceChat(ordner, mc, signal)
  if (stimme) {
    jetzt.push(stimme.datei)
    info.push(stimme)
  }

  let eigene: string[] = []
  try {
    eigene = (await readdir(eigeneModOrdner)).filter((d) => d.endsWith('.jar') && !d.endsWith('-sources.jar'))
  } catch {
    // keine eigenen Mods dabei
  }
  for (const d of eigene) {
    await copyFile(join(eigeneModOrdner, d), join(ordner, d))
    jetzt.push(d)
    const treffer = /^(.*?)-(\d[\w.+-]*)\.jar$/.exec(d)
    info.push({
      name: treffer?.[1] === 'survival-helfer'
        ? 'Saskia Client'
        : treffer ? treffer[1].replace(/-/g, ' ').replace(/\b\w/g, (c) => c.toUpperCase()) : basename(d, '.jar'),
      datei: d,
      version: treffer ? treffer[2] : ''
    })
  }

  for (const alt of await alteListe(ordner)) {
    if (!jetzt.includes(alt)) {
      await unlink(join(ordner, alt)).catch(() => undefined)
    }
  }
  await writeFile(join(ordner, LISTE), JSON.stringify(jetzt, null, 2))
  return info
}

/** Alle Mods im Ordner, auch die, die du selbst hineingelegt hast. */
export async function modsAuflisten(pfade: Pfade): Promise<{ datei: string; vomLauncher: boolean; an: boolean }[]> {
  const ordner = join(pfade.instanz, 'mods')
  const vomLauncher = new Set(await alteListe(ordner))
  try {
    return (await readdir(ordner))
      .filter((d) => d.endsWith('.jar') || d.endsWith('.jar.aus'))
      .sort()
      .map((d) => ({ datei: d, vomLauncher: vomLauncher.has(d), an: d.endsWith('.jar') }))
  } catch {
    return []
  }
}

/** Einen eigenen Mod an- oder ausschalten (".jar" ⇄ ".jar.aus"). Mods vom Launcher bleiben immer an. */
export async function modUmschalten(pfade: Pfade, datei: string): Promise<void> {
  const ordner = join(pfade.instanz, 'mods')
  if (datei.includes('/') || datei.includes('\\') || (await alteListe(ordner)).includes(datei)) {
    throw new Error('Dieser Mod gehört zum Launcher')
  }
  const neu = datei.endsWith('.jar.aus') ? datei.slice(0, -4) : `${datei}.aus`
  await rename(join(ordner, datei), join(ordner, neu))
}
