import { useMemo, useRef, useState } from 'react'
import type { Line } from './lib/lifts'
import type { Session, Station } from './lib/model'
import { readShorthand, sessionLine } from './lib/parse'
import { localStorageFor } from './lib/storage'
import { useCollection } from './lib/useCollection'
import { lastWeightFrom, weekStops } from './lib/week'

type Tab = 'log' | 'today' | 'history' | 'insights'

const LINE_NAME: Record<Line, string> = { push: 'Push', pull: 'Pull', legs: 'Legs', core: 'Core' }
const LINES: Line[] = ['push', 'pull', 'legs', 'core']
const DAYS = ['M', 'T', 'W', 'T', 'F', 'S', 'S']

const fmtDate = (d: Date) =>
  d.toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short' })
const fmtKg = (n: number) => (Number.isInteger(n) ? String(n) : n.toFixed(1))
const fmtWork = (s: Station) => (s.seconds !== null ? `${s.sets} × ${s.seconds}s` : `${s.sets} × ${s.reps}`)

// Where records live. Screens only see the interface, so a synced store can replace this.
const storage = localStorageFor(localStorage)

export default function App() {
  const [tab, setTab] = useState<Tab>('log')
  const sessions = useCollection(storage.sessions)

  return (
    <div className="app">
      <header className="head">
        <h1 className="wordmark">Unhinged</h1>
        <span className="date">{fmtDate(new Date())}</span>
      </header>
      {tab === 'log' && <Log sessions={sessions} onSave={(s) => void storage.sessions.put(s)} />}
      {tab === 'history' && <History sessions={sessions} />}
      {(tab === 'today' || tab === 'insights') && (
        <main className="page">
          <p className="empty">This screen is not built yet.</p>
        </main>
      )}
      <Nav tab={tab} onTab={setTab} />
    </div>
  )
}

/* ---------------------------------------------------------------- Log */

interface Override {
  kg?: number
  confirmed?: boolean
  editing?: boolean
}

function Log({ sessions, onSave }: { sessions: Session[]; onSave: (s: Session) => void }) {
  const [words, setWords] = useState('')
  const [overrides, setOverrides] = useState<Record<string, Override>>({})
  const [saved, setSaved] = useState<Session | null>(null)
  const field = useRef<HTMLTextAreaElement>(null)

  const lastWeight = useMemo(() => lastWeightFrom(sessions), [sessions])
  const read = useMemo(() => readShorthand(words, lastWeight), [words, lastWeight])

  // Apply what the user confirmed or changed on top of what was read.
  const stations: Station[] = read.map((s) => {
    const o = overrides[s.source]
    if (!o) return s
    const kg = o.kg ?? s.kg
    const guess = o.confirmed || o.kg !== undefined ? s.guess.filter((g) => g !== 'kg') : s.guess
    return { ...s, kg, guess }
  })

  const line = stations.length ? sessionLine(stations) : null
  const stops = weekStops(sessions, new Date())
  const open = stations.filter((s) => s.guess.includes('kg') || s.kg === null).length
  const firstOpen = stations.findIndex((s) => s.guess.includes('kg') || s.kg === null)

  const patch = (source: string, o: Override) =>
    setOverrides((all) => ({ ...all, [source]: { ...all[source], ...o } }))

  const save = () => {
    if (!line || !stations.length) return
    const s: Session = {
      id: crypto.randomUUID(),
      at: new Date().toISOString(),
      words: words.trim(),
      line,
      stations,
      classes: [],
      readBy: 'rules',
    }
    onSave(s)
    setSaved(s)
    setWords('')
    setOverrides({})
    field.current?.focus()
  }

  return (
    <>
      <main className="page log" style={{ ['--line' as string]: line ? `var(--${line})` : 'var(--porcelain-3)' }}>
        <Network stops={stops} active={line} today={(new Date().getDay() + 6) % 7} />

        {stations.length === 0 && (
          <div className="row start">
            <Rail kind="origin" />
            <div className="hint">
              {saved ? (
                <p className="savedmsg" role="status">
                  Saved. {saved.stations.length} {saved.stations.length === 1 ? 'lift' : 'lifts'} on the{' '}
                  {LINE_NAME[saved.line]} line.
                </p>
              ) : null}
              <p>
                Type what you did, the way you would text it.
                <br />
                <i>bench 4x8 @60, ohp 3x10 @30</i>
              </p>
            </div>
          </div>
        )}

        {stations.length > 0 && (
          <>
            <div className="row">
              <Rail kind="origin" />
              <div className="words">
                <small>You typed</small>
                <p>{words.trim()}</p>
              </div>
            </div>
            <div className="row tight">
              <Rail kind="pass" />
              <p className="source">
                <PhoneIcon /> Read on this phone
              </p>
            </div>
          </>
        )}

        {stations.map((s, i) => {
          const o = overrides[s.source] ?? {}
          const isGuess = s.guess.includes('kg')
          const missing = s.kg === null
          const dashed = firstOpen !== -1 && i >= firstOpen
          return (
            <div className={`row stn${dashed ? ' dashed' : ''}`} key={s.source + i}>
              <Rail kind={isGuess || missing ? 'open' : 'station'} ticks={s.sets} />
              <div className="stnbody">
                <div className="r1">
                  <h2>{s.name}</h2>
                  {missing ? (
                    <span className="guess">
                      <em>No weight</em>
                    </span>
                  ) : (
                    <span className={isGuess ? 'guess' : undefined}>
                      {isGuess && <em>Guess</em>}
                      <span className="kg">
                        {fmtKg(s.kg!)}
                        <span>kg</span>
                      </span>
                    </span>
                  )}
                </div>
                <div className="r2">
                  <span className="sr">{fmtWork(s)}</span>
                  <span className="unit">{s.seconds !== null ? 'sets × hold' : 'sets × reps'}</span>
                </div>
                {(isGuess || missing) && (
                  <Notice
                    kg={s.kg}
                    editing={missing || !!o.editing}
                    onYes={() => patch(s.source, { confirmed: true })}
                    onChange={() => patch(s.source, { editing: true })}
                    onSet={(kg) => patch(s.source, { kg, editing: false })}
                  />
                )}
              </div>
            </div>
          )
        })}

        {stations.length > 0 && (
          <div className={`row tail${firstOpen !== -1 ? ' dashed' : ''}`}>
            <Rail kind="pass" />
          </div>
        )}
      </main>

      <div className="dock">
        <div className="entry">
          <textarea
            ref={field}
            className="field"
            rows={1}
            value={words}
            placeholder="Say what you did"
            aria-label="Say what you did"
            autoFocus
            onChange={(e) => {
              setWords(e.target.value)
              setSaved(null)
            }}
            onKeyDown={(e) => {
              if (e.key === 'Enter' && (e.metaKey || e.ctrlKey)) save()
            }}
          />
        </div>
        <button className="save" disabled={!stations.length} onClick={save}>
          <span className="roundel" aria-hidden="true" />
          <span>
            {stations.length === 0
              ? 'Save session'
              : open > 0
                ? `Save session, ${open} to check`
                : 'Save session'}
          </span>
          <ArrowIcon />
        </button>
      </div>
    </>
  )
}

/** The left gutter of a row: this row's piece of the route, and what sits on it. */
function Rail({ kind, ticks = 0 }: { kind: 'origin' | 'pass' | 'station' | 'open'; ticks?: number }) {
  return (
    <div className="rail" aria-hidden="true">
      <span className="track" />
      {kind === 'origin' && <span className="origin" />}
      {kind === 'station' && <span className="dot" />}
      {kind === 'open' && <span className="dot open" />}
      {ticks > 0 && (
        <span className="ticks">
          {Array.from({ length: Math.min(ticks, 8) }, (_, i) => (
            <i key={i} style={{ animationDelay: `${120 + i * 45}ms` }} />
          ))}
        </span>
      )}
    </div>
  )
}

function Notice({
  kg,
  editing,
  onYes,
  onChange,
  onSet,
}: {
  kg: number | null
  editing: boolean
  onYes: () => void
  onChange: () => void
  onSet: (kg: number) => void
}) {
  const [value, setValue] = useState(kg === null ? '' : String(kg))
  const n = Number(value)
  const ok = value.trim() !== '' && Number.isFinite(n) && n >= 0 && n <= 500

  if (editing) {
    return (
      <form
        className="ask"
        onSubmit={(e) => {
          e.preventDefault()
          if (ok) onSet(n)
        }}
      >
        <label>
          <span>{kg === null ? 'No weight typed' : 'Weight'}</span>
          <span className="kgin">
            <input
              inputMode="decimal"
              value={value}
              onChange={(e) => setValue(e.target.value)}
              aria-label="Weight in kg"
              autoFocus={kg !== null}
            />
            kg
          </span>
        </label>
        <div className="btns">
          <button className="btn yes" disabled={!ok}>
            Set
          </button>
        </div>
      </form>
    )
  }
  return (
    <div className="ask">
      <p>
        <b>
          {fmtKg(kg!)}
          <span>kg,</span>
        </b>
        like last time?
      </p>
      <div className="btns">
        <button className="btn yes" onClick={onYes}>
          Yes
        </button>
        <button className="btn" onClick={onChange}>
          Change
        </button>
      </div>
    </div>
  )
}

/** The week as four lines. Dots are days with a saved session on that line. */
function Network({ stops, active, today }: { stops: Record<Line, number[]>; active: Line | null; today: number }) {
  const y = (l: Line) => 14 + LINES.indexOf(l) * 12
  const x = (day: number) => 150 + day * 40
  const ay = active ? y(active) : 0
  return (
    <div className="network">
      <div className="legend">
        <span>This week</span>
        <ul>
          {LINES.map((l) => (
            <li key={l} className={l === active ? 'on' : undefined}>
              <i style={{ background: `var(--${l})` }} />
              {LINE_NAME[l]}
            </li>
          ))}
        </ul>
      </div>
      <svg viewBox="0 0 412 92" role="img" aria-label="Sessions this week by line">
        <rect x={x(today) - 14} y="2" width="28" height="72" rx="6" className="todaycol" />
        {LINES.map((l) => (
          <path key={l} d={`M412 ${y(l)}H120`} stroke={`var(--${l})`} strokeWidth="3.5" />
        ))}
        {active && (
          <>
            <path d={`M120 ${ay}H96`} stroke={`var(--${active})`} strokeWidth="3.5" />
            <path
              className="drop"
              d={`M96 ${ay}L52 ${ay + 44}V92`}
              stroke={`var(--${active})`}
              strokeWidth="10"
              strokeLinejoin="round"
              fill="none"
            />
            <circle cx="96" cy={ay} r="7.5" className="interchange" />
          </>
        )}
        {LINES.map((l) =>
          stops[l].map((d) => <circle key={l + d} cx={x(d)} cy={y(l)} r="4.5" className="stop" />),
        )}
        {DAYS.map((d, i) => (
          <text key={i} x={x(i)} y="70" className={i === today ? 'day on' : 'day'}>
            {d}
          </text>
        ))}
      </svg>
    </div>
  )
}

/* ------------------------------------------------------------ History */

function History({ sessions }: { sessions: Session[] }) {
  if (!sessions.length)
    return (
      <main className="page">
        <p className="empty">Nothing saved yet. Your sessions will appear here as routes.</p>
      </main>
    )
  return (
    <main className="page history">
      {[...sessions].reverse().map((s) => (
        <article key={s.id} style={{ ['--line' as string]: `var(--${s.line})` }}>
          <header>
            <h2>
              <i /> {LINE_NAME[s.line]} line
            </h2>
            <time dateTime={s.at}>{fmtDate(new Date(s.at))}</time>
          </header>
          <p className="said">{s.words}</p>
          <ul>
            {s.stations.map((st, i) => (
              <li key={i}>
                <span>{st.name}</span>
                <span>{fmtWork(st)}</span>
                <span>{st.kg === null ? 'no weight' : `${fmtKg(st.kg)} kg`}</span>
              </li>
            ))}
          </ul>
        </article>
      ))}
    </main>
  )
}

/* ---------------------------------------------------------------- Nav */

function Nav({ tab, onTab }: { tab: Tab; onTab: (t: Tab) => void }) {
  const items: Array<[Tab, string, React.ReactNode]> = [
    ['log', 'Log', <path key="p" d="M9 3v4.5M9 16.5V21M15 9.5h5M15 14.5h5M13.400 12a4.400 4.400 0 1 1-8.800 0 4.400 4.400 0 0 1 8.800 0Z" />],
    ['today', 'Today', <path key="p" d="M6.500 5h11A2.500 2.500 0 0 1 20 7.500V18a2.500 2.500 0 0 1-2.500 2.500h-11A2.500 2.500 0 0 1 4 18V7.500A2.500 2.500 0 0 1 6.500 5ZM4 10h16M8.500 3v4M15.500 3v4" />],
    ['history', 'History', <path key="p" d="M20.600 12a8.600 8.600 0 1 1-17.200 0 8.600 8.600 0 0 1 17.200 0ZM12 7.400V12l3.200 2" />],
    ['insights', 'Insights', <path key="p" d="M6 20v-6M12 20V5M18 20V10" />],
  ]
  return (
    <nav className="nav" aria-label="Main">
      {items.map(([id, label, icon]) => (
        <button key={id} className={id === tab ? 'cur' : undefined} aria-current={id === tab ? 'page' : undefined} onClick={() => onTab(id)}>
          <span className="pill">
            <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
              {icon}
            </svg>
          </span>
          {label}
        </button>
      ))}
    </nav>
  )
}

const PhoneIcon = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true">
    <rect x="6.5" y="2.5" width="11" height="19" rx="2.5" />
    <path d="M10.500 18h3" />
  </svg>
)

const ArrowIcon = () => (
  <svg className="arrow" width="28" height="28" viewBox="0 0 28 28" fill="none" stroke="currentColor" strokeWidth="3.2" strokeLinecap="square" aria-hidden="true">
    <path d="M4 14h18M14 5.500l8.500 8.500-8.500 8.500" />
  </svg>
)
