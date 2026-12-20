// Tests für die Microsoft-Anmeldung. Statt echter Server antwortet ein nachgebautes fetch,
// so lassen sich alle Fehlerfälle prüfen, ohne Konto und ohne Mojang-Freigabe.
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { aufCodeWarten, erneuern, geraeteCodeStarten, KontoFehler, minecraftAnmelden } from '../src/main/kern/konto'

type Antwort = { status: number; body: unknown }
type Regel = (url: string, init: RequestInit) => Antwort | undefined

const echtesFetch = globalThis.fetch

/** Ersetzt fetch: jede URL bekommt die erste passende Antwort. Merkt sich alle Anfragen. */
function nachbauen(regeln: Regel[]): { url: string; body: string }[] {
  const anfragen: { url: string; body: string }[] = []
  globalThis.fetch = (async (eingabe: string | URL | Request, init: RequestInit = {}) => {
    const url = String(eingabe)
    anfragen.push({ url, body: String(init.body ?? '') })
    for (const r of regeln) {
      const a = r(url, init)
      if (a) {
        return new Response(JSON.stringify(a.body), { status: a.status, headers: { 'Content-Type': 'application/json' } })
      }
    }
    throw new Error(`Unerwartete Anfrage: ${url}`)
  }) as typeof fetch
  return anfragen
}

test.afterEach(() => {
  globalThis.fetch = echtesFetch
})

const XBL: Regel = (u) =>
  u.includes('user.auth.xboxlive.com') ? { status: 200, body: { Token: 'xbl-token', DisplayClaims: { xui: [{ uhs: 'uhs1' }] } } } : undefined
const XSTS_OK: Regel = (u) =>
  u.includes('xsts.auth.xboxlive.com')
    ? { status: 200, body: { Token: 'xsts-token', DisplayClaims: { xui: [{ uhs: 'uhs1', xid: '2535' }] } } }
    : undefined
const MC_OK: Regel = (u) =>
  u.includes('login_with_xbox') ? { status: 200, body: { access_token: 'mc-token', expires_in: 86400 } } : undefined
const PROFIL_OK: Regel = (u) =>
  u.endsWith('/minecraft/profile') ? { status: 200, body: { id: 'abc123', name: 'Steve' } } : undefined

test('ganze Anmeldung klappt: Konto mit Name, UUID, Token und xuid', async () => {
  const anfragen = nachbauen([XBL, XSTS_OK, MC_OK, PROFIL_OK])
  const konto = await minecraftAnmelden('ms-token')
  assert.equal(konto.name, 'Steve')
  assert.equal(konto.uuid, 'abc123')
  assert.equal(konto.mcToken, 'mc-token')
  assert.equal(konto.xuid, '2535')
  assert.ok(konto.ablauf > Date.now() + 80000 * 1000)
  // Das Microsoft-Token geht an Xbox, das Xbox-Token an Minecraft
  assert.match(anfragen[0].body, /"RpsTicket":"d=ms-token"/)
  assert.match(anfragen[2].body, /XBL3\.0 x=uhs1;xsts-token/)
})

test('Mojang hat den Launcher nicht freigegeben (403) → verständliche Meldung', async () => {
  nachbauen([XBL, XSTS_OK, (u) => (u.includes('login_with_xbox') ? { status: 403, body: {} } : undefined)])
  await assert.rejects(minecraftAnmelden('ms'), (f: Error) => f instanceof KontoFehler && /noch nicht freigegeben/.test(f.message))
})

test('Kinderkonto (XErr 2148916238) → Hinweis auf Microsoft-Familie', async () => {
  nachbauen([XBL, (u) => (u.includes('xsts') ? { status: 401, body: { XErr: 2148916238 } } : undefined)])
  await assert.rejects(minecraftAnmelden('ms'), /Kinderkonto/)
})

test('Kein Xbox-Profil (XErr 2148916233)', async () => {
  nachbauen([XBL, (u) => (u.includes('xsts') ? { status: 401, body: { XErr: 2148916233 } } : undefined)])
  await assert.rejects(minecraftAnmelden('ms'), /kein Xbox-Profil/)
})

test('Minecraft nicht gekauft (Profil 404)', async () => {
  nachbauen([XBL, XSTS_OK, MC_OK, (u) => (u.endsWith('/minecraft/profile') ? { status: 404, body: {} } : undefined)])
  await assert.rejects(minecraftAnmelden('ms'), /nicht gekauft/)
})

test('Geräte-Code ohne App-ID → Hinweis auf Einstellungen, ohne Anfrage', async () => {
  const anfragen = nachbauen([])
  await assert.rejects(geraeteCodeStarten(''), /Azure-App-ID/)
  assert.equal(anfragen.length, 0)
})

test('Unbekannte App-ID (AADSTS700016) → kurze deutsche Meldung', async () => {
  nachbauen([
    (u) =>
      u.endsWith('/devicecode')
        ? { status: 400, body: { error: 'unauthorized_client', error_description: 'AADSTS700016: Application with identifier x was not found.\r\nTrace ID: 1' } }
        : undefined
  ])
  await assert.rejects(geraeteCodeStarten('id'), /gibt es bei Microsoft nicht/)
})

test('Warten auf den Code: erst "pending", dann Tokens', async () => {
  let runde = 0
  nachbauen([
    (u) => {
      if (!u.endsWith('/token')) return undefined
      runde++
      return runde < 2
        ? { status: 400, body: { error: 'authorization_pending' } }
        : { status: 200, body: { access_token: 'a', refresh_token: 'r' } }
    }
  ])
  const code = { device_code: 'd', user_code: 'ABCD', verification_uri: 'https://microsoft.com/link', expires_in: 30, interval: 1, message: '' }
  const tokens = await aufCodeWarten('id', code)
  assert.equal(tokens.refresh_token, 'r')
  assert.equal(runde, 2)
})

test('Warten auf den Code: abgelehnt', async () => {
  nachbauen([(u) => (u.endsWith('/token') ? { status: 400, body: { error: 'authorization_declined' } } : undefined)])
  const code = { device_code: 'd', user_code: 'X', verification_uri: '', expires_in: 30, interval: 1, message: '' }
  await assert.rejects(aufCodeWarten('id', code), /abgelehnt/)
})

test('Warten auf den Code: abbrechen', async () => {
  nachbauen([(u) => (u.endsWith('/token') ? { status: 400, body: { error: 'authorization_pending' } } : undefined)])
  const code = { device_code: 'd', user_code: 'X', verification_uri: '', expires_in: 30, interval: 1, message: '' }
  const ab = new AbortController()
  setTimeout(() => ab.abort(), 200)
  await assert.rejects(aufCodeWarten('id', code, ab.signal), /abgebrochen/)
})

test('Erneuern mit abgelaufenem Refresh-Token → neu anmelden', async () => {
  nachbauen([(u) => (u.endsWith('/token') ? { status: 400, body: { error: 'invalid_grant' } } : undefined)])
  await assert.rejects(erneuern('id', 'alt'), /neu anmelden/)
})
