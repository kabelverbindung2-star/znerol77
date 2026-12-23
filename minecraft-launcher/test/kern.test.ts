// Tests für den Launcher-Kern ohne Internet (Netzwerk wird nachgebaut, Ordner sind Testordner).
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { mkdtemp, mkdir, readdir, readFile, writeFile } from 'fs/promises'
import { tmpdir } from 'os'
import { delimiter, join } from 'path'
import { erlaubt, osName } from '../src/main/kern/regeln'
import { mavenPfad, pfadeVon } from '../src/main/kern/pfade'
import { bibliotheken, type VersionsDatei } from '../src/main/kern/mojang'
import { befehlBauen } from '../src/main/kern/starten'
import { modsAuflisten, modsBereitstellen, modUmschalten } from '../src/main/kern/mods'
import { eintragen, PROFIL_ID } from '../src/main/kern/offiziell'
import { ladeDateien, sha1 } from '../src/main/kern/netz'

const echtesFetch = globalThis.fetch
test.afterEach(() => {
  globalThis.fetch = echtesFetch
})

async function ordner(): Promise<string> {
  return mkdtemp(join(tmpdir(), 'sh-test-'))
}

// ------------------------------------------------------------------ Regeln

test('Regeln: ohne Regeln erlaubt, sonst entscheidet die letzte passende', () => {
  assert.equal(erlaubt(undefined), true)
  assert.equal(erlaubt([{ action: 'allow', os: { name: osName() } }]), true)
  assert.equal(erlaubt([{ action: 'allow', os: { name: 'gibtsnicht' } }]), false)
  assert.equal(erlaubt([{ action: 'allow' }, { action: 'disallow', os: { name: osName() } }]), false)
})

test('Regeln: Merkmale (z. B. Demo) nur wenn gesetzt', () => {
  const demo = [{ action: 'allow' as const, features: { is_demo_user: true } }]
  assert.equal(erlaubt(demo), false)
  assert.equal(erlaubt(demo, { is_demo_user: true }), true)
})

test('Maven-Pfad mit und ohne Klassifikator', () => {
  assert.equal(mavenPfad('net.fabricmc:fabric-loader:0.20.1'), 'net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar')
  assert.equal(
    mavenPfad('org.lwjgl:lwjgl:3.4.1:natives-windows'),
    'org/lwjgl/lwjgl/3.4.1/lwjgl-3.4.1-natives-windows.jar'
  )
})

// ------------------------------------------------------------------ Bibliotheken und Startbefehl

const vanilla: VersionsDatei = {
  id: '26.2',
  type: 'release',
  mainClass: 'net.minecraft.client.main.Main',
  assetIndex: { id: '32', sha1: 'x', size: 1, url: 'u' },
  arguments: {
    'default-user-jvm': [{ value: ['-Xms2G', '-Xmx4G', '-XX:+UseCompactObjectHeaders'] }],
    jvm: ['-Djava.library.path=${natives_directory}/java', '-cp', '${classpath}'],
    game: [
      '--username', '${auth_player_name}', '--accessToken', '${auth_access_token}', '--version', '${version_name}',
      { rules: [{ action: 'allow', features: { is_demo_user: true } }], value: '--demo' },
      { rules: [{ action: 'allow', features: { is_quick_play_singleplayer: true } }], value: ['--quickPlaySingleplayer', '${quickPlaySingleplayer}'] }
    ]
  },
  libraries: [
    { name: 'org.ow2.asm:asm:9.0', downloads: { artifact: { path: 'org/ow2/asm/asm/9.0/asm-9.0.jar', url: 'u', sha1: 'a', size: 1 } } },
    { name: 'com.mojang:x:1', downloads: { artifact: { path: 'com/mojang/x/1/x-1.jar', url: 'u', sha1: 'b', size: 1 } } },
    { name: 'com.mojang:nurmac:1', rules: [{ action: 'allow', os: { name: 'gibtsnicht' } }], downloads: { artifact: { path: 'm.jar', url: 'u', sha1: 'c', size: 1 } } }
  ],
  logging: { client: { argument: '-Dlog4j.configurationFile=${path}', file: { id: 'log.xml', sha1: 'd', size: 1, url: 'u' } } }
}
const fabric: VersionsDatei = {
  id: 'fabric-loader-0.20.1-26.2',
  inheritsFrom: '26.2',
  mainClass: 'net.fabricmc.loader.impl.launch.knot.KnotClient',
  arguments: { jvm: ['-DFabricMcEmu= net.minecraft.client.main.Main '] },
  libraries: [
    { name: 'org.ow2.asm:asm:9.10.1', url: 'https://maven.fabricmc.net/', sha1: 'e', size: 1 },
    { name: 'net.fabricmc:fabric-loader:0.20.1', url: 'https://maven.fabricmc.net' }
  ]
}

test('Bibliotheken: Fabric ersetzt gleiche von Mojang, fremde Systeme fallen raus', () => {
  const p = pfadeVon('/basis')
  const { dateien, klassenpfad } = bibliotheken(p, fabric, vanilla)
  const namen = klassenpfad.map((k) => k.replace(/\\/g, '/'))
  assert.equal(namen.filter((n) => n.includes('/asm/')).length, 1)
  assert.ok(namen.some((n) => n.endsWith('asm-9.10.1.jar')))
  assert.ok(!namen.some((n) => n.endsWith('m.jar')))
  // Maven-URL ohne Schrägstrich am Ende wird trotzdem richtig zusammengesetzt
  assert.ok(dateien.some((d) => d.url === 'https://maven.fabricmc.net/net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar'))
})

test('Startbefehl: Speicher, Platzhalter, Hauptklasse, kein Demo, direkte Welt', () => {
  const p = pfadeVon('/basis')
  const { klassenpfad } = bibliotheken(p, fabric, vanilla)
  const { args } = befehlBauen({
    pfade: p, vanilla, fabric, klassenpfad, ramMb: 3072, clientId: 'cid', welt: 'Meine Welt',
    spieler: { name: 'Steve', uuid: 'u1', token: 'tok', xuid: '9' }
  })
  assert.ok(args.includes('-Xmx3072M'))
  assert.ok(!args.includes('-Xmx4G') && !args.includes('-Xms2G'), 'Mojangs Standardspeicher ersetzt')
  assert.ok(args.includes('-XX:+UseCompactObjectHeaders'))
  assert.ok(!args.includes('--demo'))
  assert.ok(!args.some((a) => a.includes('${')), 'alle Platzhalter ersetzt')
  const cp = args[args.indexOf('-cp') + 1].split(delimiter)
  assert.ok(cp[cp.length - 1].replace(/\\/g, '/').endsWith('versions/26.2/26.2.jar'), 'Minecraft-Jar am Ende')
  const haupt = args.indexOf('net.fabricmc.loader.impl.launch.knot.KnotClient')
  assert.ok(haupt > args.indexOf('-cp'), 'Hauptklasse nach den Java-Einstellungen')
  assert.equal(args[args.indexOf('--username') + 1], 'Steve')
  assert.equal(args[args.indexOf('--version') + 1], 'fabric-loader-0.20.1-26.2')
  assert.equal(args[args.indexOf('--quickPlaySingleplayer') + 1], 'Meine Welt')
  assert.ok(args.some((a) => a.startsWith('-Dlog4j.configurationFile=') && a.endsWith('log.xml')))
})

test('Startbefehl ohne Welt: kein Quick-Play', () => {
  const p = pfadeVon('/basis')
  const { args } = befehlBauen({
    pfade: p, vanilla, fabric, klassenpfad: [], ramMb: 4096, clientId: '',
    spieler: { name: 'S', uuid: 'u', token: 't', xuid: '0' }
  })
  assert.ok(!args.includes('--quickPlaySingleplayer'))
})

// ------------------------------------------------------------------ Downloads

test('Downloads: falsche Prüfsumme wird abgelehnt, richtige gespeichert, vorhandene übersprungen', async () => {
  const basis = await ordner()
  const inhalt = new TextEncoder().encode('hallo welt')
  let abrufe = 0
  globalThis.fetch = (async () => {
    abrufe++
    return new Response(inhalt)
  }) as typeof fetch
  const ziel = join(basis, 'a', 'datei.bin')
  await assert.rejects(ladeDateien([{ url: 'x', ziel, sha1: 'falsch' }]), /Prüfsumme/)
  abrufe = 0
  assert.equal(await ladeDateien([{ url: 'x', ziel, sha1: sha1(inhalt), groesse: inhalt.length }]), 1)
  assert.equal(await readFile(ziel, 'utf8'), 'hallo welt')
  assert.equal(await ladeDateien([{ url: 'x', ziel, sha1: sha1(inhalt), groesse: inhalt.length, genauPruefen: true }]), 0)
  assert.equal(abrufe, 1, 'zweites Mal nicht nochmal geladen')
})

// ------------------------------------------------------------------ Mods

function modrinthNachbauen(version: string): void {
  const jar = new TextEncoder().encode(`fabric-api ${version}`)
  globalThis.fetch = (async (eingabe: string | URL | Request) => {
    const url = String(eingabe)
    if (url.includes('api.modrinth.com')) {
      const name = url.includes('simple-voice-chat') ? 'voicechat-fabric' : 'fabric-api'
      return Response.json([
        { version_number: version, version_type: 'release', files: [{ filename: `${name}-${version}.jar`, primary: true, size: jar.length, url: 'https://cdn/x.jar', hashes: { sha1: sha1(jar) } }] }
      ])
    }
    return new Response(jar)
  }) as typeof fetch
}

test('Mods: Fabric API + eigene Mod, Update räumt alte auf, eigene Mods des Spielers bleiben', async () => {
  const basis = await ordner()
  const p = pfadeVon(basis)
  const eigene = join(basis, 'mitgeliefert')
  await mkdir(eigene, { recursive: true })
  await writeFile(join(eigene, 'survival-helfer-1.4.0.jar'), 'alt')
  await writeFile(join(eigene, 'survival-helfer-1.4.0-sources.jar'), 'quellen')

  modrinthNachbauen('0.1+26.2')
  let info = await modsBereitstellen(p, '26.2', eigene)
  assert.deepEqual(info.map((m) => m.version), ['0.1+26.2', '0.1+26.2', '1.4.0'])
  assert.equal(info[1].name, 'Simple Voice Chat')
  assert.equal(info[2].name, 'Saskia Client')

  // Der Spieler legt einen eigenen Mod dazu
  await writeFile(join(p.instanz, 'mods', 'sodium.jar'), 'fremd')

  // Neue Versionen
  await writeFile(join(eigene, 'survival-helfer-1.5.0.jar'), 'neu')
  await import('fs/promises').then((fs) => fs.rm(join(eigene, 'survival-helfer-1.4.0.jar')))
  modrinthNachbauen('0.2+26.2')
  info = await modsBereitstellen(p, '26.2', eigene)
  const dateien = (await readdir(join(p.instanz, 'mods'))).filter((d) => d.endsWith('.jar')).sort()
  assert.deepEqual(dateien, ['fabric-api-0.2+26.2.jar', 'sodium.jar', 'survival-helfer-1.5.0.jar', 'voicechat-fabric-0.2+26.2.jar'])

  const liste = await modsAuflisten(p)
  assert.equal(liste.find((m) => m.datei === 'sodium.jar')?.vomLauncher, false)
  assert.equal(liste.find((m) => m.datei === 'survival-helfer-1.5.0.jar')?.vomLauncher, true)
})

test('Mods: eigene Mods an/aus, Launcher-Mods und Pfade mit / nicht', async () => {
  const basis = await ordner()
  const p = pfadeVon(basis)
  modrinthNachbauen('0.1+26.2')
  await modsBereitstellen(p, '26.2', join(basis, 'gibtsnicht'))
  await writeFile(join(p.instanz, 'mods', 'sodium.jar'), 'fremd')
  await modUmschalten(p, 'sodium.jar')
  assert.ok((await readdir(join(p.instanz, 'mods'))).includes('sodium.jar.aus'))
  await modUmschalten(p, 'sodium.jar.aus')
  assert.ok((await readdir(join(p.instanz, 'mods'))).includes('sodium.jar'))
  await assert.rejects(modUmschalten(p, 'fabric-api-0.1+26.2.jar'), /gehört zum Launcher/)
  await assert.rejects(modUmschalten(p, '../launcher.json'), /gehört zum Launcher/)
})

test('Mods ohne Internet: vorhandene Fabric API wird weiter benutzt', async () => {
  const basis = await ordner()
  const p = pfadeVon(basis)
  modrinthNachbauen('0.1+26.2')
  await modsBereitstellen(p, '26.2', join(basis, 'x'))
  globalThis.fetch = (async () => {
    throw new TypeError('fetch failed')
  }) as typeof fetch
  const info = await modsBereitstellen(p, '26.2', join(basis, 'x'))
  assert.equal(info[0].datei, 'fabric-api-0.1+26.2.jar')
  assert.equal(info[1].datei, 'voicechat-fabric-0.1+26.2.jar')
  assert.ok((await readdir(join(p.instanz, 'mods'))).includes('fabric-api-0.1+26.2.jar'), 'Datei noch da')
})

test('Mods: selbst installierter Voice Chat bleibt und kommt nicht doppelt', async () => {
  const basis = await ordner()
  const p = pfadeVon(basis)
  await mkdir(join(p.instanz, 'mods'), { recursive: true })
  await writeFile(join(p.instanz, 'mods', 'voicechat-fabric-2.6.1+26.2.jar'), 'selbst')
  modrinthNachbauen('0.1+26.2')
  const info = await modsBereitstellen(p, '26.2', join(basis, 'x'))
  assert.deepEqual(info.map((m) => m.name), ['Fabric API'])
  const da = (await readdir(join(p.instanz, 'mods'))).filter((d) => d.startsWith('voicechat'))
  assert.deepEqual(da, ['voicechat-fabric-2.6.1+26.2.jar'])
})

test('Mods: zweimal Spielen mit gleichen Versionen löscht nichts', async () => {
  const basis = await ordner()
  const p = pfadeVon(basis)
  const eigene = join(basis, 'mitgeliefert')
  await mkdir(eigene, { recursive: true })
  await writeFile(join(eigene, 'survival-helfer-1.5.0.jar'), 'neu')
  modrinthNachbauen('0.2+26.2')
  await modsBereitstellen(p, '26.2', eigene)
  await modsBereitstellen(p, '26.2', eigene)
  const dateien = (await readdir(join(p.instanz, 'mods'))).filter((d) => d.endsWith('.jar')).sort()
  assert.deepEqual(dateien, ['fabric-api-0.2+26.2.jar', 'survival-helfer-1.5.0.jar', 'voicechat-fabric-0.2+26.2.jar'])
})

// ------------------------------------------------------------------ Offizieller Launcher

test('Offizieller Launcher: Profil eintragen, andere Profile bleiben, Sicherung wird angelegt', async () => {
  const mc = await ordner()
  const p = pfadeVon(join(mc, 'launcher-daten'))
  await writeFile(join(mc, 'launcher_profiles.json'), JSON.stringify({ profiles: { alt: { name: 'Alt' } }, settings: { x: 1 } }))
  await writeFile(join(mc, 'launcher_profiles_microsoft_store.json'), JSON.stringify({ profiles: {} }))
  const geaendert = await eintragen(p, fabric, 6144, mc)
  assert.equal(geaendert.length, 2)
  const daten = JSON.parse(await readFile(join(mc, 'launcher_profiles.json'), 'utf8'))
  assert.equal(daten.profiles.alt.name, 'Alt')
  assert.equal(daten.settings.x, 1)
  assert.equal(daten.profiles[PROFIL_ID].lastVersionId, 'fabric-loader-0.20.1-26.2')
  assert.equal(daten.profiles[PROFIL_ID].gameDir, p.instanz)
  assert.match(daten.profiles[PROFIL_ID].javaArgs, /-Xmx6144M/)
  assert.ok(JSON.parse(await readFile(join(mc, 'versions', fabric.id, `${fabric.id}.json`), 'utf8')).mainClass)
  assert.ok((await readdir(mc)).includes('launcher_profiles.json.vor-survival-helfer'))

  // Zweimal eintragen: "created" bleibt gleich
  const erstellt = daten.profiles[PROFIL_ID].created
  await new Promise((r) => setTimeout(r, 5))
  await eintragen(p, fabric, 4096, mc)
  const neu = JSON.parse(await readFile(join(mc, 'launcher_profiles.json'), 'utf8'))
  assert.equal(neu.profiles[PROFIL_ID].created, erstellt)
})

test('Offizieller Launcher fehlt → verständlicher Fehler', async () => {
  const mc = await ordner()
  await assert.rejects(eintragen(pfadeVon(mc), fabric, 4096, mc), /nicht gefunden/)
})
