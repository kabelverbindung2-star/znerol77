// Tests für den Download der Bilder-KI: weiterladen nach Abbruch, kaputte Dateien, erst am Ende fertig.
import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { existsSync } from 'node:fs'
import { mkdir, mkdtemp, readFile, writeFile } from 'node:fs/promises'
import { createServer } from 'node:http'
import type { AddressInfo } from 'node:net'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { test } from 'node:test'
import { bildKiLaden, bildKiLoeschen, bildKiStand, TEILE, type Teil } from '../src/main/kern/bildki'

const inhalt = Buffer.from('modell'.repeat(50000))
const sha = createHash('sha256').update(inhalt).digest('hex')

test('Bilder-KI: feste Quellen mit Prüfsumme', () => {
  assert.deepEqual(TEILE.map((t) => t.name), ['programm', 'vae.safetensors', 'text.gguf', 'z-image-turbo.gguf'])
  for (const t of TEILE) {
    assert.match(t.url, /^https:\/\/(huggingface\.co|github\.com\/leejet)\//)
    assert.match(t.sha256, /^[0-9a-f]{64}$/)
  }
})

test('Bilder-KI: lädt weiter, prüft und löscht', async () => {
  const bereiche: (string | undefined)[] = []
  const server = createServer((frage, antwort) => {
    bereiche.push(frage.headers.range)
    const ab = Number(/bytes=(\d+)-/.exec(frage.headers.range ?? '')?.[1] ?? 0)
    antwort.writeHead(ab ? 206 : 200)
    antwort.end(inhalt.subarray(ab))
  }).listen(0)
  await new Promise((r) => server.once('listening', r))
  const url = `http://127.0.0.1:${(server.address() as AddressInfo).port}/m`
  const ordner = join(await mkdtemp(join(tmpdir(), 'bildki-')), 'bild-ki')
  const teil: Teil = { name: 'text.gguf', url, bytes: inhalt.length, sha256: sha }
  try {
    assert.equal((await bildKiStand(ordner, [teil])).bereit, false)
    // Ein halber Download von vorher wird fortgesetzt
    await mkdir(ordner, { recursive: true })
    await writeFile(join(ordner, 'text.gguf.teil'), inhalt.subarray(0, 1000))
    let letzter = 0
    await bildKiLaden(ordner, (f) => (letzter = f), undefined, [teil])
    assert.deepEqual(bereiche, ['bytes=1000-'])
    assert.equal(letzter, inhalt.length)
    assert.ok((await readFile(join(ordner, 'modelle', 'text.gguf'))).equals(inhalt))
    assert.equal((await bildKiStand(ordner, [teil])).bereit, true)
    // Nochmal: nichts mehr zu laden
    await bildKiLaden(ordner, () => undefined, undefined, [teil])
    assert.equal(bereiche.length, 1)
    await bildKiLoeschen(ordner)
    assert.equal(existsSync(ordner), false)
    // Falsche Prüfsumme: Datei wird nicht benutzt und der Rest weggeworfen
    await assert.rejects(bildKiLaden(ordner, () => undefined, undefined, [{ ...teil, sha256: '0'.repeat(64) }]), /kaputt/)
    assert.equal((await bildKiStand(ordner, [teil])).bereit, false)
    assert.equal(existsSync(join(ordner, 'text.gguf.teil')), false)
  } finally {
    server.close()
  }
})

// Nur auf Windows: das echte Programm laden, auspacken und einmal starten (die großen Modelle nicht)
test('Bilder-KI: das Programm läuft unter Windows', { skip: process.platform !== 'win32' }, async () => {
  const ordner = join(await mkdtemp(join(tmpdir(), 'bildki-')), 'bild-ki')
  const programm = TEILE.filter((t) => t.name === 'programm')
  await bildKiLaden(ordner, () => undefined, undefined, programm)
  assert.equal((await bildKiStand(ordner, programm)).bereit, true)
  const aus = spawnSync(join(ordner, 'programm', 'sd-cli.exe'), ['--help'], { encoding: 'utf8', timeout: 60000 })
  assert.match(aus.stdout + aus.stderr, /--diffusion-model/)
})
