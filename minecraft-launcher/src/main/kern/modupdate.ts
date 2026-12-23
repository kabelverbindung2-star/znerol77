import { createHash } from 'crypto'
import { mkdir, readdir, readFile, rename, unlink, writeFile } from 'fs/promises'
import { join } from 'path'
import { USER_AGENT } from './netz'

/** Feste Release mit der Mod einzeln. So muss für eine neue Mod nicht der ganze Launcher (80 MB) geladen werden. */
export const MOD_URL = 'https://github.com/kabelverbindung2-star/znerol77/releases/download/saskia-client'
const JAR = /^survival-helfer-(\d+)\.(\d+)\.(\d+)\.jar$/

interface ModInfo {
  datei: string
  mc: string
  sha256: string
}

/** Vergleicht zwei Dateinamen nach Version: > 0 = a ist neuer. */
export function neuer(a: string, b: string): number {
  const [x, y] = [JAR.exec(a), JAR.exec(b)]
  if (!x || !y) {
    return (x ? 1 : 0) - (y ? 1 : 0)
  }
  for (let i = 1; i <= 3; i++) {
    if (x[i] !== y[i]) {
      return Number(x[i]) - Number(y[i])
    }
  }
  return 0
}

async function jarIn(ordner: string): Promise<string | null> {
  try {
    return (await readdir(ordner)).filter((d) => JAR.test(d)).sort(neuer).pop() ?? null
  } catch {
    return null
  }
}

/** Der Ordner mit der neueren Mod: die mitgelieferte oder die nachgeladene. */
export async function besterModOrdner(eigene: string, geladen: string): Promise<string> {
  const [a, b] = [await jarIn(eigene), await jarIn(geladen)]
  return b && (!a || neuer(b, a) > 0) ? geladen : eigene
}

/**
 * Lädt nur die Mod (etwa 1 MB), wenn es eine neuere für diese Minecraft-Version gibt. Passt die Prüfsumme nicht oder
 * gibt es kein Internet, bleibt alles, wie es ist (mit `streng` kommt der Fehler heraus). Gibt den Ordner zurück, aus dem
 * die Mod genommen werden soll.
 */
export async function modAktualisieren(eigene: string, geladen: string, mc: string, basis = MOD_URL, streng = false): Promise<string> {
  try {
    const holen = async (datei: string, ms: number): Promise<Response> => {
      const a = await fetch(`${basis}/${datei}`, { headers: { 'User-Agent': USER_AGENT }, signal: AbortSignal.timeout(ms) })
      if (!a.ok) {
        throw new Error(`${datei}: ${a.status}`)
      }
      return a
    }
    const info = (await (await holen('mod.json', 6000)).json()) as ModInfo
    const da = await jarIn(await besterModOrdner(eigene, geladen))
    if (info.mc === mc && JAR.test(info.datei) && (!da || neuer(info.datei, da) > 0)) {
      const daten = Buffer.from(await (await holen(info.datei, 60000)).arrayBuffer())
      if (createHash('sha256').update(daten).digest('hex') !== info.sha256) {
        throw new Error('Prüfsumme der Mod falsch')
      }
      await mkdir(geladen, { recursive: true })
      await writeFile(join(geladen, 'neu.tmp'), daten)
      await rename(join(geladen, 'neu.tmp'), join(geladen, info.datei))
      for (const d of await readdir(geladen)) {
        if (d.endsWith('.jar') && d !== info.datei) {
          await unlink(join(geladen, d)).catch(() => undefined)
        }
      }
    }
  } catch (e) {
    console.error('Mod-Update:', (e as Error).message)
    if (streng) {
      throw e
    }
  }
  return besterModOrdner(eigene, geladen)
}
