import { spawn } from 'child_process'
import { createHash } from 'crypto'
import { createReadStream } from 'fs'
import { access, chmod, mkdir, open, rename, rm, stat, statfs } from 'fs/promises'
import { dirname, join } from 'path'
import { USER_AGENT } from './netz'

/**
 * Die Bilder-KI für „!ki“: stable-diffusion.cpp (MIT, läuft über Vulkan auf AMD, NVIDIA und Intel) mit Z-Image-Turbo.
 * Alles wird einmal geladen und liegt neben den Welten, also nicht im Launcher: Updates fassen es nicht an.
 * Gemalt wird aus der Mod heraus (BildKi.java), die dieselben Dateinamen benutzt.
 */
export interface Teil {
  /** Zielname im Ordner; das Programm ist eine zip und wird ausgepackt. */
  name: string
  url: string
  bytes: number
  sha256: string
}

/** Feste Versionen mit Prüfsumme, damit bei allen dasselbe ankommt (alles Apache 2.0 oder MIT). */
export const TEILE: readonly Teil[] = [
  {
    name: 'programm',
    url: 'https://github.com/leejet/stable-diffusion.cpp/releases/download/master-1300-43c763e/sd-master-43c763e-bin-win-vulkan-x64.zip',
    bytes: 32961382,
    sha256: 'cf6b9b5a947d8f718fa1a1473ebadcc82658d300082cb5eceb071ca72f06d3a5'
  },
  {
    name: 'vae.safetensors',
    url: 'https://huggingface.co/Comfy-Org/Z-Image-Turbo/resolve/6fc90a3b1b653e935a0d175e260736de25b84df5/split_files/vae/ae.safetensors',
    bytes: 335304388,
    sha256: 'afc8e28272cd15db3919bacdb6918ce9c1ed22e96cb12c4d5ed0fba823529e38'
  },
  {
    name: 'text.gguf',
    url: 'https://huggingface.co/unsloth/Qwen3-4B-Instruct-2507-GGUF/resolve/a06e946bb6b655725eafa393f4a9745d460374c9/Qwen3-4B-Instruct-2507-Q4_K_M.gguf',
    bytes: 2497281120,
    sha256: '3605803b982cb64aead44f6c1b2ae36e3acdb41d8e46c8a94c6533bc4c67e597'
  },
  {
    name: 'z-image-turbo.gguf',
    url: 'https://huggingface.co/leejet/Z-Image-Turbo-GGUF/resolve/c61c0e422dc8b541b7548cf33a4ef8302b0f8085/z_image_turbo-Q8_0.gguf',
    bytes: 6577440704,
    sha256: 'df1c5baa86d1398c979495a6072dbcee79444fdb884a2445582ba0769c44e9a1'
  }
]

export interface BildKiStand {
  bereit: boolean
  gb: number
  passt: boolean
}

const PROGRAMM = process.platform === 'win32' ? 'sd-cli.exe' : 'sd-cli'

async function da(pfad: string): Promise<boolean> {
  try {
    await access(pfad)
    return true
  } catch {
    return false
  }
}

function zielVon(ordner: string, t: Teil): string {
  return t.name === 'programm' ? join(ordner, 'programm', PROGRAMM) : join(ordner, 'modelle', t.name)
}

export async function bildKiStand(ordner: string, teile = TEILE, passt = process.platform === 'win32' && process.arch === 'x64'): Promise<BildKiStand> {
  const alle = await Promise.all(teile.map((t) => da(zielVon(ordner, t))))
  return { bereit: teile.length > 0 && alle.every(Boolean), gb: teile.reduce((s, t) => s + t.bytes, 0) / 1e9, passt }
}

async function pruefsumme(datei: string): Promise<string> {
  const h = createHash('sha256')
  for await (const stueck of createReadStream(datei)) {
    h.update(stueck as Buffer)
  }
  return h.digest('hex')
}

/** Lädt eine Datei und macht nach einem Abbruch dort weiter, wo sie aufgehört hat. */
async function holen(t: Teil, teil: string, melden: (bytes: number) => void, signal?: AbortSignal): Promise<void> {
  let schon = await stat(teil).then((s) => s.size, () => 0)
  if (schon > t.bytes) {
    await rm(teil, { force: true })
    schon = 0
  }
  melden(schon)
  if (schon < t.bytes) {
    const kopf: Record<string, string> = { 'User-Agent': USER_AGENT }
    if (schon > 0) {
      kopf.Range = `bytes=${schon}-`
    }
    const a = await fetch(t.url, { headers: kopf, signal })
    if (!a.ok || !a.body) {
      throw new Error(`Download antwortet mit ${a.status}`)
    }
    if (a.status !== 206) {
      schon = 0 // der Server fängt von vorn an
    }
    const datei = await open(teil, schon > 0 ? 'a' : 'w')
    try {
      for await (const stueck of a.body as unknown as AsyncIterable<Uint8Array>) {
        await datei.writeFile(stueck)
        schon += stueck.length
        melden(schon)
      }
    } finally {
      await datei.close()
    }
    if (schon < t.bytes) {
      throw new Error('Der Download wurde unterbrochen. Beim nächsten Mal geht es da weiter.')
    }
  }
  if ((await pruefsumme(teil)) !== t.sha256) {
    await rm(teil, { force: true })
    throw new Error('Eine Datei kam kaputt an. Drück nochmal auf Laden.')
  }
}

function auspacken(zip: string, ziel: string): Promise<void> {
  // Windows 10 und 11 bringen tar mit, das kann auch zip
  const [befehl, args] =
    process.platform === 'win32'
      ? [join(process.env.SystemRoot ?? 'C:\\Windows', 'System32', 'tar.exe'), ['-xf', zip, '-C', ziel]]
      : ['unzip', ['-qo', zip, '-d', ziel]]
  return new Promise((ja, nein) => {
    const p = spawn(befehl, args, { stdio: 'ignore', windowsHide: true })
    p.on('error', nein)
    p.on('exit', (code) => (code === 0 ? ja() : nein(new Error('Das Programm lässt sich nicht auspacken.'))))
  })
}

/** Lädt alles, was noch fehlt. Erst nach der Prüfung bekommt eine Datei ihren richtigen Namen. */
export async function bildKiLaden(
  ordner: string,
  melden: (fertig: number, gesamt: number) => void,
  signal?: AbortSignal,
  teile = TEILE
): Promise<void> {
  const gesamt = teile.reduce((s, t) => s + t.bytes, 0)
  await mkdir(join(ordner, 'modelle'), { recursive: true })
  const platz = await statfs(ordner).then((s) => s.bavail * s.bsize, () => Infinity)
  let fehlt = 0
  for (const t of teile) {
    if (!(await da(zielVon(ordner, t)))) {
      fehlt += t.bytes - (await stat(join(ordner, `${t.name}.teil`)).then((s) => s.size, () => 0))
    }
  }
  if (platz < fehlt + 1e9) {
    throw new Error(`Zu wenig Platz: Es fehlen noch ${Math.ceil((fehlt + 1e9 - platz) / 1e9)} GB auf der Festplatte.`)
  }
  let fertig = 0
  for (const t of teile) {
    const ziel = zielVon(ordner, t)
    if (!(await da(ziel))) {
      const teil = join(ordner, `${t.name}.teil`)
      await holen(t, teil, (b) => melden(fertig + b, gesamt), signal)
      if (t.name === 'programm') {
        const neu = join(ordner, 'programm.neu')
        await rm(neu, { recursive: true, force: true })
        await mkdir(neu, { recursive: true })
        await auspacken(teil, neu)
        await chmod(join(neu, PROGRAMM), 0o755)
        await rm(dirname(ziel), { recursive: true, force: true })
        await rename(neu, dirname(ziel))
        await rm(teil, { force: true })
      } else {
        await rename(teil, ziel)
      }
    }
    fertig += t.bytes
    melden(fertig, gesamt)
  }
}

export async function bildKiLoeschen(ordner: string): Promise<void> {
  await rm(ordner, { recursive: true, force: true })
}
