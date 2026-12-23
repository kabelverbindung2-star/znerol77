// Tests für die KI (Ollama wird nachgebaut) und das Update der Mod ohne neuen Launcher.
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { createHash } from 'crypto'
import { createServer, type RequestListener, type Server } from 'http'
import type { AddressInfo } from 'net'
import { chmod, mkdir, mkdtemp, readdir, readFile, writeFile } from 'fs/promises'
import { tmpdir } from 'os'
import { join } from 'path'
import { kiStand, kiStarten, modellLaden, ollamaOrte } from '../src/main/kern/ki'
import { besterModOrdner, modAktualisieren, neuer } from '../src/main/kern/modupdate'

async function server(f: RequestListener): Promise<{ s: Server; url: string }> {
  const s = createServer(f)
  await new Promise<void>((r) => s.listen(0, '127.0.0.1', r))
  return { s, url: `http://127.0.0.1:${(s.address() as AddressInfo).port}` }
}

test('KI: läuft, installiert, gar nicht da', async () => {
  const { s, url } = await server((_q, a) => a.end(JSON.stringify({ models: [{ name: 'qwen3:8b' }] })))
  assert.deepEqual(await kiStand(url, []), { laeuft: true, installiert: true, modelle: ['qwen3:8b'] })
  s.close()
  s.closeAllConnections()
  const ordner = await mkdtemp(join(tmpdir(), 'ki-'))
  await writeFile(join(ordner, 'ollama'), '')
  assert.deepEqual(await kiStand(url, [join(ordner, 'ollama')]), { laeuft: false, installiert: true, modelle: [] })
  assert.deepEqual(await kiStarten(url, []), { laeuft: false, installiert: false, modelle: [] })
  assert.ok(ollamaOrte('win32', { LOCALAPPDATA: 'C:\\x' })[0].includes('Ollama'))
})

test('KI: startet Ollama selbst', { skip: process.platform === 'win32' }, async () => {
  const { s, url } = await server((_q, a) => a.end())
  s.close()
  const ordner = await mkdtemp(join(tmpdir(), 'ki-'))
  const programm = join(ordner, 'ollama')
  const port = new URL(url).port
  await writeFile(
    programm,
    `#!/usr/bin/env node\nif (process.argv[2] === 'serve') { const s = require('http').createServer((q, a) => a.end('{"models":[]}')); s.listen(${port}, '127.0.0.1'); setTimeout(() => process.exit(), 4000) }\n`
  )
  await chmod(programm, 0o755)
  assert.deepEqual(await kiStarten(url, [programm], 3), { laeuft: true, installiert: true, modelle: [] })
})

test('KI: Modell laden mit Fortschritt, Fehler und Abbruch der Leitung', async () => {
  let antwort = '{"status":"pulling manifest"}\n{"status":"x","digest":"a","total":100,"completed":50}\n{"status":"x","digest":"b","total":100}\n{"status":"success"}'
  const { s, url } = await server((_q, a) => a.end(antwort))
  const gemeldet: number[][] = []
  await modellLaden('qwen3:8b', (f, g) => gemeldet.push([f, g]), undefined, url)
  assert.deepEqual(gemeldet, [[50, 100], [50, 200]])
  antwort = '{"error":"no space left"}\n'
  await assert.rejects(modellLaden('qwen3:8b', () => undefined, undefined, url), /no space left/)
  antwort = '{"status":"pulling manifest"}\n'
  await assert.rejects(modellLaden('qwen3:8b', () => undefined, undefined, url), /unterbrochen/)
  await assert.rejects(modellLaden('boese', () => undefined, undefined, url), /nicht zur Auswahl/)
  s.close()
})

test('Mod-Update: nur neuere, passende Version mit richtiger Prüfsumme', async () => {
  const basis = await mkdtemp(join(tmpdir(), 'mod-'))
  const eigene = join(basis, 'eigene')
  const geladen = join(basis, 'geladen')
  await mkdir(eigene)
  await writeFile(join(eigene, 'survival-helfer-1.9.0.jar'), 'alt')
  const info = { datei: 'survival-helfer-1.10.0.jar', mc: '26.2', sha256: 'falsch' }
  const { s, url } = await server((q, a) => a.end(q.url === '/mod.json' ? JSON.stringify(info) : 'neu'))
  assert.equal(await modAktualisieren(eigene, geladen, '26.2', url), eigene) // Prüfsumme falsch
  info.sha256 = createHash('sha256').update('neu').digest('hex')
  assert.equal(await modAktualisieren(eigene, geladen, '26.3', url), eigene) // andere Minecraft-Version
  assert.equal(await modAktualisieren(eigene, geladen, '26.2', url), geladen)
  assert.equal(await readFile(join(geladen, info.datei), 'utf8'), 'neu')
  info.datei = 'survival-helfer-1.11.0.jar'
  await modAktualisieren(eigene, geladen, '26.2', url)
  assert.deepEqual(await readdir(geladen), ['survival-helfer-1.11.0.jar'])
  info.datei = '../boese.jar'
  assert.equal(await modAktualisieren(eigene, geladen, '26.2', url), geladen)
  s.close()
  assert.equal(await modAktualisieren(eigene, geladen, '26.2', 'http://127.0.0.1:9'), geladen) // ohne Internet
  await writeFile(join(eigene, 'survival-helfer-2.0.0.jar'), 'x')
  assert.equal(await besterModOrdner(eigene, geladen), eigene) // neuer Launcher bringt neuere Mod mit
  assert.ok(neuer('survival-helfer-1.10.0.jar', 'survival-helfer-1.9.9.jar') > 0)
})
