// Startet Minecraft mit dem Befehl aus kern-test.ts kurz an und prüft im Protokoll,
// ob Fabric und die Survival-Helfer-Mod geladen werden. Danach wird es beendet.
// Auf Rechnern ohne Grafikkarte stürzt Minecraft danach ab, das ist hier egal.
import { spawn } from 'child_process'
import { readFileSync } from 'fs'
import { join } from 'path'

const basis = process.argv[2]
// Optional: so viele Sekunden weiterlaufen lassen und das ganze Protokoll zeigen
const laenger = Number(process.argv[3] ?? 0)
const [java, ...args] = JSON.parse(readFileSync(join(basis, 'befehl.json'), 'utf8'))
// java.exe statt javaw.exe, damit die Ausgabe ankommt
const programm = java.replace(/javaw\.exe$/, 'java.exe')
const kind = spawn(programm, args, { cwd: join(basis, 'instanz') })
let text = ''
const fertig = (ok, grund) => {
  console.log(laenger ? text : text.split('\n').filter((z) => /Loading|survivalhelfer|ERROR|Exception/.test(z)).slice(0, 30).join('\n'))
  console.log(ok ? `OK: ${grund}` : `FEHLER: ${grund}`)
  kind.kill()
  process.exit(ok ? 0 : 1)
}
const lesen = (d) => {
  text += d.toString()
  if (/Loading Minecraft [\d.]+ with Fabric Loader/.test(text) && /survivalhelfer \d/.test(text)) {
    setTimeout(() => fertig(true, 'Fabric und Survival-Helfer geladen'), laenger ? laenger * 1000 : 3000)
  }
}
kind.stdout.on('data', lesen)
kind.stderr.on('data', lesen)
kind.on('exit', (code) => setTimeout(() => fertig(/survivalhelfer \d/.test(text), `Java beendet mit ${code}`), 500))
setTimeout(() => fertig(false, 'Zeit abgelaufen'), 120000 + laenger * 1000)
