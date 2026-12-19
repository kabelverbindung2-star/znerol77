// Kopiert die neueste gebaute Survival-Helfer-Mod in den Launcher (resources/mods).
import { copyFileSync, mkdirSync, readdirSync, rmSync } from 'fs'
import { dirname, join } from 'path'
import { fileURLToPath } from 'url'

const hier = dirname(fileURLToPath(import.meta.url))
const quelle = join(hier, '..', '..', 'minecraft-mod', 'build', 'libs')
const ziel = join(hier, '..', 'resources', 'mods')
const zahl = (d) => d.match(/(\d+)\.(\d+)\.(\d+)/).slice(1).map(Number)
const jars = readdirSync(quelle)
  .filter((d) => /^survival-helfer-\d+\.\d+\.\d+\.jar$/.test(d))
  .sort((a, b) => {
    const [x, y] = [zahl(a), zahl(b)]
    return x[0] - y[0] || x[1] - y[1] || x[2] - y[2]
  })
if (jars.length === 0) {
  console.error('Keine Mod gefunden. Erst in minecraft-mod "./gradlew build" ausführen.')
  process.exit(1)
}
mkdirSync(ziel, { recursive: true })
for (const d of readdirSync(ziel)) if (d.endsWith('.jar')) rmSync(join(ziel, d))
const neueste = jars[jars.length - 1]
copyFileSync(join(quelle, neueste), join(ziel, neueste))
console.log(`Mod kopiert: ${neueste}`)
