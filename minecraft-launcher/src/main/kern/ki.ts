import { spawn } from 'child_process'
import { access } from 'fs/promises'
import { delimiter, join } from 'path'

/** Hier läuft Ollama auf dem eigenen PC. Dieselbe Adresse benutzt „!ki“ im Saskia Client. */
export const OLLAMA = 'http://127.0.0.1:11434'

/** Zur Auswahl im Launcher. Größe = Download ungefähr, einmalig. */
export const MODELLE = [
  { name: 'qwen3:4b', titel: 'Klein', text: 'ab 4 GB Grafikspeicher', gb: 2.5 },
  { name: 'qwen3:8b', titel: 'Mittel', text: 'ab 8 GB Grafikspeicher', gb: 5.2 },
  { name: 'qwen3:14b', titel: 'Groß', text: 'ab 12 GB Grafikspeicher, antwortet am besten', gb: 9.3 }
] as const

export interface KiStand {
  /** Antwortet Ollama? */
  laeuft: boolean
  /** Ist das Programm Ollama installiert? */
  installiert: boolean
  /** Welche Modelle schon da sind. Sie gehören Ollama und bleiben bei Updates liegen. */
  modelle: string[]
}

/** Alle Stellen, an denen Ollama normalerweise liegt. */
export function ollamaOrte(plattform: string, env: Record<string, string | undefined>): string[] {
  const win = plattform === 'win32'
  const name = win ? 'ollama.exe' : 'ollama'
  const orte: string[] = []
  if (win && env.LOCALAPPDATA) {
    orte.push(join(env.LOCALAPPDATA, 'Programs', 'Ollama', name))
  }
  if (!win) {
    orte.push('/opt/homebrew/bin/ollama', '/usr/local/bin/ollama', '/usr/bin/ollama', '/Applications/Ollama.app/Contents/Resources/ollama')
  }
  for (const p of (env.PATH ?? env.Path ?? '').split(delimiter)) {
    if (p) {
      orte.push(join(p, name))
    }
  }
  return orte
}

export async function ollamaProgramm(orte = ollamaOrte(process.platform, process.env)): Promise<string | null> {
  for (const o of orte) {
    try {
      await access(o)
      return o
    } catch {
      // hier nicht
    }
  }
  return null
}

async function modelle(basis: string): Promise<string[] | null> {
  try {
    const a = await fetch(`${basis}/api/tags`, { signal: AbortSignal.timeout(2500) })
    if (!a.ok) {
      return null
    }
    const daten = (await a.json()) as { models?: { name: string }[] }
    return (daten.models ?? []).map((m) => m.name).sort()
  } catch {
    return null
  }
}

export async function kiStand(basis = OLLAMA, orte?: string[]): Promise<KiStand> {
  const [liste, programm] = await Promise.all([modelle(basis), ollamaProgramm(orte)])
  return { laeuft: liste !== null, installiert: liste !== null || programm !== null, modelle: liste ?? [] }
}

/** Startet Ollama im Hintergrund, falls es installiert ist und noch nicht läuft. */
export async function kiStarten(basis = OLLAMA, orte?: string[], sekunden = 20): Promise<KiStand> {
  const stand = await kiStand(basis, orte)
  if (stand.laeuft || !stand.installiert) {
    return stand
  }
  const programm = await ollamaProgramm(orte)
  if (!programm) {
    return stand
  }
  const prozess = spawn(programm, ['serve'], { detached: true, stdio: 'ignore', windowsHide: true })
  prozess.on('error', () => undefined)
  prozess.unref()
  for (let i = 0; i < sekunden * 2; i++) {
    await new Promise((r) => setTimeout(r, 500))
    const jetzt = await modelle(basis)
    if (jetzt) {
      return { laeuft: true, installiert: true, modelle: jetzt }
    }
  }
  return stand
}

/** Lädt ein Modell (nur die aus der Auswahl). Schon geladene Teile lädt Ollama nicht noch einmal. */
export async function modellLaden(
  name: string,
  melden: (fertig: number, gesamt: number) => void,
  signal?: AbortSignal,
  basis = OLLAMA
): Promise<void> {
  if (!MODELLE.some((m) => m.name === name)) {
    throw new Error('Dieses Modell steht nicht zur Auswahl.')
  }
  const antwort = await fetch(`${basis}/api/pull`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ model: name }),
    signal
  })
  if (!antwort.ok || !antwort.body) {
    throw new Error(`Ollama antwortet mit ${antwort.status}`)
  }
  const teile = new Map<string, { fertig: number; gesamt: number }>()
  const leser = antwort.body.getReader()
  const text = new TextDecoder()
  let rest = ''
  let geschafft = false
  const zeile = (z: string): void => {
    if (!z.trim()) {
      return
    }
    const d = JSON.parse(z) as { status?: string; error?: string; digest?: string; total?: number; completed?: number }
    if (d.error) {
      throw new Error(`Ollama: ${d.error}`)
    }
    if (d.status === 'success') {
      geschafft = true
    }
    if (d.digest && d.total) {
      teile.set(d.digest, { fertig: d.completed ?? 0, gesamt: d.total })
      let f = 0
      let g = 0
      for (const t of teile.values()) {
        f += t.fertig
        g += t.gesamt
      }
      melden(f, g)
    }
  }
  for (;;) {
    const { done, value } = await leser.read()
    rest += done ? text.decode() : text.decode(value, { stream: true })
    const zeilen = rest.split('\n')
    rest = zeilen.pop() ?? ''
    zeilen.forEach(zeile)
    if (done) {
      break
    }
  }
  zeile(rest)
  if (!geschafft) {
    throw new Error('Der Download wurde unterbrochen. Beim nächsten Mal geht es da weiter.')
  }
}
