import assert from 'node:assert/strict'
import { createServer } from 'node:http'
import type { AddressInfo } from 'node:net'
import { test } from 'node:test'
import { appOrdner, austauschbar, macSuchen, versionNeuer } from '../src/main/kern/macupdate'

test('Mac: Versionen vergleichen', () => {
  assert.ok(versionNeuer('0.4.100', '0.4.99') > 0)
  assert.ok(versionNeuer('0.4.9', '0.4.10') < 0)
  assert.equal(versionNeuer('0.4.9', '0.4.9'), 0)
  assert.ok(versionNeuer('1.0.0', '0.99.99') > 0)
})

test('Mac: App-Ordner finden', () => {
  assert.equal(appOrdner('/Applications/SO₄²⁻.app/Contents/MacOS/SO4-Launcher'), '/Applications/SO₄²⁻.app')
  assert.equal(appOrdner('/usr/bin/electron'), null)
})

test('Mac: aus dem Download oder vom Abbild wird nichts ausgetauscht', async () => {
  assert.equal(await austauschbar('/private/var/folders/x/AppTranslocation/y/d/SO4.app'), false)
  assert.equal(await austauschbar('/Volumes/SO4/SO4.app'), false)
  assert.equal(await austauschbar('/gibt/es/nicht.app'), false)
})

test('Mac: Update-Angaben prüfen', async () => {
  let antwort: unknown = {}
  const server = createServer((_q, a) => a.end(JSON.stringify(antwort))).listen(0, '127.0.0.1')
  await new Promise((r) => server.once('listening', r))
  const basis = `http://127.0.0.1:${(server.address() as AddressInfo).port}`
  try {
    const gut = { version: '0.4.80', datei: 'SO4-Launcher-Mac-0.4.80.zip', sha256: 'a'.repeat(64) }
    antwort = gut
    assert.deepEqual(await macSuchen(basis, '0.4.79'), gut)
    assert.equal(await macSuchen(basis, '0.4.80'), null)
    for (const falsch of [{ ...gut, datei: '../boese.zip' }, { ...gut, version: '1' }, { ...gut, sha256: 'x' }]) {
      antwort = falsch
      await assert.rejects(macSuchen(basis, '0.4.79'))
    }
  } finally {
    server.close()
  }
})
