import { useCallback, useEffect, useRef, useState, type ReactNode } from 'react'
import block from './bilder/block.png'

interface Einstellungen {
  ramMb: number
  clientId: string
  direktWelt: string
  launcherSchliessen: boolean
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
}

interface Status {
  schritt: string
  fertig: number
  gesamt: number
}

interface Antwort {
  ok: boolean
  fehler?: string
  gestartet?: boolean
  zustand?: Zustand
}

type Seite = 'spielen' | 'welten' | 'mods' | 'konto' | 'einstellungen'

const l = window.launcher

// ------------------------------------------------------------------ kleine Symbole (SVG)

function Symbol({ name }: { name: Seite | 'ordner' | 'pfeil' }): JSX.Element {
  const pfade: Record<string, ReactNode> = {
    spielen: <path d="M8 5v14l11-7z" />,
    welten: (
      <>
        <circle cx="12" cy="12" r="9" fill="none" strokeWidth="2" stroke="currentColor" />
        <path d="M3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18" fill="none" strokeWidth="2" stroke="currentColor" />
      </>
    ),
    mods: <path d="M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z" />,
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
    pfeil: <path d="M5 12h12M13 7l5 5-5 5" fill="none" strokeWidth="2" stroke="currentColor" />
  }
  return (
    <svg className="symbol" viewBox="0 0 24 24" fill="currentColor" aria-hidden>
      {pfade[name]}
    </svg>
  )
}

// ------------------------------------------------------------------ App

export default function App(): JSX.Element {
  const [zustand, setZustand] = useState<Zustand | null>(null)
  const [seite, setSeite] = useState<Seite>('spielen')
  const [status, setStatus] = useState<Status | null>(null)
  const [fehler, setFehler] = useState<string | null>(null)
  const [hinweis, setHinweis] = useState<string | null>(null)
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
        const { laeuft: an, code: ende } = s as { laeuft: boolean; code?: number }
        setLaeuft(an)
        if (!an) {
          setStatus(null)
          if (ende && ende !== 0) {
            setFehler(`Minecraft wurde mit Fehler ${ende} beendet. Unten im Protokoll steht, was passiert ist.`)
          }
        }
      }),
      l.beiCode((c) => setCode(c as { code: string; adresse: string }))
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
          ? 'Der Minecraft-Launcher öffnet sich. Wähle dort unten links das Profil „Survival-Helfer“ und drück auf Spielen.'
          : 'Profil eingetragen. Öffne jetzt den Minecraft-Launcher selbst und wähle unten links „Survival-Helfer“.'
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

  if (!zustand) {
    return <div className="laden">Lädt …</div>
  }

  const seiten: [Seite, string][] = [
    ['spielen', 'Spielen'],
    ['welten', 'Welten'],
    ['mods', 'Mods'],
    ['konto', 'Konto'],
    ['einstellungen', 'Einstellungen']
  ]

  return (
    <div className="app">
      <aside className="seite">
        <div className="marke">
          <img className="logo" src={block} alt="" />
          <div>
            <div className="titel">Survival-Helfer</div>
            <div className="klein">Launcher {zustand.version}</div>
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
              <div className="kopf leer">?</div>
              <div>
                <div>Nicht angemeldet</div>
                <div className="klein">Klick zum Anmelden</div>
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
        {seite === 'konto' && (
          <KontoSeite
            zustand={zustand}
            code={code}
            meldetAn={meldetAn}
            anmelden={anmelden}
            setZustand={setZustand}
            zuEinstellungen={() => setSeite('einstellungen')}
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
          <h1>Survival-Helfer</h1>
          <p>
            Minecraft {p.zustand.mc} · Fabric · Survival-Helfer-Mod
            {welt ? ` · startet direkt in „${welt}“` : ''}
          </p>
        </div>
        <div className="bloecke" aria-hidden>
          <span />
          <span />
          <span />
        </div>
      </section>

      <section className="startfeld">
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
          <button className="gross" onClick={p.zumKonto}>
            <Symbol name="konto" />
            Erst anmelden
          </button>
        )}
        {p.arbeitet && (
          <button className="knopf" onClick={() => void l.abbrechen()}>
            Abbrechen
          </button>
        )}
        <button className="knopf" onClick={p.offiziell} disabled={p.arbeitet || p.laeuft}>
          Über offiziellen Launcher spielen
        </button>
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

      <section className="karten">
        <div className="karte">
          <div className="karte-titel">Neu in 1.5</div>
          <div className="klein">Lokale KI im Chat: „!ki Frage“ (braucht Ollama). Menü im Spiel: Shift rechts.</div>
        </div>
        <div className="karte klickbar" onClick={() => void l.ordner('skripte')}>
          <div className="karte-titel">Skripte</div>
          <div className="klein">Eigene Lua-Skripte. Klick öffnet den Ordner.</div>
        </div>
        <div className="karte klickbar" onClick={() => void l.ordner('screenshots')}>
          <div className="karte-titel">Screenshots</div>
          <div className="klein">F2 im Spiel. Klick öffnet den Ordner.</div>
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
  const [welten, setWelten] = useState<{ eigene: string[]; normal: string[] }>({ eigene: [], normal: [] })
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
  const fehlend = welten.normal.filter((w) => !welten.eigene.includes(w))

  return (
    <div>
      <div className="kopfzeile">
        <h2>Welten</h2>
        <button className="knopf" onClick={() => void l.ordner('welten')}>
          <Symbol name="ordner" /> Ordner öffnen
        </button>
      </div>
      <p className="klein">Stern = „Spielen“ startet direkt in dieser Welt, ohne Titelbildschirm.</p>
      <div className="liste">
        {welten.eigene.length === 0 && <div className="leer-text">Noch keine Welten im Launcher.</div>}
        {welten.eigene.map((w) => (
          <div className="listen-zeile" key={w}>
            <span>{w}</span>
            <button
              className={`stern ${p.zustand.einstellungen.direktWelt === w ? 'an' : ''}`}
              title="Direkt starten"
              onClick={() => void direkt(w)}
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

function Mods(p: { fehler: (t: string | null) => void }): JSX.Element {
  const [mods, setMods] = useState<{ datei: string; vomLauncher: boolean; an: boolean }[]>([])
  const laden = useCallback(async () => setMods(await l.mods()), [])
  useEffect(() => {
    void laden()
  }, [laden])
  const umschalten = async (datei: string): Promise<void> => {
    const a = (await l.modUmschalten(datei)) as Antwort
    if (!a.ok) {
      p.fehler(a.fehler ?? 'Fehler')
    }
    await laden()
  }
  return (
    <div>
      <div className="kopfzeile">
        <h2>Mods</h2>
        <button className="knopf" onClick={() => void l.ordner('mods')}>
          <Symbol name="ordner" /> Ordner öffnen
        </button>
      </div>
      <p className="klein">
        Fabric API und Survival-Helfer hält der Launcher selbst aktuell. Eigene Mods (für Fabric {'&'} Minecraft-Version
        passend) legst du in den Ordner und schaltest sie hier an oder aus.
      </p>
      <div className="liste">
        {mods.length === 0 && <div className="leer-text">Noch keine Mods. Einmal auf Spielen drücken.</div>}
        {mods.map((m) => (
          <div className="listen-zeile" key={m.datei}>
            <span className={m.an ? '' : 'grau'}>{m.datei.replace(/\.aus$/, '')}</span>
            {m.vomLauncher ? (
              <span className="schild">vom Launcher</span>
            ) : (
              <button className={`schalter ${m.an ? 'an' : ''}`} onClick={() => void umschalten(m.datei)}>
                <span />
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
}): JSX.Element {
  const k = p.zustand.konto
  return (
    <div>
      <h2>Konto</h2>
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
      ) : (
        <>
          <p>
            Melde dich mit dem Microsoft-Konto an, auf dem du Minecraft gekauft hast. Du gibst dein Passwort nur auf der
            echten Microsoft-Seite ein, nie im Launcher.
          </p>
          {!p.zustand.einstellungen.clientId && (
            <div className="meldung gelb-rand">
              Für die eigene Anmeldung braucht der Launcher eine Azure-App-ID, die Mojang freigegeben hat. Die ist noch nicht
              eingetragen.{' '}
              <button className="text-knopf" onClick={p.zuEinstellungen}>
                Zu den Einstellungen
              </button>
              <br />
              Bis dahin: auf „Spielen“ → „Über offiziellen Launcher spielen“.
            </div>
          )}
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
      {!p.zustand.verschluesselung && (
        <p className="klein gelb">
          Hinweis: Auf diesem System kann die Anmeldung nicht verschlüsselt gespeichert werden. Du musst dich bei jedem Start
          neu anmelden.
        </p>
      )}
    </div>
  )
}

// ------------------------------------------------------------------ Einstellungen

function EinstellungenSeite(p: { zustand: Zustand; setZustand: (z: Zustand) => void }): JSX.Element {
  const e = p.zustand.einstellungen
  const [clientId, setClientId] = useState(e.clientId)
  const setzen = async (teil: Partial<Einstellungen>): Promise<void> => p.setZustand(await l.einstellungenSetzen(teil))
  const idOk = clientId === '' || /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(clientId.trim())

  return (
    <div className="einstellungen">
      <h2>Einstellungen</h2>

      <div className="einstellung">
        <div>
          <div className="karte-titel">Arbeitsspeicher</div>
          <div className="klein">Wie viel RAM Minecraft bekommt. 4 GB reichen fast immer.</div>
        </div>
        <div className="regler">
          <input
            type="range"
            min={2048}
            max={12288}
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
  )
}
