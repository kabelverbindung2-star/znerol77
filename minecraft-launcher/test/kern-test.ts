// Test ohne Fenster: lädt alles in einen Testordner und baut den Startbefehl.
import { fileURLToPath } from 'url'
// Nur zum Entwickeln, gehört nicht zum fertigen Launcher.
import { EnvHttpProxyAgent, setGlobalDispatcher } from 'undici'
import { pfadeVon } from '../src/main/kern/pfade'
import { vorbereiten } from '../src/main/kern/installieren'
import { befehlBauen } from '../src/main/kern/starten'

if (process.env.HTTPS_PROXY || process.env.https_proxy) setGlobalDispatcher(new EnvHttpProxyAgent())
const basis = process.argv[2]
const pfade = pfadeVon(basis)
let letzter = ''
const start = Date.now()
const bereit = await vorbereiten({
  pfade, mc: '26.2', eigeneMods: fileURLToPath(new URL("../resources/mods", import.meta.url)),
  melden: (s) => {
    const z = `${s.schritt} ${s.fertig}/${s.gesamt}`
    if (s.schritt !== letzter || s.fertig === s.gesamt) { console.log(z); letzter = s.schritt }
  }
})
console.log('Zeit', ((Date.now() - start) / 1000).toFixed(1), 's')
console.log('Java', bereit.java, 'Bibliotheken', bereit.klassenpfad.length, 'Mods', JSON.stringify(bereit.mods))
const { args } = befehlBauen({ ...bereit, pfade, ramMb: 3072, clientId: 'test',
  spieler: { name: 'Tester', uuid: '00000000000000000000000000000001', token: 'GEHEIM', xuid: '0' }, welt: process.argv[3] })
await import('fs').then((fs) => fs.writeFileSync(basis + '/befehl.json', JSON.stringify([bereit.java, ...args])))
console.log(args.filter((a) => !a.includes(':/') || a.length < 200).join(' ').slice(0, 1500))
