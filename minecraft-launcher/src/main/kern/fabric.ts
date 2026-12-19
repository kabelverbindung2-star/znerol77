import { join } from 'path'
import type { Pfade } from './pfade'
import { holeJson, holeJsonGespeichert } from './netz'
import type { VersionsDatei } from './mojang'

const META = 'https://meta.fabricmc.net/v2'

/** Die neueste stabile Fabric-Loader-Version für eine Minecraft-Version. */
export async function neuesterLoader(mc: string, signal?: AbortSignal): Promise<string> {
  const liste = await holeJson<{ loader: { version: string; stable: boolean } }[]>(
    `${META}/versions/loader/${encodeURIComponent(mc)}`,
    signal
  )
  const stabil = liste.find((e) => e.loader.stable) ?? liste[0]
  if (!stabil) {
    throw new Error(`Fabric gibt es noch nicht für Minecraft ${mc}`)
  }
  return stabil.loader.version
}

export function fabricId(mc: string, loader: string): string {
  return `fabric-loader-${loader}-${mc}`
}

/** Das Fabric-Profil (Bibliotheken, Hauptklasse) – wird auch für den offiziellen Launcher benutzt. */
export async function fabricProfil(pfade: Pfade, mc: string, loader: string, signal?: AbortSignal): Promise<VersionsDatei> {
  const id = fabricId(mc, loader)
  return holeJsonGespeichert<VersionsDatei>(
    `${META}/versions/loader/${encodeURIComponent(mc)}/${encodeURIComponent(loader)}/profile/json`,
    join(pfade.versionen, id, `${id}.json`),
    undefined,
    signal
  )
}
