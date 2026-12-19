import { chmod, mkdir, readFile, stat, symlink, unlink, writeFile } from 'fs/promises'
import { dirname, join } from 'path'
import type { Pfade } from './pfade'
import { holeJson, holeJsonGespeichert, ladeDateien, type Datei } from './netz'

/** Liste der Java-Versionen, die auch der offizielle Launcher benutzt. */
const JAVA_LISTE =
  'https://launchermeta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json'

function plattform(): string {
  const { platform, arch } = process
  if (platform === 'win32') {
    return arch === 'arm64' ? 'windows-arm64' : arch === 'ia32' ? 'windows-x86' : 'windows-x64'
  }
  if (platform === 'darwin') {
    return arch === 'arm64' ? 'mac-os-arm64' : 'mac-os'
  }
  return arch === 'ia32' ? 'linux-i386' : 'linux'
}

interface JavaEintrag {
  manifest: { sha1: string; size: number; url: string }
  version: { name: string }
}

interface JavaDateien {
  files: Record<
    string,
    {
      type: 'file' | 'directory' | 'link'
      executable?: boolean
      target?: string
      downloads?: { raw: { sha1: string; size: number; url: string } }
    }
  >
}

function javaProgramm(ordner: string): string {
  if (process.platform === 'win32') {
    // javaw: ohne schwarzes Konsolenfenster
    return join(ordner, 'bin', 'javaw.exe')
  }
  if (process.platform === 'darwin') {
    return join(ordner, 'jre.bundle', 'Contents', 'Home', 'bin', 'java')
  }
  return join(ordner, 'bin', 'java')
}

/**
 * Lädt die Java-Version, die Minecraft verlangt (z. B. "java-runtime-epsilon" = Java 25),
 * direkt von Mojang. Gibt den Pfad zum Java-Programm zurück.
 */
export async function javaBereitstellen(
  pfade: Pfade,
  komponente: string,
  fortschritt?: (fertig: number, gesamt: number) => void,
  signal?: AbortSignal
): Promise<string> {
  const ordner = join(pfade.runtime, komponente, plattform())
  const merker = join(ordner, '.version')
  const programm = javaProgramm(ordner)

  let liste: Record<string, Record<string, JavaEintrag[]>> | null = null
  try {
    liste = await holeJson(JAVA_LISTE, signal)
  } catch (fehler) {
    // Ohne Internet: vorhandenes Java benutzen
    try {
      await stat(programm)
      return programm
    } catch {
      throw fehler
    }
  }
  const eintrag = liste?.[plattform()]?.[komponente]?.[0]
  if (!eintrag) {
    throw new Error(`Mojang hat ${komponente} nicht für ${plattform()}`)
  }
  try {
    if ((await readFile(merker, 'utf8')) === eintrag.version.name) {
      await stat(programm)
      return programm
    }
  } catch {
    // muss geladen werden
  }

  const inhalt = await holeJsonGespeichert<JavaDateien>(
    eintrag.manifest.url,
    join(pfade.runtime, `${komponente}-${plattform()}.json`),
    eintrag.manifest.sha1,
    signal
  )
  const dateien: Datei[] = []
  const ausfuehrbar: string[] = []
  const links: [string, string][] = []
  for (const [pfad, f] of Object.entries(inhalt.files)) {
    const ziel = join(ordner, pfad)
    if (f.type === 'directory') {
      await mkdir(ziel, { recursive: true })
    } else if (f.type === 'file' && f.downloads) {
      const raw = f.downloads.raw
      dateien.push({ url: raw.url, ziel, sha1: raw.sha1, groesse: raw.size, genauPruefen: true })
      if (f.executable) {
        ausfuehrbar.push(ziel)
      }
    } else if (f.type === 'link' && f.target) {
      links.push([ziel, f.target])
    }
  }
  await ladeDateien(dateien, fortschritt, signal, 8)
  if (process.platform !== 'win32') {
    for (const datei of ausfuehrbar) {
      await chmod(datei, 0o755)
    }
    for (const [ziel, wohin] of links) {
      await mkdir(dirname(ziel), { recursive: true })
      await unlink(ziel).catch(() => undefined)
      await symlink(wohin, ziel)
    }
  }
  await writeFile(merker, eintrag.version.name)
  return programm
}
