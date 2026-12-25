// Nur auf einem Mac: Startet die fertige App, gibt ihr ein „neueres“ Update und prüft, ob sie sich austauscht und neu startet.
// Aufruf: npx tsx test/mac-update-test.ts <App> <Testordner>
import { execFileSync, spawn } from 'node:child_process'
import { createHash } from 'node:crypto'
import { mkdirSync, readFileSync, rmSync } from 'node:fs'
import { createServer } from 'node:http'
import type { AddressInfo } from 'node:net'
import { homedir } from 'node:os'
import { basename, join } from 'node:path'
import { appVersion, austauschbar, macLaden, macSuchen, macTauschen } from '../src/main/kern/macupdate'

const [, , quelle, ordner] = process.argv
const NEU = '9.9.9'
const lauf = (p: string, ...a: string[]): string => execFileSync(p, a, { encoding: 'utf8' })
const warte = (ms: number): Promise<void> => new Promise((r) => setTimeout(r, ms))
const pids = (app: string): string[] => {
  try {
    return lauf('/usr/bin/pgrep', '-f', `${app}/Contents/MacOS/`).trim().split('\n')
  } catch {
    return []
  }
}

rmSync(ordner, { recursive: true, force: true })
mkdirSync(join(ordner, 'neu'), { recursive: true })
// Aus dem Ordner „Programme“, sonst fragt der Launcher zuerst, ob er dorthin soll, und bleibt bei dieser Frage stehen
const programme = join(homedir(), 'Applications')
mkdirSync(programme, { recursive: true })
const alt = join(programme, basename(quelle))
rmSync(alt, { recursive: true, force: true })
const neu = join(ordner, 'neu', basename(quelle))
lauf('/usr/bin/ditto', quelle, alt)
lauf('/usr/bin/ditto', quelle, neu)
lauf('/usr/bin/plutil', '-replace', 'CFBundleShortVersionString', '-string', NEU, join(neu, 'Contents', 'Info.plist'))
lauf('/usr/bin/codesign', '--force', '--deep', '--sign', '-', neu)
const datei = `SO4-Launcher-Mac-${NEU}.zip`
lauf('/usr/bin/ditto', '-c', '-k', '--sequesterRsrc', '--keepParent', neu, join(ordner, datei))
const zip = readFileSync(join(ordner, datei))
let sha256 = '0'.repeat(64)
const server = createServer((q, a) => a.end(q.url === '/mac.json' ? JSON.stringify({ version: NEU, datei, sha256 }) : zip)).listen(0, '127.0.0.1')
await new Promise((r) => server.once('listening', r))
const basis = `http://127.0.0.1:${(server.address() as AddressInfo).port}`

const vorher = await appVersion(alt)
const lade = join(ordner, 'laden')
const kaputt = await macSuchen(basis, vorher)
if (!kaputt) throw new Error('Update nicht gefunden')
const fehler = await macLaden(basis, kaputt, lade).then(() => '', (e: Error) => e.message)
if (!/Prüfsumme/.test(fehler)) throw new Error(`Falsche Prüfsumme wurde nicht erkannt: ${fehler}`)
sha256 = createHash('sha256').update(zip).digest('hex')
const info = await macSuchen(basis, vorher)
if (!info || !(await austauschbar(alt))) throw new Error('nicht austauschbar')
const geladen = await macLaden(basis, info, lade)

const programm = lauf('/usr/bin/plutil', '-extract', 'CFBundleExecutable', 'raw', join(alt, 'Contents', 'Info.plist')).trim()
const kind = spawn(join(alt, 'Contents', 'MacOS', programm), [], { stdio: 'inherit' })
await warte(8000)
if (kind.exitCode !== null) throw new Error('Der Launcher ist gleich wieder zugegangen')
macTauschen(geladen, alt, true, kind.pid)
await warte(1500)
if ((await appVersion(alt)) !== vorher) throw new Error('Ausgetauscht, obwohl der Launcher noch läuft')
kind.kill()
for (let i = 0; i < 40 && kind.exitCode === null && kind.signalCode === null; i++) await warte(500)
console.log(`beendet: Code ${kind.exitCode}, Signal ${kind.signalCode}`)
if (kind.exitCode === null && kind.signalCode === null) {
  kind.kill('SIGKILL')
  throw new Error('Der Launcher ließ sich nicht beenden')
}
for (let i = 0; i < 120 && ((await appVersion(alt).catch(() => '')) !== NEU || pids(alt).length === 0); i++) await warte(500)
await warte(4000)
const jetzt = await appVersion(alt)
const laeuft = pids(alt)
console.log(`vorher ${vorher}, jetzt ${jetzt}, läuft neu: ${laeuft.length > 0}`)
if (jetzt === NEU) lauf('/usr/bin/codesign', '--verify', '--deep', '--strict', alt)
for (const p of laeuft) try { process.kill(Number(p)) } catch { /* schon zu */ }
server.close()
process.exit(jetzt === NEU && laeuft.length > 0 ? 0 : 1)
