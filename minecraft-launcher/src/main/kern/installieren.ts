import type { Pfade } from './pfade'
import { ladeDateien } from './netz'
import { assetDateien, bibliotheken, clientDatei, logDatei, versionLaden, type VersionsDatei } from './mojang'
import { fabricProfil, neuesterLoader } from './fabric'
import { javaBereitstellen } from './java'
import { modsBereitstellen, type ModInfo } from './mods'

export interface Status {
  schritt: string
  fertig: number
  gesamt: number
}

export interface Bereit {
  vanilla: VersionsDatei
  fabric: VersionsDatei
  klassenpfad: string[]
  java: string
  mods: ModInfo[]
}

/**
 * Lädt alles, was zum Spielen fehlt: Minecraft, Fabric, Java, Bibliotheken, Spieldaten, Mods.
 * Was schon da ist, wird nur geprüft. Danach kann {@link spielStarten} loslegen.
 */
export async function vorbereiten(o: {
  pfade: Pfade
  mc: string
  loader?: string
  eigeneMods: string
  melden: (s: Status) => void
  signal?: AbortSignal
}): Promise<Bereit> {
  const { pfade, mc, melden, signal } = o
  melden({ schritt: 'Versionen prüfen', fertig: 0, gesamt: 1 })
  const vanilla = await versionLaden(pfade, mc, signal)
  let loader = o.loader
  if (!loader) {
    try {
      loader = await neuesterLoader(mc, signal)
    } catch (fehler) {
      throw new Error(`Fabric-Loader nicht gefunden: ${(fehler as Error).message}`)
    }
  }
  const fabric = await fabricProfil(pfade, mc, loader, signal)

  const komponente = vanilla.javaVersion?.component ?? 'java-runtime-delta'
  const java = await javaBereitstellen(pfade, komponente, (f, g) => melden({ schritt: 'Java laden', fertig: f, gesamt: g }), signal)

  const { dateien, klassenpfad } = bibliotheken(pfade, fabric, vanilla)
  dateien.push(clientDatei(pfade, vanilla))
  const log = logDatei(pfade, vanilla)
  if (log) {
    dateien.push(log)
  }
  await ladeDateien(dateien, (f, g) => melden({ schritt: 'Minecraft und Bibliotheken', fertig: f, gesamt: g }), signal)

  const assets = await assetDateien(pfade, vanilla, signal)
  await ladeDateien(assets, (f, g) => melden({ schritt: 'Spieldaten (Töne, Texturen)', fertig: f, gesamt: g }), signal, 32)

  melden({ schritt: 'Mods', fertig: 0, gesamt: 1 })
  const mods = await modsBereitstellen(pfade, mc, o.eigeneMods, signal)
  melden({ schritt: 'Fertig', fertig: 1, gesamt: 1 })
  return { vanilla, fabric, klassenpfad, java, mods }
}
