import { join } from 'path'
import type { Pfade } from './pfade'
import { mavenPfad } from './pfade'
import { holeJsonGespeichert, type Datei } from './netz'
import { erlaubt, type Regel } from './regeln'

export const MANIFEST_URL = 'https://piston-meta.mojang.com/mc/game/version_manifest_v2.json'
const ASSET_URL = 'https://resources.download.minecraft.net'

export type Argument = string | { rules?: Regel[]; value: string | string[] }

export interface Bibliothek {
  name: string
  rules?: Regel[]
  /** Mojang-Bibliotheken */
  downloads?: { artifact?: { path: string; url: string; sha1: string; size: number } }
  /** Fabric-Bibliotheken: Maven-Adresse statt fertigem Link */
  url?: string
  sha1?: string
  size?: number
}

/** Eine Versionsdatei (von Mojang oder Fabric). */
export interface VersionsDatei {
  id: string
  type?: string
  inheritsFrom?: string
  mainClass: string
  arguments?: { game?: Argument[]; jvm?: Argument[]; 'default-user-jvm'?: Argument[] }
  libraries: Bibliothek[]
  assetIndex?: { id: string; sha1: string; size: number; url: string }
  downloads?: { client: { sha1: string; size: number; url: string } }
  javaVersion?: { component: string; majorVersion: number }
  logging?: { client?: { argument: string; file: { id: string; sha1: string; size: number; url: string } } }
}

interface Manifest {
  latest: { release: string; snapshot: string }
  versions: { id: string; type: string; url: string; sha1: string; releaseTime: string }[]
}

export async function manifestLaden(pfade: Pfade, signal?: AbortSignal): Promise<Manifest> {
  return holeJsonGespeichert<Manifest>(MANIFEST_URL, join(pfade.versionen, 'version_manifest_v2.json'), undefined, signal)
}

export async function versionLaden(pfade: Pfade, id: string, signal?: AbortSignal): Promise<VersionsDatei> {
  const manifest = await manifestLaden(pfade, signal)
  const eintrag = manifest.versions.find((v) => v.id === id)
  const datei = join(pfade.versionen, id, `${id}.json`)
  if (!eintrag) {
    throw new Error(`Minecraft ${id} gibt es nicht`)
  }
  return holeJsonGespeichert<VersionsDatei>(eintrag.url, datei, eintrag.sha1, signal)
}

export function clientJar(pfade: Pfade, version: VersionsDatei): string {
  return join(pfade.versionen, version.id, `${version.id}.jar`)
}

/** Schlüssel ohne Version, damit Fabric eine gleiche Bibliothek von Mojang ersetzen kann. */
function bibliothekSchluessel(name: string): string {
  const teile = name.split('@')[0].split(':')
  return [teile[0], teile[1], teile[3] ?? ''].join(':')
}

/**
 * Alle Bibliotheken, die auf diesem Rechner gebraucht werden: zuerst die von Fabric,
 * dann die von Mojang. Gleiche Bibliotheken kommen nur einmal vor.
 */
export function bibliotheken(pfade: Pfade, ...versionen: VersionsDatei[]): { dateien: Datei[]; klassenpfad: string[] } {
  const gesehen = new Set<string>()
  const dateien: Datei[] = []
  const klassenpfad: string[] = []
  for (const version of versionen) {
    for (const b of version.libraries) {
      if (!erlaubt(b.rules)) {
        continue
      }
      const schluessel = bibliothekSchluessel(b.name)
      if (gesehen.has(schluessel)) {
        continue
      }
      gesehen.add(schluessel)
      let datei: Datei
      if (b.downloads?.artifact) {
        const a = b.downloads.artifact
        datei = { url: a.url, ziel: join(pfade.bibliotheken, a.path), sha1: a.sha1, groesse: a.size, genauPruefen: true }
      } else if (b.url) {
        const pfad = mavenPfad(b.name)
        const basis = b.url.endsWith('/') ? b.url : `${b.url}/`
        datei = { url: basis + pfad, ziel: join(pfade.bibliotheken, pfad), sha1: b.sha1, groesse: b.size, genauPruefen: !!b.sha1 }
      } else {
        // Alte Versionen mit "natives"-Einträgen werden nicht unterstützt (ab 26.x nicht mehr nötig).
        continue
      }
      dateien.push(datei)
      klassenpfad.push(datei.ziel)
    }
  }
  return { dateien, klassenpfad }
}

export function clientDatei(pfade: Pfade, version: VersionsDatei): Datei {
  if (!version.downloads) {
    throw new Error(`Version ${version.id} hat keinen Client-Download`)
  }
  const c = version.downloads.client
  return { url: c.url, ziel: clientJar(pfade, version), sha1: c.sha1, groesse: c.size, genauPruefen: true }
}

export function logDatei(pfade: Pfade, version: VersionsDatei): Datei | null {
  const f = version.logging?.client?.file
  if (!f) {
    return null
  }
  return { url: f.url, ziel: join(pfade.assets, 'log_configs', f.id), sha1: f.sha1, groesse: f.size, genauPruefen: true }
}

/** Alle Spieldaten (Töne, Sprachen, Texturen …), die Minecraft beim Start erwartet. */
export async function assetDateien(pfade: Pfade, version: VersionsDatei, signal?: AbortSignal): Promise<Datei[]> {
  if (!version.assetIndex) {
    throw new Error(`Version ${version.id} hat keinen Asset-Index`)
  }
  const index = await holeJsonGespeichert<{ objects: Record<string, { hash: string; size: number }> }>(
    version.assetIndex.url,
    join(pfade.assets, 'indexes', `${version.assetIndex.id}.json`),
    version.assetIndex.sha1,
    signal
  )
  const gesehen = new Set<string>()
  const dateien: Datei[] = []
  for (const { hash, size } of Object.values(index.objects)) {
    if (gesehen.has(hash)) {
      continue
    }
    gesehen.add(hash)
    const teil = `${hash.slice(0, 2)}/${hash}`
    dateien.push({ url: `${ASSET_URL}/${teil}`, ziel: join(pfade.assets, 'objects', teil), sha1: hash, groesse: size })
  }
  return dateien
}
