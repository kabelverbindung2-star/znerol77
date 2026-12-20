import { createHash } from 'crypto'
import { mkdir, readFile, rename, stat, writeFile } from 'fs/promises'
import { dirname } from 'path'

export const LAUNCHER_NAME = 'survival-helfer-launcher'
export const LAUNCHER_VERSION = '0.2.0'
/** Ohne Kontaktdaten: nur der Name des Programms. */
export const USER_AGENT = `${LAUNCHER_NAME}/${LAUNCHER_VERSION}`

/** Eine Datei, die heruntergeladen werden soll. */
export interface Datei {
  url: string
  ziel: string
  sha1?: string
  groesse?: number
  /** Bei vorhandenen Dateien auch die Prüfsumme nachrechnen (nicht nur die Größe). */
  genauPruefen?: boolean
}

export class AbbruchFehler extends Error {
  constructor() {
    super('Abgebrochen')
  }
}

export function sha1(daten: Uint8Array): string {
  return createHash('sha1').update(daten).digest('hex')
}

async function holen(url: string, signal?: AbortSignal): Promise<Response> {
  const antwort = await fetch(url, { headers: { 'User-Agent': USER_AGENT }, signal })
  if (!antwort.ok) {
    throw new Error(`${url} antwortet mit ${antwort.status}`)
  }
  return antwort
}

export async function holeJson<T>(url: string, signal?: AbortSignal): Promise<T> {
  return (await (await holen(url, signal)).json()) as T
}

/**
 * Holt JSON aus dem Netz und legt es als Datei ab. Ohne Internet wird die
 * zuletzt gespeicherte Datei benutzt, damit man auch offline spielen kann.
 */
export async function holeJsonGespeichert<T>(url: string, datei: string, sha?: string, signal?: AbortSignal): Promise<T> {
  if (sha) {
    // Mit Prüfsumme: eine passende Datei ändert sich nie, also gar nicht erst laden.
    try {
      const vorhanden = await readFile(datei)
      if (sha1(vorhanden) === sha) {
        return JSON.parse(vorhanden.toString('utf8')) as T
      }
    } catch {
      // noch nicht da
    }
  }
  try {
    const text = await (await holen(url, signal)).text()
    if (sha && sha1(Buffer.from(text, 'utf8')) !== sha) {
      throw new Error(`Prüfsumme falsch: ${url}`)
    }
    await mkdir(dirname(datei), { recursive: true })
    await writeFile(datei, text)
    return JSON.parse(text) as T
  } catch (fehler) {
    if (signal?.aborted) {
      throw new AbbruchFehler()
    }
    try {
      return JSON.parse(await readFile(datei, 'utf8')) as T
    } catch {
      throw fehler
    }
  }
}

async function brauchtDownload(d: Datei): Promise<boolean> {
  try {
    const info = await stat(d.ziel)
    if (d.groesse !== undefined && info.size !== d.groesse) {
      return true
    }
    if (d.genauPruefen && d.sha1) {
      return sha1(await readFile(d.ziel)) !== d.sha1
    }
    return false
  } catch {
    return true
  }
}

async function eineLaden(d: Datei, signal?: AbortSignal): Promise<void> {
  let letzterFehler: unknown
  for (let versuch = 0; versuch < 3; versuch++) {
    if (signal?.aborted) {
      throw new AbbruchFehler()
    }
    try {
      const daten = new Uint8Array(await (await holen(d.url, signal)).arrayBuffer())
      if (d.sha1 && sha1(daten) !== d.sha1) {
        throw new Error(`Prüfsumme falsch: ${d.url}`)
      }
      await mkdir(dirname(d.ziel), { recursive: true })
      const tmp = `${d.ziel}.${process.pid}.tmp`
      await writeFile(tmp, daten)
      await rename(tmp, d.ziel)
      return
    } catch (fehler) {
      if (signal?.aborted) {
        throw new AbbruchFehler()
      }
      letzterFehler = fehler
      await new Promise((r) => setTimeout(r, 500 * (versuch + 1)))
    }
  }
  throw letzterFehler
}

/**
 * Lädt alle fehlenden Dateien, mehrere gleichzeitig.
 * {@code fortschritt} bekommt die Anzahl fertiger Dateien und die Gesamtzahl.
 */
export async function ladeDateien(
  dateien: Datei[],
  fortschritt?: (fertig: number, gesamt: number) => void,
  signal?: AbortSignal,
  parallel = 16
): Promise<number> {
  const fehlend: Datei[] = []
  for (const d of dateien) {
    if (await brauchtDownload(d)) {
      fehlend.push(d)
    }
  }
  let fertig = dateien.length - fehlend.length
  fortschritt?.(fertig, dateien.length)
  let index = 0
  const arbeiter = async (): Promise<void> => {
    while (index < fehlend.length) {
      const d = fehlend[index++]
      await eineLaden(d, signal)
      fertig++
      fortschritt?.(fertig, dateien.length)
    }
  }
  await Promise.all(Array.from({ length: Math.min(parallel, fehlend.length) }, arbeiter))
  return fehlend.length
}
