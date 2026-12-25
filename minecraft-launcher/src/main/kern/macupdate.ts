import { spawn, execFile } from 'child_process'
import { createHash } from 'crypto'
import { access, constants, mkdir, readdir, readFile, rm, writeFile } from 'fs/promises'
import { dirname, join } from 'path'
import { promisify } from 'util'
import { USER_AGENT } from './netz'

const starten = promisify(execFile)

/**
 * Updates auf dem Mac. Apples eigener Weg (Squirrel) verlangt ein bezahltes Entwicklerkonto. Darum lädt der Launcher die
 * neue Version selbst als ZIP von derselben festen GitHub-Release, prüft die Prüfsumme und tauscht die App beim Beenden aus.
 */
export interface MacInfo {
  version: string
  datei: string
  sha256: string
}

const VERSION = /^\d+\.\d+\.\d+$/
const DATEI = /^SO4-Launcher-Mac-\d+\.\d+\.\d+\.zip$/

/** > 0 = a ist neuer als b. */
export function versionNeuer(a: string, b: string): number {
  const [x, y] = [a.split('.').map(Number), b.split('.').map(Number)]
  for (let i = 0; i < 3; i++) {
    if ((x[i] || 0) !== (y[i] || 0)) {
      return (x[i] || 0) - (y[i] || 0)
    }
  }
  return 0
}

/** Der App-Ordner (…/SO4-Launcher.app) aus dem Pfad des laufenden Programms. */
export function appOrdner(programm: string): string | null {
  const treffer = /^(.*?\.app)\/Contents\/MacOS\//.exec(programm)
  return treffer ? treffer[1] : null
}

/** Kann die App sich hier selbst austauschen? Nicht direkt aus dem Download oder von einem Abbild. */
export async function austauschbar(app: string): Promise<boolean> {
  if (app.includes('/AppTranslocation/') || app.startsWith('/Volumes/')) {
    return false
  }
  try {
    await access(dirname(app), constants.W_OK)
    await access(app, constants.W_OK)
    return true
  } catch {
    return false
  }
}

async function holen(url: string, ms: number): Promise<Response> {
  const a = await fetch(url, { headers: { 'User-Agent': USER_AGENT }, signal: AbortSignal.timeout(ms) })
  if (!a.ok) {
    throw new Error(`${url.split('/').pop()}: ${a.status}`)
  }
  return a
}

/** Gibt es eine neuere Version? */
export async function macSuchen(basis: string, jetzt: string): Promise<MacInfo | null> {
  const info = (await (await holen(`${basis}/mac.json`, 10000)).json()) as MacInfo
  if (!VERSION.test(info.version) || !DATEI.test(info.datei) || !/^[0-9a-f]{64}$/.test(info.sha256)) {
    throw new Error('Die Update-Angaben sind kaputt.')
  }
  return versionNeuer(info.version, jetzt) > 0 ? info : null
}

/** Version einer App aus ihrer Info.plist. */
export async function appVersion(app: string): Promise<string> {
  const { stdout } = await starten('/usr/bin/plutil', ['-extract', 'CFBundleShortVersionString', 'raw', join(app, 'Contents', 'Info.plist')])
  return stdout.trim()
}

/** Lädt die neue Version, prüft sie und packt sie aus. Gibt den Pfad der neuen App zurück. */
export async function macLaden(basis: string, info: MacInfo, ordner: string): Promise<string> {
  const ziel = join(ordner, info.version)
  const vorhanden = await fertigeApp(ziel, info)
  if (vorhanden) {
    return vorhanden
  }
  await rm(ordner, { recursive: true, force: true })
  await mkdir(ziel, { recursive: true })
  const daten = Buffer.from(await (await holen(`${basis}/${info.datei}`, 30 * 60 * 1000)).arrayBuffer())
  if (createHash('sha256').update(daten).digest('hex') !== info.sha256) {
    throw new Error('Prüfsumme des Launchers falsch')
  }
  const zip = join(ordner, info.datei)
  await writeFile(zip, daten)
  await starten('/usr/bin/ditto', ['-x', '-k', zip, ziel])
  await rm(zip, { force: true })
  await writeFile(join(ziel, '.fertig'), info.sha256)
  const app = await fertigeApp(ziel, info)
  if (!app) {
    throw new Error('Im Update steckt keine passende App.')
  }
  return app
}

async function fertigeApp(ziel: string, info: MacInfo): Promise<string | null> {
  try {
    if ((await readFile(join(ziel, '.fertig'), 'utf8')) !== info.sha256) {
      return null
    }
    const name = (await readdir(ziel)).find((d) => d.endsWith('.app'))
    return name && (await appVersion(join(ziel, name))) === info.version ? join(ziel, name) : null
  } catch {
    return null
  }
}

/**
 * Wartet, bis der Launcher zu ist, und tauscht dann die App aus. Klappt das nicht, kommt die alte zurück.
 * $1 = Prozessnummer, $2 = neue App, $3 = alte App, $4 = danach öffnen (1/0)
 */
export const TAUSCH = `
i=0
while kill -0 "$1" 2>/dev/null; do
  i=$((i+1)); [ $i -gt 600 ] && exit 1
  sleep 0.2
done
alt="$3.alt"
rm -rf "$alt"
mv "$3" "$alt" || exit 1
if /usr/bin/ditto "$2" "$3"; then
  rm -rf "$alt" "$2"
else
  rm -rf "$3"; mv "$alt" "$3"
fi
[ "$4" = 1 ] && /usr/bin/open "$3"
exit 0
`

/** Startet den Austausch im Hintergrund. Danach muss sich der Launcher beenden. */
export function macTauschen(neu: string, alt: string, oeffnen: boolean, pid = process.pid): void {
  spawn('/bin/sh', ['-c', TAUSCH, 'tausch', String(pid), neu, alt, oeffnen ? '1' : '0'], { detached: true, stdio: 'ignore' }).unref()
}
