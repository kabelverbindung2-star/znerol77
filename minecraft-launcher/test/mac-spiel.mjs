// Nur zum Nachsehen auf einem Mac: Geht das Spielfenster auf? Wenn nicht: wo hängt es?
// Aufruf: node test/mac-spiel.mjs <Ordner aus kern-test.ts> <Sekunden> <Bild.png> [ohne]   („ohne“ = ohne Mods, nur Fabric)
import { execFileSync, spawn } from 'child_process'
import { existsSync, readFileSync, renameSync } from 'fs'
import { join } from 'path'

const [, , basis, sekunden, bild, ohne] = process.argv
const [java, ...args] = JSON.parse(readFileSync(join(basis, 'befehl.json'), 'utf8'))
const mods = join(basis, 'instanz', 'mods')
if (ohne && existsSync(mods)) renameSync(mods, `${mods}-weg`)
const kind = spawn(java, args, { cwd: join(basis, 'instanz') })
let text = ''
kind.stdout.on('data', (d) => (text += d))
kind.stderr.on('data', (d) => (text += d))
let zu = null
kind.on('exit', (c, s) => (zu = `${c} ${s}`))
const warte = (s) => new Promise((r) => setTimeout(r, s * 1000))
await warte(Number(sekunden) - 5)
execFileSync('/usr/sbin/screencapture', ['-x', bild])
const vorher = text.length
if (zu === null) kind.kill('SIGQUIT') // schreibt auf, was jeder Faden gerade macht
await warte(5)
console.log([...text.slice(0, vorher).matchAll(/Message><!\[CDATA\[(.*)/g)].map((t) => t[1].slice(0, 220)).slice(-25).join('\n'))
console.log(`--- läuft noch: ${zu === null}, Ende: ${zu}`)
const faeden = text.slice(vorher).split(/\n(?=")/)
console.log(faeden.filter((f) => /^"(main|Render thread|AppKit)/.test(f)).join('\n').slice(0, 6000))
kind.kill('SIGKILL')
if (ohne && existsSync(`${mods}-weg`)) renameSync(`${mods}-weg`, mods)
process.exit(0)
