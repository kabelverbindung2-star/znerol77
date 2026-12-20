import { USER_AGENT } from './netz'

/**
 * Microsoft-Anmeldung für Minecraft (Geräte-Code: Code auf microsoft.com/link eingeben).
 * Ablauf: Microsoft → Xbox Live → XSTS → Minecraft-Dienste.
 * Dafür braucht der Launcher eine eigene Azure-App-ID, die Mojang freigegeben hat.
 */

const MS = 'https://login.microsoftonline.com/consumers/oauth2/v2.0'
const SCOPE = 'XboxLive.signin offline_access'

export interface GeraeteCode {
  device_code: string
  user_code: string
  verification_uri: string
  expires_in: number
  interval: number
  message: string
}

export interface MsTokens {
  access_token: string
  refresh_token: string
}

export interface Konto {
  name: string
  uuid: string
  xuid: string
  mcToken: string
  /** Zeitpunkt (ms), ab dem das Minecraft-Token abgelaufen ist */
  ablauf: number
}

/** Fehler mit einer Erklärung, die man im Launcher zeigen kann. */
export class KontoFehler extends Error {}

async function formular<T>(url: string, felder: Record<string, string>, signal?: AbortSignal): Promise<{ status: number; daten: T }> {
  const antwort = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded', 'User-Agent': USER_AGENT },
    body: new URLSearchParams(felder),
    signal
  })
  return { status: antwort.status, daten: (await antwort.json().catch(() => ({}))) as T }
}

async function jsonPost<T>(url: string, body: unknown, signal?: AbortSignal): Promise<{ status: number; daten: T }> {
  const antwort = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Accept: 'application/json', 'User-Agent': USER_AGENT },
    body: JSON.stringify(body),
    signal
  })
  return { status: antwort.status, daten: (await antwort.json().catch(() => ({}))) as T }
}

export async function geraeteCodeStarten(clientId: string, signal?: AbortSignal): Promise<GeraeteCode> {
  if (!clientId) {
    throw new KontoFehler('Es ist noch keine Azure-App-ID eingetragen (Einstellungen).')
  }
  const { status, daten } = await formular<GeraeteCode & { error_description?: string }>(
    `${MS}/devicecode`,
    { client_id: clientId, scope: SCOPE },
    signal
  )
  if (status !== 200) {
    throw new KontoFehler(microsoftFehler(daten.error_description ?? String(status)))
  }
  return daten
}

/** Kurze deutsche Erklärung für die häufigsten Microsoft-Fehler (AADSTS-Nummern). */
function microsoftFehler(text: string): string {
  const nummer = /AADSTS(\d+)/.exec(text)?.[1]
  switch (nummer) {
    case '700016':
      return 'Diese Azure-App-ID gibt es bei Microsoft nicht. Prüf die Nummer in den Einstellungen.'
    case '7000218':
    case '70002':
      return 'Im Azure-Portal bei der App „Öffentliche Clientflows zulassen“ einschalten (Authentifizierung).'
    case '50059':
    case '9002331':
      return 'Die Azure-App muss „Persönliche Microsoft-Konten“ erlauben (Unterstützte Kontotypen).'
    case '65001':
      return 'Du musst der App bei der Anmeldung erst zustimmen.'
    default:
      return `Microsoft-Fehler: ${text.split(/\r?\n|Trace ID/)[0].trim()}`
  }
}

/** Pause, die beim Abbrechen sofort endet. */
function warten(ms: number, signal?: AbortSignal): Promise<void> {
  return new Promise((fertig) => {
    if (signal?.aborted) {
      fertig()
      return
    }
    const uhr = setTimeout(fertig, ms)
    signal?.addEventListener(
      'abort',
      () => {
        clearTimeout(uhr)
        fertig()
      },
      { once: true }
    )
  })
}

/** Wartet, bis der Code auf der Microsoft-Seite eingegeben wurde. */
export async function aufCodeWarten(clientId: string, code: GeraeteCode, signal?: AbortSignal): Promise<MsTokens> {
  let pause = Math.max(code.interval, 1) * 1000
  const ende = Date.now() + code.expires_in * 1000
  while (Date.now() < ende) {
    await warten(pause, signal)
    if (signal?.aborted) {
      throw new KontoFehler('Anmeldung abgebrochen.')
    }
    const { status, daten } = await formular<MsTokens & { error?: string; error_description?: string }>(
      `${MS}/token`,
      { grant_type: 'urn:ietf:params:oauth:grant-type:device_code', client_id: clientId, device_code: code.device_code },
      signal
    )
    if (status === 200) {
      return daten
    }
    if (daten.error === 'authorization_pending') {
      continue
    }
    if (daten.error === 'slow_down') {
      pause += 5000
      continue
    }
    if (daten.error === 'authorization_declined') {
      throw new KontoFehler('Die Anmeldung wurde abgelehnt.')
    }
    if (daten.error === 'expired_token') {
      break
    }
    throw new KontoFehler(microsoftFehler(daten.error_description ?? daten.error ?? String(status)))
  }
  throw new KontoFehler('Der Code ist abgelaufen. Bitte nochmal anmelden.')
}

export async function erneuern(clientId: string, refreshToken: string, signal?: AbortSignal): Promise<MsTokens> {
  const { status, daten } = await formular<MsTokens & { error_description?: string }>(
    `${MS}/token`,
    { grant_type: 'refresh_token', client_id: clientId, refresh_token: refreshToken, scope: SCOPE },
    signal
  )
  if (status !== 200) {
    throw new KontoFehler('Die Anmeldung ist abgelaufen. Bitte neu anmelden.')
  }
  return daten
}

const XERR: Record<string, string> = {
  '2148916233': 'Dieses Microsoft-Konto hat noch kein Xbox-Profil. Melde dich einmal auf xbox.com an.',
  '2148916235': 'Xbox Live ist in deinem Land nicht verfügbar.',
  '2148916236': 'Das Konto muss erst eine Altersprüfung machen (Südkorea).',
  '2148916237': 'Das Konto muss erst eine Altersprüfung machen (Südkorea).',
  '2148916238':
    'Das ist ein Kinderkonto. Ein Erwachsener muss es in der Microsoft-Familie erlauben (family.microsoft.com).'
}

/** Vom Microsoft-Token zum Minecraft-Token und Spielerprofil. */
export async function minecraftAnmelden(msToken: string, signal?: AbortSignal): Promise<Konto> {
  const xbl = await jsonPost<{ Token: string; DisplayClaims: { xui: { uhs: string }[] } }>(
    'https://user.auth.xboxlive.com/user/authenticate',
    {
      Properties: { AuthMethod: 'RPS', SiteName: 'user.auth.xboxlive.com', RpsTicket: `d=${msToken}` },
      RelyingParty: 'http://auth.xboxlive.com',
      TokenType: 'JWT'
    },
    signal
  )
  if (xbl.status !== 200) {
    throw new KontoFehler(`Xbox-Anmeldung fehlgeschlagen (${xbl.status}).`)
  }

  const xsts = await jsonPost<{ Token: string; XErr?: number; DisplayClaims: { xui: { uhs: string; xid?: string }[] } }>(
    'https://xsts.auth.xboxlive.com/xsts/authorize',
    {
      Properties: { SandboxId: 'RETAIL', UserTokens: [xbl.daten.Token] },
      RelyingParty: 'rp://api.minecraftservices.com/',
      TokenType: 'JWT'
    },
    signal
  )
  if (xsts.status !== 200) {
    const code = String(xsts.daten.XErr ?? '')
    throw new KontoFehler(XERR[code] ?? `Xbox-Freigabe fehlgeschlagen (${xsts.status} ${code}).`)
  }
  const uhs = xsts.daten.DisplayClaims.xui[0].uhs

  const mc = await jsonPost<{ access_token: string; expires_in: number }>(
    'https://api.minecraftservices.com/authentication/login_with_xbox',
    { identityToken: `XBL3.0 x=${uhs};${xsts.daten.Token}` },
    signal
  )
  if (mc.status === 403) {
    throw new KontoFehler(
      'Mojang hat diesen Launcher (die Azure-App-ID) noch nicht freigegeben. Bis dahin: „Über offiziellen Launcher spielen“.'
    )
  }
  if (mc.status !== 200) {
    throw new KontoFehler(`Minecraft-Anmeldung fehlgeschlagen (${mc.status}).`)
  }

  const profil = await fetch('https://api.minecraftservices.com/minecraft/profile', {
    headers: { Authorization: `Bearer ${mc.daten.access_token}`, 'User-Agent': USER_AGENT },
    signal
  })
  if (profil.status === 404) {
    throw new KontoFehler('Auf diesem Konto ist Minecraft Java nicht gekauft (oder es wurde noch kein Name gewählt).')
  }
  if (!profil.ok) {
    throw new KontoFehler(`Profil konnte nicht geladen werden (${profil.status}).`)
  }
  const p = (await profil.json()) as { id: string; name: string }
  return {
    name: p.name,
    uuid: p.id,
    xuid: xsts.daten.DisplayClaims.xui[0].xid ?? '0',
    mcToken: mc.daten.access_token,
    ablauf: Date.now() + (mc.daten.expires_in - 60) * 1000
  }
}
