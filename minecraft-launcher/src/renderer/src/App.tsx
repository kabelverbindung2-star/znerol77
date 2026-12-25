import { useCallback, useEffect, useRef, useState, type CSSProperties, type ReactNode } from 'react'
import block from './bilder/block.png'

interface Einstellungen {
  ramMb: number
  clientId: string
  direktWelt: string
  launcherSchliessen: boolean
  autoKlick: boolean
  direktSpielen: boolean
  kiMitstarten: boolean
  spielzeitMin: number
}

interface Zustand {
  einstellungen: Einstellungen
  konto: { name: string; uuid: string } | null
  mc: string
  version: string
  basis: string
  laeuft: boolean
  beschaeftigt: boolean
  verschluesselung: boolean
  ramGesamtMb: number
  system: string
  modVersion: string
}

interface Status {
  schritt: string
  fertig: number
  gesamt: number
}

interface WeltInfo {
  name: string
  bild: string
  zuletzt: number
  groesse: number
}

interface Treffer {
  id: string
  slug: string
  titel: string
  text: string
  bild: string
  downloads: number
  autor: string
}

interface Antwort {
  ok: boolean
  fehler?: string
  gestartet?: boolean
  zustand?: Zustand
}

// Dieselben Farben wie „Menü-Farbe“ im Saskia Client (Werte in stil.css)
const FARBEN: [string, string, string, string][] = [
  ['violett', 'Violett', '139, 92, 246', '34, 211, 238'],
  ['blau', 'Blau', '59, 130, 246', '56, 189, 248'],
  ['gruen', 'Grün', '22, 163, 74', '163, 230, 53'],
  ['gold', 'Gold', '217, 119, 6', '250, 204, 21'],
  ['rosa', 'Rosa', '219, 39, 119', '251, 113, 133'],
  ['rot', 'Rot', '220, 38, 38', '251, 146, 60']
]

function farbeLesen(): string {
  const f = localStorage.getItem('farbe') ?? 'violett'
  return FARBEN.some(([id]) => id === f) ? f : 'violett'
}

function farbeSetzen(id: string): void {
  localStorage.setItem('farbe', id)
  document.documentElement.dataset.farbe = id
}

document.documentElement.dataset.farbe = farbeLesen()

type Seite = 'spielen' | 'welten' | 'mods' | 'ki' | 'konto' | 'einstellungen'

const l = window.launcher

// ------------------------------------------------------------------ kleine Symbole (SVG)

function dauerText(minuten: number): string {
  const m = Math.max(0, Math.round(minuten))
  if (m < 60) {
    return `${m} Min`
  }
  const h = Math.floor(m / 60)
  return m % 60 ? `${h} Std ${m % 60} Min` : `${h} Std`
}

function zahl(n: number): string {
  return n >= 1e6 ? `${(n / 1e6).toFixed(1).replace('.0', '')} Mio` : n >= 1e3 ? `${Math.round(n / 1e3)} Tsd` : String(n)
}

function groesse(bytes: number): string {
  return bytes >= 1024 ** 3 ? `${(bytes / 1024 ** 3).toFixed(1)} GB` : `${Math.max(1, Math.round(bytes / 1024 ** 2))} MB`
}

function wann(ms: number): string {
  const tage = Math.floor((Date.now() - ms) / 86_400_000)
  if (tage <= 0) {
    return `heute, ${new Date(ms).toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' })}`
  }
  return tage === 1 ? 'gestern' : tage < 30 ? `vor ${tage} Tagen` : new Date(ms).toLocaleDateString('de-DE')
}

function Symbol({ name }: { name: Seite | 'ordner' | 'pfeil' | 'uhr' | 'code' | 'bild' }): JSX.Element {
  const pfade: Record<string, ReactNode> = {
    spielen: <path d="M8 5v14l11-7z" />,
    welten: (
      <>
        <circle cx="12" cy="12" r="9" fill="none" strokeWidth="2" stroke="currentColor" />
        <path d="M3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18" fill="none" strokeWidth="2" stroke="currentColor" />
      </>
    ),
    mods: <path d="M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z" />,
    ki: <path d="M4 5h16v11H11l-4 4v-4H4zM8 9.4h2v2.2H8zM14 9.4h2v2.2h-2z" fillRule="evenodd" />,
    konto: (
      <>
        <circle cx="12" cy="8" r="4" />
        <path d="M4 21c0-4.4 3.6-7 8-7s8 2.6 8 7z" />
      </>
    ),
    einstellungen: (
      <path d="M12 8.5a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7zm9 4.7v-2.4l-2.6-.6a7 7 0 0 0-.7-1.6l1.4-2.3-1.7-1.7-2.3 1.4a7 7 0 0 0-1.6-.7L13.2 3h-2.4l-.6 2.6a7 7 0 0 0-1.6.7L6.3 4.9 4.6 6.6 6 8.9a7 7 0 0 0-.7 1.6L3 10.8v2.4l2.6.6c.2.6.4 1.1.7 1.6l-1.4 2.3 1.7 1.7 2.3-1.4c.5.3 1 .5 1.6.7l.6 2.6h2.4l.6-2.6c.6-.2 1.1-.4 1.6-.7l2.3 1.4 1.7-1.7-1.4-2.3c.3-.5.5-1 .7-1.6z" />
    ),
    ordner: <path d="M3 6h7l2 2h9v11H3z" />,
    uhr: (
      <>
        <circle cx="12" cy="12" r="9" fill="none" strokeWidth="2" stroke="currentColor" />
        <path d="M12 7v5l3 2" fill="none" strokeWidth="2" strokeLinecap="round" stroke="currentColor" />
      </>
    ),
    code: <path d="M8 7l-5 5 5 5M16 7l5 5-5 5" fill="none" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" stroke="currentColor" />,
    bild: (
      <>
        <rect x="3" y="5" width="18" height="14" rx="3" fill="none" strokeWidth="2" stroke="currentColor" />
        <circle cx="9" cy="10" r="1.8" />
        <path d="M5 17l5-4 3 2 3-3 3 3" fill="none" strokeWidth="2" strokeLinejoin="round" stroke="currentColor" />
      </>
    ),
    pfeil: <path d="M5 12h12M13 7l5 5-5 5" fill="none" strokeWidth="2" stroke="currentColor" />
  }
  return (
    <svg className="symbol" viewBox="0 0 24 24" fill="currentColor" aria-hidden>
      {pfade[name]}
    </svg>
  )
}

// Sulfat-Ion als schwebendes Molekül: S in der Mitte, vier O drumherum
function Molekuel(): JSX.Element {
  const o: [number, number, number][] = [
    [150, 38, 24],
    [48, 186, 24],
    [252, 186, 24],
    [150, 246, 30]
  ]
  return (
    <div className="molekuel" aria-hidden>
      <svg viewBox="0 0 300 300">
        <defs>
          <radialGradient id="kugelS" cx="35%" cy="30%" r="75%">
            <stop offset="0%" stopColor="#ffffff" />
            <stop offset="50%" style={{ stopColor: 'color-mix(in srgb, rgb(var(--a)) 45%, white)' }} />
            <stop offset="100%" style={{ stopColor: 'color-mix(in srgb, rgb(var(--a)) 80%, black)' }} />
          </radialGradient>
          <radialGradient id="kugelO" cx="35%" cy="30%" r="75%">
            <stop offset="0%" stopColor="#ffffff" />
            <stop offset="55%" style={{ stopColor: 'color-mix(in srgb, rgb(var(--b)) 45%, white)' }} />
            <stop offset="100%" style={{ stopColor: 'color-mix(in srgb, rgb(var(--b)) 55%, black)' }} />
          </radialGradient>
          <filter id="leuchten" x="-50%" y="-50%" width="200%" height="200%">
            <feGaussianBlur stdDeviation="8" />
          </filter>
        </defs>
        <g className="bahn">
          <ellipse cx="150" cy="150" rx="140" ry="52" fill="none" stroke="rgba(255,255,255,0.10)" />
          <circle cx="290" cy="150" r="3" style={{ fill: 'rgb(var(--b))' }} />
        </g>
        <g className="bahn2">
          <ellipse cx="150" cy="150" rx="60" ry="138" fill="none" stroke="rgba(255,255,255,0.07)" />
          <circle cx="150" cy="12" r="2.5" style={{ fill: 'rgb(var(--a))' }} />
        </g>
        {o.map(([x, y], i) => (
          <g key={i} stroke="rgba(255,255,255,0.55)" strokeWidth="3" strokeLinecap="round">
            <line x1="150" y1="140" x2={x} y2={y} />
            {i < 2 && <line x1={150 + 8} y1={140 + 4} x2={x + 8} y2={y + 4} strokeWidth="2" opacity="0.6" />}
          </g>
        ))}
        <circle cx="150" cy="140" r="44" style={{ fill: 'rgb(var(--a))' }} opacity="0.5" filter="url(#leuchten)" />
        <circle cx="150" cy="140" r="34" fill="url(#kugelS)" />
        <text x="150" y="150" textAnchor="middle" fontSize="28" fontWeight="800" fill="#15151c">S</text>
        {o.map(([x, y, r], i) => (
          <g key={i}>
            <circle cx={x} cy={y} r={r} fill="url(#kugelO)" />
            <text x={x} y={y + 8} textAnchor="middle" fontSize="22" fontWeight="800" fill="#15151c">O</text>
          </g>
        ))}
        <text x="196" y="44" fontSize="24" fontWeight="800" fill="#e4e4e7">2−</text>
      </svg>
    </div>
  )
}

// ------------------------------------------------------------------ App

export default function App(): JSX.Element {
  const [zustand, setZustand] = useState<Zustand | null>(null)
  const [seite, setSeite] = useState<Seite>('spielen')
  const [status, setStatus] = useState<Status | null>(null)
  const [fehler, setFehler] = useState<string | null>(null)
  const [hinweis, setHinweis] = useState<string | null>(null)
  const [modNeu, setModNeu] = useState<string | null>(null)
  const [laeuft, setLaeuft] = useState(false)
  const [arbeitet, setArbeitet] = useState(false)
  const [log, setLog] = useState<string[]>([])
  const [code, setCode] = useState<{ code: string; adresse: string } | null>(null)
  const [meldetAn, setMeldetAn] = useState(false)

  const neuLaden = useCallback(async () => {
    const z = (await l.zustand()) as Zustand
    setZustand(z)
    setLaeuft(z.laeuft)
  }, [])

  useEffect(() => {
    void neuLaden()
    const weg = [
      l.beiStatus((s) => setStatus(s as Status)),
      l.beiLog((z) => setLog((alt) => [...alt.slice(-400), z])),
      l.beiSpiel((s) => {
        const { laeuft: an, code: ende, grund, zustand: z } = s as {
          laeuft: boolean
          code?: number
          grund?: string | null
          zustand?: Zustand
        }
        setLaeuft(an)
        if (z) {
          setZustand(z)
        }
        if (!an) {
          setStatus(null)
          if (ende && ende !== 0) {
            setFehler(
              grund
                ? `Minecraft ist abgestürzt. Wahrscheinlicher Grund: ${grund}`
                : `Minecraft wurde mit Fehler ${ende} beendet. Unten im Protokoll steht, was passiert ist.`
            )
          }
        }
      }),
      l.beiCode((c) => setCode(c as { code: string; adresse: string })),
      l.beiModNeu((s) => {
        const { version, zustand: z } = s as { version: string; zustand: Zustand }
        setZustand(z)
        setModNeu(
          z.laeuft
            ? `Neue Mod ${version} ist da. Mach Minecraft zu und starte neu, dann hast du sie.`
            : `Neue Mod ${version} ist geladen und beim Spielen gleich dabei.`
        )
      })
    ]
    return () => weg.forEach((f) => f())
  }, [neuLaden])

  const spielen = async (): Promise<void> => {
    setFehler(null)
    setHinweis(null)
    setLog([])
    setArbeitet(true)
    const a = (await l.spielen()) as Antwort
    setArbeitet(false)
    if (!a.ok) {
      setStatus(null)
      setFehler(a.fehler ?? 'Unbekannter Fehler')
    }
  }

  const [sucht, setSucht] = useState(false)
  const updates = async (): Promise<void> => {
    setFehler(null)
    setHinweis(null)
    setSucht(true)
    const a = (await l.updates()) as Antwort & { mod?: string | null; launcher?: string | null; modVersion?: string }
    setSucht(false)
    if (!a.ok) {
      setFehler(a.fehler ?? 'Unbekannter Fehler')
    } else if (a.launcher) {
      setHinweis(`Neuer Launcher ${a.launcher} wird geladen. Gleich fragt er, ob er neu starten soll.`)
    } else if (!a.mod) {
      setHinweis(`Alles aktuell: Mod ${a.modVersion}.`)
    }
  }

  const offiziell = async (): Promise<void> => {
    setFehler(null)
    setHinweis(null)
    setArbeitet(true)
    const a = (await l.offiziell()) as Antwort
    setArbeitet(false)
    setStatus(null)
    if (!a.ok) {
      setFehler(a.fehler ?? 'Unbekannter Fehler')
    } else {
      setHinweis(
        a.gestartet
          ? 'Der Minecraft-Launcher öffnet sich, „Saskia Client“ ist ausgewählt. SO₄²⁻ drückt dort gleich selbst auf Spielen – klappt das nicht, drück einfach selbst.'
          : 'Profil eingetragen. Öffne jetzt den Minecraft-Launcher selbst und wähle unten links „Saskia Client“.'
      )
    }
  }

  const anmelden = async (): Promise<void> => {
    setFehler(null)
    setCode(null)
    setMeldetAn(true)
    const a = (await l.anmelden()) as Antwort
    setMeldetAn(false)
    setCode(null)
    if (a.ok && a.zustand) {
      setZustand(a.zustand)
    } else if (!a.ok) {
      setFehler(a.fehler ?? 'Anmeldung fehlgeschlagen')
    }
  }

  // Beim Öffnen direkt spielen (nur einmal pro Start, nur ohne eigene Anmeldung)
  const direktGestartet = useRef(false)
  useEffect(() => {
    if (zustand && !direktGestartet.current) {
      direktGestartet.current = true
      if (zustand.einstellungen.direktSpielen && !zustand.konto) {
        void offiziell()
      }
    }
  }, [zustand])

  if (!zustand) {
    return <div className="laden">Lädt …</div>
  }

  const seiten: [Seite, string][] = [
    ['spielen', 'Spielen'],
    ['welten', 'Welten'],
    ['mods', 'Mods'],
    ['ki', 'KI'],
    ['konto', 'Konto'],
    ['einstellungen', 'Einstellungen']
  ]

  return (
    <div className="app">
      <div className="ziehleiste">SO₄²⁻ Launcher</div>
      <aside className="seite">
        <div className="marke">
          <img className="logo" src={block} alt="" />
          <div>
            <div className="titel">SO₄²⁻</div>
            <div className="version">
              <span className="punkt" />
              v{zustand.version} · Mod {zustand.modVersion}
            </div>
          </div>
        </div>
        <nav>
          {seiten.map(([id, name]) => (
            <button key={id} className={`zeile ${seite === id ? 'aktiv' : ''}`} onClick={() => setSeite(id)}>
              <Symbol name={id} />
              {name}
            </button>
          ))}
        </nav>
        <button className="updates-knopf" disabled={sucht} onClick={() => void updates()}>
          {sucht ? 'Sucht …' : 'Nach Updates suchen'}
        </button>
        <div className="konto-mini" onClick={() => setSeite('konto')}>
          {zustand.konto ? (
            <>
              <div className="kopf">{zustand.konto.name.slice(0, 1).toUpperCase()}</div>
              <div>
                <div>{zustand.konto.name}</div>
                <div className="klein gruen">angemeldet</div>
              </div>
            </>
          ) : (
            <>
              <div className="kopf leer">
                <Symbol name="konto" />
              </div>
              <div>
                <div>Minecraft-Konto</div>
                <div className="klein">über MC-Launcher</div>
              </div>
            </>
          )}
        </div>
      </aside>

      <main className="inhalt">
        {fehler && (
          <div className="meldung rot" onClick={() => setFehler(null)}>
            {fehler}
          </div>
        )}
        {modNeu && (
          <div className="meldung blau" onClick={() => setModNeu(null)}>
            {modNeu}
          </div>
        )}
        {hinweis && (
          <div className="meldung blau" onClick={() => setHinweis(null)}>
            {hinweis}
          </div>
        )}

        {seite === 'spielen' && (
          <Spielen
            zustand={zustand}
            status={status}
            laeuft={laeuft}
            arbeitet={arbeitet}
            log={log}
            spielen={spielen}
            offiziell={offiziell}
            zumKonto={() => setSeite('konto')}
          />
        )}
        {seite === 'welten' && <Welten zustand={zustand} neuLaden={neuLaden} fehler={setFehler} />}
        {seite === 'mods' && <Mods fehler={setFehler} />}
        {seite === 'ki' && <KiSeite zustand={zustand} setZustand={setZustand} fehler={setFehler} />}
        {seite === 'konto' && (
          <KontoSeite
            zustand={zustand}
            code={code}
            meldetAn={meldetAn}
            anmelden={anmelden}
            setZustand={setZustand}
            zuEinstellungen={() => setSeite('einstellungen')}
            spielen={offiziell}
          />
        )}
        {seite === 'einstellungen' && <EinstellungenSeite zustand={zustand} setZustand={setZustand} />}
      </main>
    </div>
  )
}

// ------------------------------------------------------------------ Spielen

function Spielen(p: {
  zustand: Zustand
  status: Status | null
  laeuft: boolean
  arbeitet: boolean
  log: string[]
  spielen: () => void
  offiziell: () => void
  zumKonto: () => void
}): JSX.Element {
  const [logOffen, setLogOffen] = useState(false)
  const logEnde = useRef<HTMLDivElement>(null)
  useEffect(() => {
    logEnde.current?.scrollIntoView({ block: 'end' })
  }, [p.log, logOffen])

  const prozent = p.status && p.status.gesamt > 0 ? Math.round((p.status.fertig / p.status.gesamt) * 100) : 0
  const angemeldet = !!p.zustand.konto
  const welt = p.zustand.einstellungen.direktWelt

  return (
    <div className="spielen">
      <section className="banner">
        <div className="banner-text">
          <div className="etikett">
            Minecraft {p.zustand.mc} · Fabric{welt ? ` · direkt in „${welt}“` : ''}
          </div>
          <h1>SO₄²⁻</h1>
          <p>Saskia Client {p.zustand.modVersion || ''} – bereit zum Spielen.</p>
          <div className="startfeld">
        {p.laeuft ? (
          <button className="gross an" disabled>
            Minecraft läuft
          </button>
        ) : angemeldet ? (
          <button className="gross" onClick={p.spielen} disabled={p.arbeitet}>
            <Symbol name="spielen" />
            {p.arbeitet ? 'Wird vorbereitet …' : 'SPIELEN'}
          </button>
        ) : (
          // Ohne eigene Anmeldung (die braucht Mojangs Freigabe) startet SPIELEN über den
          // offiziellen Minecraft-Launcher: Dort ist man schon angemeldet.
          <button className="gross" onClick={p.offiziell} disabled={p.arbeitet}>
            <Symbol name="spielen" />
            {p.arbeitet ? 'Wird vorbereitet …' : 'SPIELEN'}
          </button>
        )}
        {p.arbeitet && (
          <button className="knopf" onClick={() => void l.abbrechen()}>
            Abbrechen
          </button>
        )}
        {angemeldet && (
          <button className="knopf" onClick={p.offiziell} disabled={p.arbeitet || p.laeuft}>
            Über offiziellen Launcher spielen
          </button>
        )}
          </div>
          {!angemeldet && !p.laeuft && (
            <div className="unter-knopf">Öffnet den Minecraft-Launcher – dort bist du schon angemeldet.</div>
          )}
        </div>
        <Molekuel />
      </section>

      {p.status && (
        <section className="fortschritt">
          <div className="fortschritt-text">
            <span>{p.status.schritt}</span>
            <span className="klein">
              {p.status.gesamt > 1 ? `${p.status.fertig} / ${p.status.gesamt}` : ''} {prozent}%
            </span>
          </div>
          <div className="balken">
            <div style={{ width: `${prozent}%` }} />
          </div>
        </section>
      )}

      <section className="start-raster">
        <div className="karte">
          <div className="karte-titel">Im Spiel</div>
          <div className="tasten">
            <div>Menü vom Saskia Client <kbd>Shift rechts</kbd></div>
            <div>Zoom (Mausrad: näher) <kbd>C</kbd></div>
            <div>Hol-Bot, im Chat <kbd>!hol holz 10</kbd></div>
            <div>KI fragen, im Chat <kbd>!ki …</kbd></div>
          </div>
        </div>
        <div className="klein-karten">
          <div className="karte">
            <div className="karte-symbol"><Symbol name="uhr" /></div>
            <div>
              <div className="karte-titel">
                {p.zustand.einstellungen.spielzeitMin >= 1 ? dauerText(p.zustand.einstellungen.spielzeitMin) : 'Spielzeit'}
              </div>
              <div className="klein">
                {p.zustand.einstellungen.spielzeitMin >= 1 ? 'mit diesem Launcher gespielt' : 'Noch nicht über diesen Launcher gespielt'}
              </div>
            </div>
          </div>
          <div className="karte klickbar" onClick={() => void l.ordner('skripte')}>
            <div className="karte-symbol"><Symbol name="code" /></div>
            <div>
              <div className="karte-titel">Skripte</div>
              <div className="klein">Ordner mit deinen Lua-Skripten</div>
            </div>
            <span className="weiter"><Symbol name="pfeil" /></span>
          </div>
          <div className="karte klickbar" onClick={() => void l.ordner('screenshots')}>
            <div className="karte-symbol"><Symbol name="bild" /></div>
            <div>
              <div className="karte-titel">Screenshots</div>
              <div className="klein">Im Spiel mit F2</div>
            </div>
            <span className="weiter"><Symbol name="pfeil" /></span>
          </div>
        </div>
      </section>

      {p.log.length > 0 && (
        <section className="log-bereich">
          <button className="text-knopf" onClick={() => setLogOffen(!logOffen)}>
            {logOffen ? 'Protokoll ausblenden' : 'Protokoll zeigen'} ({p.log.length})
          </button>
          {logOffen && (
            <div className="log">
              {p.log.map((z, i) => (
                <div key={i} className={/ERROR|Exception/.test(z) ? 'rot' : /WARN/.test(z) ? 'gelb' : ''}>
                  {z}
                </div>
              ))}
              <div ref={logEnde} />
            </div>
          )}
        </section>
      )}
    </div>
  )
}

// ------------------------------------------------------------------ Welten

function Welten(p: { zustand: Zustand; neuLaden: () => Promise<void>; fehler: (t: string | null) => void }): JSX.Element {
  const [welten, setWelten] = useState<{ eigene: WeltInfo[]; normal: string[] }>({ eigene: [], normal: [] })
  const [meldung, setMeldung] = useState('')
  const [sichert, setSichert] = useState('')
  const laden = useCallback(async () => setWelten(await l.welten()), [])
  useEffect(() => {
    void laden()
  }, [laden])

  const direkt = async (name: string): Promise<void> => {
    await l.einstellungenSetzen({ direktWelt: p.zustand.einstellungen.direktWelt === name ? '' : name })
    await p.neuLaden()
  }
  const holen = async (name: string): Promise<void> => {
    const a = (await l.weltImportieren(name)) as Antwort
    if (!a.ok) {
      p.fehler(a.fehler ?? 'Fehler')
    }
    await laden()
  }
  const sichern = async (name: string): Promise<void> => {
    setSichert(name)
    setMeldung('')
    const a = (await l.weltSichern(name)) as Antwort & { name?: string }
    setSichert('')
    if (a.ok) {
      setMeldung(`Gesichert als „${a.name}“.`)
    } else {
      p.fehler(a.fehler ?? 'Fehler')
    }
  }
  const namen = welten.eigene.map((w) => w.name)
  const fehlend = welten.normal.filter((w) => !namen.includes(w))

  return (
    <div>
      <div className="seitenkopf">
        <div>
          <h2>Welten</h2>
          <p className="klein">Stern: „Spielen“ startet direkt in dieser Welt. „Sichern“ legt eine Kopie an.</p>
        </div>
        <div className="knopf-reihe">
          <button className="knopf" onClick={() => void l.ordner('sicherungen')}>
            <Symbol name="ordner" /> Sicherungen
          </button>
          <button className="knopf" onClick={() => void l.ordner('welten')}>
            <Symbol name="ordner" /> Ordner öffnen
          </button>
        </div>
      </div>
      {meldung && <div className="klein gruen">{meldung}</div>}
      <div className="liste">
        {welten.eigene.length === 0 && <div className="leer-text">Noch keine Welten im Launcher.</div>}
        {welten.eigene.map((w) => (
          <div className="listen-zeile welt" key={w.name}>
            {w.bild ? <img className="welt-bild" src={w.bild} alt="" /> : <div className="welt-bild leer">{w.name.slice(0, 1).toUpperCase()}</div>}
            <div className="welt-text">
              <div>{w.name}</div>
              <div className="klein">
                {wann(w.zuletzt)} · {groesse(w.groesse)}
              </div>
            </div>
            <button className="knopf klein-knopf" onClick={() => void sichern(w.name)} disabled={sichert !== ''}>
              {sichert === w.name ? 'Sichert …' : 'Sichern'}
            </button>
            <button className="knopf klein-knopf" title="Ordner öffnen" onClick={() => void l.weltOrdner(w.name)}>
              <Symbol name="ordner" />
            </button>
            <button
              className={`stern ${p.zustand.einstellungen.direktWelt === w.name ? 'an' : ''}`}
              title="Direkt starten"
              onClick={() => void direkt(w.name)}
            >
              ★
            </button>
          </div>
        ))}
      </div>

      <h3>Aus dem normalen Minecraft übernehmen</h3>
      <p className="klein">Die Welt wird kopiert. Das Original im normalen Minecraft bleibt, wie es ist.</p>
      <div className="liste">
        {fehlend.length === 0 && <div className="leer-text">Keine weiteren Welten gefunden.</div>}
        {fehlend.map((w) => (
          <div className="listen-zeile" key={w}>
            <span>{w}</span>
            <button className="knopf klein-knopf" onClick={() => void holen(w)}>
              Kopieren <Symbol name="pfeil" />
            </button>
          </div>
        ))}
      </div>
    </div>
  )
}

// ------------------------------------------------------------------ Mods

interface ModZeile {
  datei: string
  vomLauncher: boolean
  an: boolean
  titel: string
}

function Mods(p: { fehler: (t: string | null) => void }): JSX.Element {
  const [mods, setMods] = useState<ModZeile[]>([])
  const [suche, setSuche] = useState('')
  const [treffer, setTreffer] = useState<Treffer[] | null>(null)
  const [laedt, setLaedt] = useState(false)
  const [installiert, setInstalliert] = useState<string>('')
  const [meldung, setMeldung] = useState('')
  const laden = useCallback(async () => setMods(await l.mods()), [])
  const suchen = useCallback(async (text: string) => {
    setLaedt(true)
    const a = (await l.modSuchen(text)) as { ok: boolean; treffer?: Treffer[]; fehler?: string }
    setLaedt(false)
    if (a.ok) {
      setTreffer(a.treffer ?? [])
    } else {
      setTreffer([])
      p.fehler(a.fehler ?? 'Suche ging nicht')
    }
  }, [p])
  useEffect(() => {
    void laden()
    void suchen('')
  }, [laden]) // eslint-disable-line react-hooks/exhaustive-deps
  // Beim Tippen kurz warten, dann suchen
  useEffect(() => {
    const t = setTimeout(() => void suchen(suche), 400)
    return () => clearTimeout(t)
  }, [suche]) // eslint-disable-line react-hooks/exhaustive-deps

  const umschalten = async (datei: string): Promise<void> => {
    const a = (await l.modUmschalten(datei)) as Antwort
    if (!a.ok) {
      p.fehler(a.fehler ?? 'Fehler')
    }
    await laden()
  }
  const loeschen = async (m: ModZeile): Promise<void> => {
    if (!window.confirm(`„${m.titel || m.datei}“ wirklich löschen?`)) {
      return
    }
    const a = (await l.modLoeschen(m.datei)) as Antwort
    if (!a.ok) {
      p.fehler(a.fehler ?? 'Fehler')
    }
    await laden()
  }
  const installieren = async (t: Treffer): Promise<void> => {
    setInstalliert(t.id)
    setMeldung('')
    const a = (await l.modInstallieren(t.id, t.titel)) as { ok: boolean; namen?: string[]; fehler?: string }
    setInstalliert('')
    if (a.ok) {
      const extra = (a.namen ?? []).slice(1)
      setMeldung(`„${t.titel}“ installiert${extra.length ? `, dazu: ${extra.join(', ')}` : ''}. Gilt beim nächsten Start.`)
    } else {
      p.fehler(a.fehler ?? 'Installieren ging nicht')
    }
    await laden()
  }
  const vorhanden = new Set(mods.map((m) => m.titel).filter((t) => t))

  return (
    <div>
      <div className="seitenkopf">
        <div>
          <h2>Mods</h2>
          <p className="klein">Fabric API, Simple Voice Chat und Saskia Client hält der Launcher selbst aktuell. Weitere Mods findest du unten.</p>
        </div>
        <div className="knopf-reihe">
          <button className="knopf" onClick={() => void l.ordner('mods')}>
            <Symbol name="ordner" /> Ordner öffnen
          </button>
        </div>
      </div>
      <div className="liste">
        {mods.length === 0 && <div className="leer-text">Noch keine Mods. Einmal auf Spielen drücken.</div>}
        {mods.map((m) => (
          <div className="listen-zeile" key={m.datei}>
            <span className={m.an ? '' : 'grau'}>
              {m.titel || m.datei.replace(/\.aus$/, '')}
              {m.titel && <span className="klein"> · {m.datei.replace(/\.aus$/, '')}</span>}
            </span>
            {m.vomLauncher ? (
              <span className="schild">vom Launcher</span>
            ) : (
              <div className="knopf-reihe">
                <button className="text-knopf rot" onClick={() => void loeschen(m)}>
                  Löschen
                </button>
                <button className={`schalter ${m.an ? 'an' : ''}`} onClick={() => void umschalten(m.datei)}>
                  <span />
                </button>
              </div>
            )}
          </div>
        ))}
      </div>

      <h3>Mods finden</h3>
      <div className="eingabe-zeile">
        <input value={suche} placeholder="Suchen, z. B. Minimap, Sodium, Rezepte …" onChange={(e) => setSuche(e.target.value)} />
      </div>
      {meldung && <div className="klein gruen abstand">{meldung}</div>}
      <div className="klein abstand">{laedt ? 'Sucht …' : suche.trim() ? '' : 'Die beliebtesten für diese Version:'}</div>
      <div className="mod-raster">
        {treffer?.length === 0 && !laedt && <div className="leer-text">Nichts gefunden.</div>}
        {treffer?.map((t) => (
          <div className="mod-karte" key={t.id}>
            {t.bild ? <img src={t.bild} alt="" /> : <div className="mod-bild-leer">{t.titel.slice(0, 1).toUpperCase()}</div>}
            <div className="mod-text">
              <div className="karte-titel">{t.titel}</div>
              <div className="klein mod-beschreibung">{t.text}</div>
              <div className="klein">
                {zahl(t.downloads)} Downloads ·{' '}
                <button className="text-knopf" onClick={() => void l.link(`https://modrinth.com/mod/${t.slug}`)}>
                  mehr
                </button>
              </div>
            </div>
            {vorhanden.has(t.titel) ? (
              <button className="knopf klein-knopf" onClick={() => void installieren(t)} disabled={installiert !== ''}>
                {installiert === t.id ? '…' : 'Update'}
              </button>
            ) : (
              <button className="knopf klein-knopf blau" onClick={() => void installieren(t)} disabled={installiert !== ''}>
                {installiert === t.id ? 'Lädt …' : 'Installieren'}
              </button>
            )}
          </div>
        ))}
      </div>
    </div>
  )
}

// ------------------------------------------------------------------ Konto

function KontoSeite(p: {
  zustand: Zustand
  code: { code: string; adresse: string } | null
  meldetAn: boolean
  anmelden: () => void
  setZustand: (z: Zustand) => void
  zuEinstellungen: () => void
  spielen: () => void
}): JSX.Element {
  const k = p.zustand.konto
  return (
    <div>
      <div className="seitenkopf">
        <div>
          <h2>Konto</h2>
          <p className="klein">Mit welchem Minecraft-Konto du spielst.</p>
        </div>
      </div>
      {k ? (
        <div className="konto-karte">
          <div className="kopf gross-kopf">{k.name.slice(0, 1).toUpperCase()}</div>
          <div>
            <div className="karte-titel">{k.name}</div>
            <div className="klein">Microsoft-Konto · Minecraft Java</div>
          </div>
          <button className="knopf" onClick={async () => p.setZustand(await l.abmelden())}>
            Abmelden
          </button>
        </div>
      ) : !p.zustand.einstellungen.clientId ? (
        <div className="erklaer-karte">
          <div className="karte-titel">Du meldest dich im Minecraft-Launcher an</div>
          <p className="klein">
            SO₄²⁻ startet das Spiel über den normalen Minecraft-Launcher. Dort bist du schon mit deinem Microsoft-Konto
            angemeldet – hier musst du nichts tun.
          </p>
          <ol className="schritte">
            <li>
              <span>
                In SO₄²⁻ auf <b>SPIELEN</b> drücken.
              </span>
            </li>
            <li>
              <span>Der Minecraft-Launcher geht auf, „Saskia Client“ ist ausgewählt.</span>
            </li>
            <li>
              <span>
                SO₄²⁻ drückt dort selbst auf <b>Spielen</b> – fertig.
              </span>
            </li>
          </ol>
          <button className="gross" onClick={p.spielen}>
            <Symbol name="spielen" />
            SPIELEN
          </button>
        </div>
      ) : (
        <>
          <p>
            Melde dich mit dem Microsoft-Konto an, auf dem du Minecraft gekauft hast. Du gibst dein Passwort nur auf der
            echten Microsoft-Seite ein, nie im Launcher.
          </p>
          {p.code ? (
            <div className="code-karte">
              <div className="klein">1. Öffne diese Seite:</div>
              <button className="text-knopf gross-link" onClick={() => void l.link(p.code!.adresse)}>
                {p.code.adresse}
              </button>
              <div className="klein">2. Gib diesen Code ein:</div>
              <div className="code" onClick={() => void navigator.clipboard.writeText(p.code!.code)} title="Klick kopiert">
                {p.code.code}
              </div>
              <div className="klein">Der Launcher wartet, bis du fertig bist …</div>
              <button className="knopf" onClick={() => void l.anmeldenAbbrechen()}>
                Abbrechen
              </button>
            </div>
          ) : (
            <button className="gross" onClick={p.anmelden} disabled={p.meldetAn || !p.zustand.einstellungen.clientId}>
              {p.meldetAn ? 'Verbinde …' : 'Mit Microsoft anmelden'}
            </button>
          )}
        </>
      )}
      {!p.zustand.verschluesselung && !!p.zustand.einstellungen.clientId && (
        <p className="klein gelb">
          Hinweis: Auf diesem System kann die Anmeldung nicht verschlüsselt gespeichert werden. Du musst dich bei jedem Start
          neu anmelden.
        </p>
      )}
    </div>
  )
}

// ------------------------------------------------------------------ KI

interface KiDaten {
  laeuft: boolean
  installiert: boolean
  modelle: string[]
  laedt: boolean
  auswahl: { name: string; titel: string; text: string; gb: number }[]
}

function KiSeite(p: { zustand: Zustand; setZustand: (z: Zustand) => void; fehler: (t: string | null) => void }): JSX.Element {
  const [ki, setKi] = useState<KiDaten | null>(null)
  const [arbeitet, setArbeitet] = useState('')
  const [stand, setStand] = useState<{ fertig: number; gesamt: number } | null>(null)
  const an = p.zustand.einstellungen.kiMitstarten
  const pruefen = useCallback(async () => setKi((await l.ki()) as KiDaten), [])

  useEffect(() => {
    void pruefen()
    const uhr = setInterval(() => void pruefen(), 5000)
    const weg = l.beiKi((s) => setStand(s as { fertig: number; gesamt: number }))
    return () => {
      clearInterval(uhr)
      weg()
    }
  }, [pruefen])

  const tun = async (was: string, arbeit: () => Promise<unknown>): Promise<void> => {
    p.fehler(null)
    setArbeitet(was)
    const a = (await arbeit()) as Antwort
    setArbeitet('')
    setStand(null)
    if (!a.ok) {
      p.fehler(a.fehler ?? 'Unbekannter Fehler')
    }
    await pruefen()
  }

  const prozent = stand && stand.gesamt > 0 ? Math.floor((stand.fertig / stand.gesamt) * 100) : 0
  const laedt = arbeitet.startsWith('laden') || !!ki?.laedt
  const bereit = !!ki?.laeuft && ki.modelle.length > 0
  return (
    <div className="einstellungen">
      <div className="seitenkopf">
        <div>
          <h2>KI</h2>
          <p className="klein">
            Für „!ki“ im Spiel. Sie läuft mit Ollama auf deinem PC, nichts geht ins Internet. Einmal geladen bleibt sie da,
            auch nach Updates.
          </p>
        </div>
      </div>

      <div className="gruppe">
        <div className="einstellung">
          <div>
            <div className="karte-titel">
              {!ki ? 'Prüfe …' : bereit ? 'Bereit' : !ki.installiert ? '1. Ollama installieren' : !ki.laeuft ? 'Ollama ist aus' : '2. Modell laden'}
            </div>
            <div className="klein">
              {!ki
                ? ''
                : bereit
                  ? `Schreib im Spiel z. B. „!ki der Hol-Bot soll Eisen holen“. Geladen: ${ki.modelle.join(', ')}`
                  : !ki.installiert
                    ? 'Das kostenlose Programm lädst du auf der Seite von Ollama. Danach geht es hier von selbst weiter.'
                    : !ki.laeuft
                      ? 'Es ist installiert und muss nur gestartet werden.'
                      : 'Such dir unten eins aus. Das passiert nur einmal.'}
            </div>
          </div>
          {ki && !ki.installiert && (
            <button className="knopf" onClick={() => void l.link('https://ollama.com/download')}>
              Seite öffnen
            </button>
          )}
          {ki && ki.installiert && !ki.laeuft && (
            <button className="knopf" disabled={arbeitet !== ''} onClick={() => void tun('starten', () => l.kiStarten())}>
              {arbeitet === 'starten' ? 'Startet …' : 'Starten'}
            </button>
          )}
        </div>
        <div className="einstellung">
          <div>
            <div className="karte-titel">Mit dem Spiel starten</div>
            <div className="klein">Startet Ollama vor dem Spielen im Hintergrund. Das Modell belegt erst Speicher, wenn du etwas fragst.</div>
          </div>
          <button className={`schalter ${an ? 'an' : ''}`} onClick={async () => p.setZustand((await l.einstellungenSetzen({ kiMitstarten: !an })) as Zustand)}>
            <span />
          </button>
        </div>
      </div>

      {ki?.laeuft && (
        <>
          <div className="gruppen-titel">Modelle</div>
          <div className="gruppe">
            {ki.auswahl.map((m) => (
              <div className="einstellung" key={m.name}>
                <div>
                  <div className="karte-titel">{m.titel}</div>
                  <div className="klein">
                    {m.name}, etwa {String(m.gb).replace('.', ',')} GB, {m.text}
                  </div>
                </div>
                {ki.modelle.includes(m.name) ? (
                  <span className="klein">Geladen</span>
                ) : arbeitet === `laden ${m.name}` ? (
                  <button className="knopf" onClick={() => void l.kiAbbrechen()}>
                    {prozent} % · Abbrechen
                  </button>
                ) : (
                  <button className="knopf" disabled={laedt} onClick={() => void tun(`laden ${m.name}`, () => l.kiLaden(m.name))}>
                    Laden
                  </button>
                )}
              </div>
            ))}
          </div>
          {stand && (
            <div className="balken">
              <div style={{ width: `${prozent}%` }} />
            </div>
          )}
        </>
      )}

      <BildKi fehler={p.fehler} />
    </div>
  )
}

/** Echte Bilder für „!ki mal mir …“. Braucht kein Ollama. */
function BildKi(p: { fehler: (t: string | null) => void }): JSX.Element {
  const [ki, setKi] = useState<{ bereit: boolean; gb: number; passt: boolean; laedt: boolean } | null>(null)
  const [stand, setStand] = useState<{ fertig: number; gesamt: number } | null>(null)
  const [sicher, setSicher] = useState(false)
  const pruefen = useCallback(async () => setKi((await l.bildKi()) as { bereit: boolean; gb: number; passt: boolean; laedt: boolean }), [])
  useEffect(() => {
    void pruefen()
    return l.beiBildKi((s) => setStand(s as { fertig: number; gesamt: number }))
  }, [pruefen])
  const tun = async (arbeit: () => Promise<unknown>): Promise<void> => {
    p.fehler(null)
    const lauf = arbeit()
    await pruefen()
    const a = (await lauf) as Antwort
    setStand(null)
    setSicher(false)
    if (!a.ok) {
      p.fehler(a.fehler ?? 'Unbekannter Fehler')
    }
    await pruefen()
  }
  const prozent = stand && stand.gesamt > 0 ? Math.floor((stand.fertig / stand.gesamt) * 100) : 0
  const gb = (b: number): string => (b / 1e9).toFixed(1).replace('.', ',')
  return (
    <>
      <div className="gruppen-titel">Bilder-KI</div>
      <div className="gruppe">
        <div className="einstellung">
          <div>
            <div className="karte-titel">{ki?.bereit ? 'Bilder-KI ist bereit' : 'Echte Bilder malen'}</div>
            <div className="klein">
              {ki?.bereit
                ? 'Schreib im Spiel z. B. „!ki mal mir einen Löwen am Strand“. Während sie malt, kann das Spiel kurz ruckeln.'
                : ki && !ki.passt
                  ? 'Gibt es bisher nur für Windows.'
                  : `Malt alles, was du dir ausdenkst. Einmal laden, etwa ${ki ? ki.gb.toFixed(1).replace('.', ',') : '…'} GB, bleibt auch nach Updates da. Braucht eine Grafikkarte mit etwa 8 GB.`}
            </div>
          </div>
          {ki?.passt &&
            (ki.laedt ? (
              <button className="knopf" onClick={() => void l.bildKiAbbrechen()}>
                {prozent} % · Abbrechen
              </button>
            ) : ki.bereit ? (
              <button className="knopf" onClick={() => (sicher ? void tun(() => l.bildKiLoeschen()) : setSicher(true))}>
                {sicher ? 'Wirklich löschen?' : 'Löschen'}
              </button>
            ) : (
              <button className="knopf" onClick={() => void tun(() => l.bildKiLaden())}>
                Laden
              </button>
            ))}
        </div>
      </div>
      {ki?.laedt && stand && (
        <>
          <div className="balken">
            <div style={{ width: `${prozent}%` }} />
          </div>
          <div className="klein">
            {gb(stand.fertig)} von {gb(stand.gesamt)} GB
          </div>
        </>
      )}
    </>
  )
}

// ------------------------------------------------------------------ Einstellungen

/** Empfehlung: 4 GB ohne viele Mods, 6 GB mit Shadern/vielen Mods, nie mehr als die Hälfte vom PC. */
function ramTipp(gesamtMb: number, jetztMb: number): string {
  const empfohlen = gesamtMb >= 16384 ? 6144 : gesamtMb >= 8192 ? 4096 : 3072
  if (jetztMb > gesamtMb / 2) {
    return 'Das ist mehr als die Hälfte, dann wird der Computer langsam.'
  }
  if (jetztMb < 3072) {
    return 'Etwas wenig, mit Mods kann es ruckeln.'
  }
  return `Empfohlen: ${empfohlen / 1024} GB. Mehr als 8 GB macht Minecraft meist nicht schneller.`
}

function EinstellungenSeite(p: { zustand: Zustand; setZustand: (z: Zustand) => void }): JSX.Element {
  const e = p.zustand.einstellungen
  const [clientId, setClientId] = useState(e.clientId)
  const [farbe, setFarbe] = useState(farbeLesen)
  const ramMax = Math.max(4096, Math.min(16384, Math.floor(p.zustand.ramGesamtMb / 2 / 512) * 512))
  const setzen = async (teil: Partial<Einstellungen>): Promise<void> => p.setZustand(await l.einstellungenSetzen(teil))
  const idOk = clientId === '' || /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(clientId.trim())

  return (
    <div className="einstellungen">
      <div className="seitenkopf">
        <div>
          <h2>Einstellungen</h2>
          <p className="klein">Änderungen gelten sofort.</p>
        </div>
      </div>

      <div className="gruppen-titel">Aussehen</div>
      <div className="gruppe">
        <div className="einstellung">
          <div>
            <div className="karte-titel">Farbe</div>
            <div className="klein">Für den Launcher. Im Spiel: Menü → Aussehen → Menü-Farbe.</div>
          </div>
          <div className="farben">
            {FARBEN.map(([id, name, a, b]) => (
              <button
                key={id}
                className={`farbe ${farbe === id ? 'an' : ''}`}
                title={name}
                aria-label={name}
                style={{ '--a': a, '--b': b } as CSSProperties}
                onClick={() => {
                  farbeSetzen(id)
                  setFarbe(id)
                }}
              />
            ))}
          </div>
        </div>
      </div>

      <div className="gruppen-titel">Spiel</div>
      <div className="gruppe">

      <div className="einstellung">
        <div>
          <div className="karte-titel">Arbeitsspeicher</div>
          <div className="klein">
            Wie viel RAM Minecraft bekommt. Dein PC hat {Math.round(p.zustand.ramGesamtMb / 1024)} GB.{' '}
            {ramTipp(p.zustand.ramGesamtMb, e.ramMb)}
          </div>
        </div>
        <div className="regler">
          <input
            type="range"
            min={2048}
            max={ramMax}
            style={{ '--stand': `${Math.min(100, ((e.ramMb - 2048) / (ramMax - 2048)) * 100)}%` } as CSSProperties}
            step={512}
            value={e.ramMb}
            onChange={(ev) => void setzen({ ramMb: Number(ev.target.value) })}
          />
          <span>{(e.ramMb / 1024).toFixed(1).replace('.0', '')} GB</span>
        </div>
      </div>

      <div className="einstellung">
        <div>
          <div className="karte-titel">Launcher beim Spielen verstecken</div>
          <div className="klein">Kommt wieder, wenn Minecraft zu ist.</div>
        </div>
        <button className={`schalter ${e.launcherSchliessen ? 'an' : ''}`} onClick={() => void setzen({ launcherSchliessen: !e.launcherSchliessen })}>
          <span />
        </button>
      </div>

      <div className="einstellung">
        <div>
          <div className="karte-titel">Beim Öffnen direkt spielen</div>
          <div className="klein">Öffnest du SO₄²⁻, startet Minecraft sofort mit dem Saskia Client.</div>
        </div>
        <button className={`schalter ${e.direktSpielen ? 'an' : ''}`} onClick={() => void setzen({ direktSpielen: !e.direktSpielen })}>
          <span />
        </button>
      </div>

      {p.zustand.system === 'win32' && (
      <div className="einstellung">
        <div>
          <div className="karte-titel">Im Minecraft-Launcher automatisch „Spielen“ drücken</div>
          <div className="klein">Nach SPIELEN drückt SO₄²⁻ im normalen Minecraft-Launcher selbst auf Spielen (nur Windows, Test).</div>
        </div>
        <button className={`schalter ${e.autoKlick ? 'an' : ''}`} onClick={() => void setzen({ autoKlick: !e.autoKlick })}>
          <span />
        </button>
      </div>
      )}

      <div className="einstellung">
        <div>
          <div className="karte-titel">Spielordner</div>
          <div className="klein">{p.zustand.basis}</div>
        </div>
        <button className="knopf" onClick={() => void l.ordner('spiel')}>
          <Symbol name="ordner" /> Öffnen
        </button>
      </div>

      </div>

      <details className="profi">
        <summary>Für Profis</summary>
      <div className="einstellung spalte">
        <div>
          <div className="karte-titel">Azure-App-ID (für die eigene Anmeldung)</div>
          <div className="klein">
            Bekommst du, wenn du den Launcher im Azure-Portal registrierst und Mojang ihn freigibt. Ohne Freigabe sagt die
            Anmeldung „noch nicht freigegeben“.
          </div>
        </div>
        <div className="eingabe-zeile">
          <input
            className={idOk ? '' : 'falsch'}
            value={clientId}
            placeholder="z. B. 12345678-abcd-…"
            onChange={(ev) => setClientId(ev.target.value)}
            spellCheck={false}
          />
          <button className="knopf" disabled={!idOk || clientId.trim() === e.clientId} onClick={() => void setzen({ clientId })}>
            Speichern
          </button>
        </div>
        {!idOk && <div className="klein rot">Das sieht nicht wie eine App-ID aus (Format 8-4-4-4-12).</div>}
      </div>

      </details>
    </div>
  )
}
