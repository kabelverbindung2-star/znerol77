import { mkdir, readFile, unlink, writeFile } from 'fs/promises'
import { join } from 'path'
import type { Pfade } from './pfade'
import { holeJson, ladeDateien } from './netz'

const MODRINTH = 'https://api.modrinth.com/v2'
/** Fabric API hält der Launcher selbst aktuell. */
export const FABRIC_API_ID = 'P7dR8mSH'
/** Welche Datei im mods-Ordner von welchem Modrinth-Projekt kommt. */
const LISTE = '.modrinth-mods.json'

export interface Treffer {
  id: string
  slug: string
  titel: string
  text: string
  bild: string
  downloads: number
  autor: string
}

interface SuchAntwort {
  hits: {
    project_id: string
    slug: string
    title: string
    description: string
    icon_url?: string | null
    downloads: number
    author: string
  }[]
}

interface Version {
  id: string
  name: string
  version_number: string
  version_type: string
  files: { filename: string; primary: boolean; size: number; url: string; hashes: { sha1: string } }[]
  dependencies: { project_id: string | null; dependency_type: string }[]
}

interface Eintrag {
  id: string
  titel: string
  version: string
}

/** Sucht Fabric-Mods für die Minecraft-Version. Ohne Suchtext: die beliebtesten. */
export async function suchen(mc: string, text: string, signal?: AbortSignal): Promise<Treffer[]> {
  const q = new URLSearchParams({
    query: text.trim(),
    facets: JSON.stringify([['categories:fabric'], [`versions:${mc}`], ['project_type:mod']]),
    index: text.trim() ? 'relevance' : 'downloads',
    limit: '24'
  })
  const a = await holeJson<SuchAntwort>(`${MODRINTH}/search?${q}`, signal)
  return a.hits
    .filter((h) => h.project_id !== FABRIC_API_ID)
    .map((h) => ({
      id: h.project_id,
      slug: h.slug,
      titel: h.title,
      text: h.description,
      bild: h.icon_url ?? '',
      downloads: h.downloads,
      autor: h.author
    }))
}

async function listeLesen(ordner: string): Promise<Record<string, Eintrag>> {
  try {
    return JSON.parse(await readFile(join(ordner, LISTE), 'utf8')) as Record<string, Eintrag>
  } catch {
    return {}
  }
}

/** Was von Modrinth installiert ist: Dateiname → Projekt. */
export async function installierte(pfade: Pfade): Promise<Record<string, Eintrag>> {
  return listeLesen(join(pfade.instanz, 'mods'))
}

async function neuesteVersion(mc: string, id: string, signal?: AbortSignal): Promise<Version | null> {
  const q = new URLSearchParams({ loaders: JSON.stringify(['fabric']), game_versions: JSON.stringify([mc]) })
  const versionen = await holeJson<Version[]>(`${MODRINTH}/project/${encodeURIComponent(id)}/version?${q}`, signal)
  return versionen.find((v) => v.version_type === 'release') ?? versionen[0] ?? null
}

/**
 * Installiert einen Mod (neueste passende Version) und alles, was er unbedingt braucht.
 * Eine ältere Version desselben Mods wird ersetzt. Gibt die Namen der installierten Mods zurück.
 */
export async function installieren(
  pfade: Pfade,
  mc: string,
  id: string,
  titel: string,
  signal?: AbortSignal,
  schonDa: Set<string> = new Set()
): Promise<string[]> {
  if (!/^[\w-]{1,64}$/.test(id) || id === FABRIC_API_ID || schonDa.has(id) || schonDa.size > 12) {
    return []
  }
  schonDa.add(id)
  const ordner = join(pfade.instanz, 'mods')
  await mkdir(ordner, { recursive: true })
  const v = await neuesteVersion(mc, id, signal)
  if (!v) {
    throw new Error(`„${titel}“ gibt es nicht für Fabric und Minecraft ${mc}.`)
  }
  const f = v.files.find((x) => x.primary) ?? v.files[0]
  if (!f || !/^[^/\\]+\.jar$/.test(f.filename)) {
    throw new Error(`„${titel}“ hat keine passende Datei.`)
  }
  await ladeDateien([{ url: f.url, ziel: join(ordner, f.filename), sha1: f.hashes.sha1, groesse: f.size, genauPruefen: true }], undefined, signal)

  const liste = await listeLesen(ordner)
  // Alte Version desselben Mods entfernen
  for (const [datei, e] of Object.entries(liste)) {
    if (e.id === id && datei !== f.filename) {
      await unlink(join(ordner, datei)).catch(() => undefined)
      await unlink(join(ordner, `${datei}.aus`)).catch(() => undefined)
      delete liste[datei]
    }
  }
  liste[f.filename] = { id, titel, version: v.version_number }
  await writeFile(join(ordner, LISTE), JSON.stringify(liste, null, 2))

  const fertig = [titel]
  // Was der Mod unbedingt braucht, auch holen
  for (const d of v.dependencies) {
    if (d.dependency_type === 'required' && d.project_id && !Object.values(liste).some((e) => e.id === d.project_id)) {
      const name = await holeJson<{ title: string }>(`${MODRINTH}/project/${d.project_id}`, signal)
        .then((p) => p.title)
        .catch(() => d.project_id as string)
      fertig.push(...(await installieren(pfade, mc, d.project_id, name, signal, schonDa)))
    }
  }
  return fertig
}

/** Löscht einen Mod aus dem mods-Ordner (nur eigene, nicht die vom Launcher). */
export async function loeschen(pfade: Pfade, datei: string): Promise<void> {
  const ordner = join(pfade.instanz, 'mods')
  if (datei.includes('/') || datei.includes('\\') || datei.startsWith('.') || !/\.jar(\.aus)?$/.test(datei)) {
    throw new Error('Ungültiger Dateiname')
  }
  await unlink(join(ordner, datei))
  const liste = await listeLesen(ordner)
  delete liste[datei.replace(/\.aus$/, '')]
  await writeFile(join(ordner, LISTE), JSON.stringify(liste, null, 2))
}
