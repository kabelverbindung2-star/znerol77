// Tests für Absturz-Hilfe, Welten und Modrinth (Netzwerk wird nachgebaut).
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { mkdtemp, mkdir, readdir, readFile, writeFile } from 'fs/promises'
import { tmpdir } from 'os'
import { join } from 'path'
import { absturzGrund, dauerText } from '../src/main/kern/absturz'
import { sichern, weltInfos, nameOk } from '../src/main/kern/welten'
import { installieren, installierte, loeschen, suchen } from '../src/main/kern/modrinth'
import { pfadeVon } from '../src/main/kern/pfade'
import { sha1 } from '../src/main/kern/netz'

const echtesFetch = globalThis.fetch
test.afterEach(() => {
  globalThis.fetch = echtesFetch
})

test('Absturz: zu wenig RAM, fehlender Mod, Mixin, unbekannt', () => {
  assert.match(absturzGrund(['java.lang.OutOfMemoryError: Java heap space'], 4096) ?? '', /zu wenig Arbeitsspeicher \(gerade 4 GB\)/)
  const fehlt = ["Mod 'Xaero's Minimap' (xaerominimap) 25.0 requires version 1.0 or later of 'Fabric API' (fabric-api), which is missing!"]
  assert.match(absturzGrund(fehlt, 4096) ?? '', /„Xaero's Minimap“ braucht „Fabric API“/)
  const ohne = [" - Mod 'Sodium Extra' (sodium-extra) 0.5.4 requires any version of sodium, which is missing!"]
  assert.match(absturzGrund(ohne, 4096) ?? '', /„Sodium Extra“ braucht „sodium“/)
  assert.match(absturzGrund(['Mixin apply for mod coolmod failed coolmod.mixins.json'], 4096) ?? '', /„coolmod“ passt nicht/)
  assert.equal(absturzGrund(['alles normal'], 4096), null)
  assert.equal(dauerText(5), '5 Min')
  assert.equal(dauerText(192), '3 Std 12 Min')
})

test('Welten: Infos, Sicherung, Namen', async () => {
  const basis = await mkdtemp(join(tmpdir(), 'sh-welt-'))
  const saves = join(basis, 'saves')
  await mkdir(join(saves, 'Meine Welt', 'region'), { recursive: true })
  await writeFile(join(saves, 'Meine Welt', 'level.dat'), 'x'.repeat(1000))
  await writeFile(join(saves, 'Meine Welt', 'region', 'r.0.0.mca'), 'y'.repeat(5000))
  await writeFile(join(saves, 'Meine Welt', 'session.lock'), 'z')
  const infos = await weltInfos(saves)
  assert.equal(infos.length, 1)
  assert.equal(infos[0].name, 'Meine Welt')
  assert.equal(infos[0].groesse, 6001)
  const name = await sichern(saves, join(basis, 'sicherungen'), 'Meine Welt', new Date(2026, 11, 20, 9, 5))
  assert.equal(name, 'Meine Welt 2026-12-20 09-05')
  const kopie = await readdir(join(basis, 'sicherungen', name))
  assert.ok(kopie.includes('level.dat') && kopie.includes('region') && !kopie.includes('session.lock'))
  assert.equal(nameOk('../x'), false)
  assert.equal(nameOk('.versteckt'), false)
  assert.equal(nameOk('Welt'), true)
})

test('Modrinth: suchen, installieren mit Abhängigkeit, Update ersetzt alte Datei, löschen', async () => {
  const pfade = pfadeVon(await mkdtemp(join(tmpdir(), 'sh-mr-')))
  const inhalt: Record<string, Buffer> = {
    'https://cdn/a1.jar': Buffer.from('mod a v1'),
    'https://cdn/a2.jar': Buffer.from('mod a v2'),
    'https://cdn/b.jar': Buffer.from('mod b')
  }
  let aVersion = 1
  const datei = (url: string, name: string): unknown => ({
    filename: name, primary: true, size: inhalt[url].length, url, hashes: { sha1: sha1(inhalt[url]) }
  })
  globalThis.fetch = (async (eingabe: string | URL) => {
    const url = String(eingabe)
    let antwort: unknown
    if (url.includes('/search?')) {
      assert.match(decodeURIComponent(url), /versions:26\.2/)
      antwort = { hits: [{ project_id: 'P7dR8mSH', slug: 'fabric-api', title: 'Fabric API', description: '', downloads: 1, author: '' },
        { project_id: 'AAA', slug: 'a', title: 'Mod A', description: 'd', icon_url: null, downloads: 5, author: 'x' }] }
    } else if (url.includes('/project/AAA/version')) {
      antwort = [{ id: 'v', name: 'A', version_number: String(aVersion), version_type: 'release',
        files: [datei(`https://cdn/a${aVersion}.jar`, `a-${aVersion}.jar`)],
        dependencies: [{ project_id: 'BBB', dependency_type: 'required' }, { project_id: 'P7dR8mSH', dependency_type: 'required' }] }]
    } else if (url.includes('/project/BBB/version')) {
      antwort = [{ id: 'v', name: 'B', version_number: '1', version_type: 'release', files: [datei('https://cdn/b.jar', 'b-1.jar')], dependencies: [] }]
    } else if (url.endsWith('/project/BBB')) {
      antwort = { title: 'Mod B' }
    } else if (inhalt[url]) {
      return new Response(new Uint8Array(inhalt[url]))
    } else {
      return new Response('nicht da', { status: 404 })
    }
    return new Response(JSON.stringify(antwort), { headers: { 'content-type': 'application/json' } })
  }) as typeof fetch

  const treffer = await suchen('26.2', '')
  assert.deepEqual(treffer.map((t) => t.titel), ['Mod A']) // Fabric API wird nicht angeboten
  assert.deepEqual(await installieren(pfade, '26.2', 'AAA', 'Mod A'), ['Mod A', 'Mod B'])
  let dateien = (await readdir(join(pfade.instanz, 'mods'))).filter((d) => d.endsWith('.jar')).sort()
  assert.deepEqual(dateien, ['a-1.jar', 'b-1.jar'])
  aVersion = 2
  await installieren(pfade, '26.2', 'AAA', 'Mod A')
  dateien = (await readdir(join(pfade.instanz, 'mods'))).filter((d) => d.endsWith('.jar')).sort()
  assert.deepEqual(dateien, ['a-2.jar', 'b-1.jar'])
  assert.equal((await readFile(join(pfade.instanz, 'mods', 'a-2.jar'))).toString(), 'mod a v2')
  assert.equal((await installierte(pfade))['a-2.jar'].titel, 'Mod A')
  await loeschen(pfade, 'b-1.jar')
  assert.equal((await installierte(pfade))['b-1.jar'], undefined)
  await assert.rejects(loeschen(pfade, '../x.jar'))
})
