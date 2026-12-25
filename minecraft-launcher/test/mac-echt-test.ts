// Nur auf einem Mac: Eine alte Version des Launchers liegt in „Programme“, startet und holt sich die veröffentlichte Version selbst.
// Aufruf: npx tsx test/mac-echt-test.ts <alte App> <erwartete Version>
import { execFileSync, spawn } from 'node:child_process'
import { existsSync, mkdirSync, rmSync } from 'node:fs'
import { homedir } from 'node:os'
import { basename, join } from 'node:path'
import { appVersion } from '../src/main/kern/macupdate'

const [, , quelle, erwartet] = process.argv
const warte = (ms: number): Promise<void> => new Promise((r) => setTimeout(r, ms))
const programme = join(homedir(), 'Applications')
const app = join(programme, basename(quelle))
const programm = join(app, 'Contents', 'MacOS', 'SO4-Launcher')
const fertig = join(homedir(), 'Library', 'Application Support', '.survival-helfer', 'launcher-update', erwartet, '.fertig')

mkdirSync(programme, { recursive: true })
rmSync(app, { recursive: true, force: true })
execFileSync('/usr/bin/ditto', [quelle, app])
console.log(`installiert: ${await appVersion(app)}, veröffentlicht: ${erwartet}`)

const alt = spawn(programm, [], { stdio: 'inherit' })
for (let i = 0; i < 240 && !existsSync(fertig); i++) await warte(500)
if (!existsSync(fertig)) {
  alt.kill('SIGKILL')
  throw new Error('Der Launcher hat das Update nicht geladen')
}
console.log('Update von selbst geladen')
await warte(3000)
// Wie „Später“ und dann den Launcher schließen
alt.kill()
for (let i = 0; i < 40 && alt.exitCode === null && alt.signalCode === null; i++) await warte(500)
console.log(`beendet: Code ${alt.exitCode}, Signal ${alt.signalCode}`)
let jetzt = ''
for (let i = 0; i < 120 && jetzt !== erwartet; i++) {
  await warte(500)
  jetzt = await appVersion(app).catch(() => '')
}
console.log(`jetzt installiert: ${jetzt}`)
if (jetzt !== erwartet) {
  alt.kill('SIGKILL')
  throw new Error('Nicht aktualisiert')
}
await warte(3000)
const neu = spawn(programm, [], { stdio: 'inherit' })
await warte(8000)
const laeuft = neu.exitCode === null && neu.signalCode === null
neu.kill('SIGKILL')
if (!laeuft) throw new Error('Die neue Version startet nicht')
console.log('OK: alte Version hat sich selbst aktualisiert, die neue startet')
process.exit(0)
