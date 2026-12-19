import { release } from 'os'

/** Eine Regel aus den Versionsdateien von Mojang. */
export interface Regel {
  action: 'allow' | 'disallow'
  os?: { name?: string; arch?: string; version?: string; versionRange?: { min?: string; max?: string } }
  features?: Record<string, boolean>
}

export type Merkmale = Record<string, boolean>

export function osName(): string {
  switch (process.platform) {
    case 'win32':
      return 'windows'
    case 'darwin':
      return 'osx'
    default:
      return 'linux'
  }
}

function versionVergleich(a: string, b: string): number {
  const x = a.split('.').map((t) => parseInt(t, 10) || 0)
  const y = b.split('.').map((t) => parseInt(t, 10) || 0)
  for (let i = 0; i < Math.max(x.length, y.length); i++) {
    const d = (x[i] ?? 0) - (y[i] ?? 0)
    if (d !== 0) {
      return d
    }
  }
  return 0
}

function osPasst(os: NonNullable<Regel['os']>): boolean {
  if (os.name && os.name !== osName()) {
    return false
  }
  if (os.arch) {
    const arch = process.arch === 'ia32' ? 'x86' : process.arch
    if (os.arch !== arch) {
      return false
    }
  }
  const sys = release()
  if (os.version && !new RegExp(os.version).test(sys)) {
    return false
  }
  if (os.versionRange) {
    if (os.versionRange.min && versionVergleich(sys, os.versionRange.min) < 0) {
      return false
    }
    if (os.versionRange.max && versionVergleich(sys, os.versionRange.max) > 0) {
      return false
    }
  }
  return true
}

/** Ohne Regeln ist alles erlaubt. Mit Regeln entscheidet die letzte, die passt. */
export function erlaubt(regeln: Regel[] | undefined, merkmale: Merkmale = {}): boolean {
  if (!regeln || regeln.length === 0) {
    return true
  }
  let ok = false
  for (const r of regeln) {
    let passt = true
    if (r.os && !osPasst(r.os)) {
      passt = false
    }
    if (r.features) {
      for (const [name, wert] of Object.entries(r.features)) {
        if ((merkmale[name] ?? false) !== wert) {
          passt = false
        }
      }
    }
    if (passt) {
      ok = r.action === 'allow'
    }
  }
  return ok
}
