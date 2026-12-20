import { cp, mkdir, readdir, readFile, stat } from 'fs/promises'
import { join } from 'path'

export interface WeltInfo {
  name: string
  /** Bild der Welt als data:-Adresse (oder leer) */
  bild: string
  /** Zuletzt gespielt (ms seit 1970) */
  zuletzt: number
  /** Größe in Bytes */
  groesse: number
}

async function ordnerGroesse(ordner: string, tiefe = 0): Promise<number> {
  if (tiefe > 6) {
    return 0
  }
  let summe = 0
  try {
    for (const e of await readdir(ordner, { withFileTypes: true })) {
      const pfad = join(ordner, e.name)
      if (e.isDirectory()) {
        summe += await ordnerGroesse(pfad, tiefe + 1)
      } else if (e.isFile()) {
        summe += (await stat(pfad)).size
      }
    }
  } catch {
    // nicht lesbar: auslassen
  }
  return summe
}

/** Name, Bild, zuletzt gespielt und Größe für jede Welt im saves-Ordner. Neueste zuerst. */
export async function weltInfos(saves: string): Promise<WeltInfo[]> {
  let namen: string[] = []
  try {
    namen = (await readdir(saves, { withFileTypes: true })).filter((e) => e.isDirectory()).map((e) => e.name)
  } catch {
    return []
  }
  const infos = await Promise.all(
    namen.map(async (name) => {
      const ordner = join(saves, name)
      let zuletzt = 0
      try {
        zuletzt = (await stat(join(ordner, 'level.dat'))).mtimeMs
      } catch {
        zuletzt = (await stat(ordner)).mtimeMs
      }
      let bild = ''
      try {
        const png = await readFile(join(ordner, 'icon.png'))
        if (png.length < 200_000) {
          bild = `data:image/png;base64,${png.toString('base64')}`
        }
      } catch {
        // kein Bild
      }
      return { name, bild, zuletzt, groesse: await ordnerGroesse(ordner) }
    })
  )
  return infos.sort((a, b) => b.zuletzt - a.zuletzt)
}

/** Sichere Namen: kein Pfad, nichts Verstecktes. */
export function nameOk(name: unknown): name is string {
  return typeof name === 'string' && name.length > 0 && !name.includes('/') && !name.includes('\\') && !name.startsWith('.')
}

/** Kopiert eine Welt nach sicherungen/<Name> <Datum Uhrzeit>. Gibt den Namen der Sicherung zurück. */
export async function sichern(saves: string, sicherungen: string, name: string, jetzt = new Date()): Promise<string> {
  const z = (n: number): string => String(n).padStart(2, '0')
  const stempel = `${jetzt.getFullYear()}-${z(jetzt.getMonth() + 1)}-${z(jetzt.getDate())} ${z(jetzt.getHours())}-${z(jetzt.getMinutes())}`
  const ziel = `${name} ${stempel}`
  await mkdir(sicherungen, { recursive: true })
  await cp(join(saves, name), join(sicherungen, ziel), {
    recursive: true,
    errorOnExist: true,
    force: false,
    filter: (quelle) => !quelle.endsWith('session.lock')
  })
  return ziel
}
