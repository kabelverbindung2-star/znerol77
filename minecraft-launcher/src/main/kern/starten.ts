import { spawn, type ChildProcess } from 'child_process'
import { mkdir } from 'fs/promises'
import { delimiter, join } from 'path'
import type { Pfade } from './pfade'
import { LAUNCHER_NAME, LAUNCHER_VERSION } from './netz'
import { clientJar, logDatei, type Argument, type VersionsDatei } from './mojang'
import { erlaubt, type Merkmale } from './regeln'

/** Wer spielt. Kommt immer aus einer echten Microsoft-Anmeldung. */
export interface Spieler {
  name: string
  uuid: string
  token: string
  xuid: string
}

export interface StartOptionen {
  pfade: Pfade
  vanilla: VersionsDatei
  fabric: VersionsDatei
  klassenpfad: string[]
  java: string
  ramMb: number
  spieler: Spieler
  clientId: string
  /** Direkt in diese Welt (Ordnername in saves). */
  welt?: string
  log: (zeile: string) => void
}

function auswerten(args: Argument[] | undefined, merkmale: Merkmale): string[] {
  const ergebnis: string[] = []
  for (const a of args ?? []) {
    if (typeof a === 'string') {
      ergebnis.push(a)
    } else if (erlaubt(a.rules, merkmale)) {
      ergebnis.push(...(Array.isArray(a.value) ? a.value : [a.value]))
    }
  }
  return ergebnis
}

function einsetzen(arg: string, werte: Record<string, string>): string {
  return arg.replace(/\$\{(\w+)\}/g, (ganz, name: string) => (name in werte ? werte[name] : ganz))
}

/** Baut die Befehlszeile für Java. Einzeln testbar. */
export function befehlBauen(o: Omit<StartOptionen, 'java' | 'log'>): { args: string[]; hauptklasse: string } {
  const merkmale: Merkmale = {
    is_demo_user: false,
    has_custom_resolution: false,
    has_quick_plays_support: false,
    is_quick_play_singleplayer: !!o.welt,
    is_quick_play_multiplayer: false,
    is_quick_play_realms: false
  }
  const natives = join(o.pfade.natives, o.vanilla.id)
  const werte: Record<string, string> = {
    auth_player_name: o.spieler.name,
    version_name: o.fabric.id,
    game_directory: o.pfade.instanz,
    assets_root: o.pfade.assets,
    assets_index_name: o.vanilla.assetIndex?.id ?? '',
    auth_uuid: o.spieler.uuid,
    auth_access_token: o.spieler.token,
    clientid: o.clientId,
    auth_xuid: o.spieler.xuid,
    user_type: 'msa',
    version_type: o.vanilla.type ?? 'release',
    natives_directory: natives,
    launcher_name: LAUNCHER_NAME,
    launcher_version: LAUNCHER_VERSION,
    classpath: [...o.klassenpfad, clientJar(o.pfade, o.vanilla)].join(delimiter),
    classpath_separator: delimiter,
    library_directory: o.pfade.bibliotheken,
    quickPlaySingleplayer: o.welt ?? ''
  }

  // Speicher: eigene Einstellung statt Mojangs Standard (-Xms2G -Xmx4G)
  const standard = auswerten(o.vanilla.arguments?.['default-user-jvm'], merkmale).filter(
    (a) => !a.startsWith('-Xmx') && !a.startsWith('-Xms')
  )
  const jvm = [
    `-Xmx${o.ramMb}M`,
    `-Xms${Math.min(o.ramMb, 2048)}M`,
    ...standard,
    ...auswerten(o.vanilla.arguments?.jvm, merkmale),
    ...auswerten(o.fabric.arguments?.jvm, merkmale)
  ]
  const log = logDatei(o.pfade, o.vanilla)
  if (log && o.vanilla.logging?.client) {
    jvm.push(o.vanilla.logging.client.argument.replace('${path}', log.ziel))
  }
  const spiel = [...auswerten(o.vanilla.arguments?.game, merkmale), ...auswerten(o.fabric.arguments?.game, merkmale)]

  // Die Klassenpfad-Angabe muss vor der Hauptklasse stehen; Mojang hat sie schon in "jvm".
  const args = [...jvm, o.fabric.mainClass, ...spiel].map((a) => einsetzen(a, werte))
  return { args, hauptklasse: o.fabric.mainClass }
}

/** Startet Minecraft. Das Anmelde-Token wird in keiner Log-Zeile gezeigt. */
export async function spielStarten(o: StartOptionen): Promise<ChildProcess> {
  const { args } = befehlBauen(o)
  await mkdir(o.pfade.instanz, { recursive: true })
  await mkdir(join(o.pfade.natives, o.vanilla.id), { recursive: true })
  const verstecken = (text: string): string => (o.spieler.token ? text.split(o.spieler.token).join('••••') : text)

  const prozess = spawn(o.java, args, { cwd: o.pfade.instanz, stdio: ['ignore', 'pipe', 'pipe'], windowsHide: true })
  const zeilen = (daten: Buffer): void => {
    for (const z of daten.toString('utf8').split(/\r?\n/)) {
      if (z.trim()) {
        o.log(verstecken(z))
      }
    }
  }
  prozess.stdout?.on('data', zeilen)
  prozess.stderr?.on('data', zeilen)
  return prozess
}
