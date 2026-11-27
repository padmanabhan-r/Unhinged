import { useEffect, useMemo, useRef, useState } from 'react'
import type { Line } from '../lib/lifts'
import type { Session } from '../lib/model'
import { readLine, sessionLine } from '../lib/parse'
import { Dials } from './Dials'
import { ArrowIcon, Rail } from './Log'
import { unitLabel } from '../lib/units'

// First launch, and again from Settings: four short pages on what the app is and how it works, each drawn
// with the app's own pieces rather than pictures. Arrow keys and a swipe move between them.

const PAGES: Array<{ line: Line; title: string; body: string }> = [
  {
    line: 'strength',
    title: 'Messy workouts in.\nClean logs out.',
    body: 'Lifting, a run, a game of badminton, a class: say what you did, the way you would text it. Unhinged counts it for you.',
  },
  {
    line: 'sport',
    title: 'Four lines. All of it counts.',
    body: 'Strength counts sets. Cardio, Sport and Mobility count minutes. Whatever the day allowed lands on one of them, and anything can be fixed with a tap.',
  },
  {
    line: 'cardio',
    title: 'See how your week is going',
    body: 'Home sums up your week and points out what needs attention, like a side you keep skipping or a week with no rest day.',
  },
  {
    line: 'mobility',
    title: 'Tomorrow, sorted',
    body: 'A session for the next day is suggested from what you have done. Change it, type your own, or bring a plan from a photo.',
  },
]

/** The last page, offered while not signed in: the log on every device. */
const ACCOUNT_PAGE = {
  line: 'strength' as Line,
  title: 'Your log on every device',
  body: 'Sign in with Google and what you log on your phone shows up on the web, and back again. Notes about your body stay on the device you wrote them on.',
}

const ink = (line: Line) => ({ ['--line' as string]: `var(--${line})` })

/** A week to show on the dials page: read from lines, as the app reads them, all today. */
function demoWeek(): Session[] {
  const now = new Date().toISOString()
  return ['bench 4x8 @60, squats 5x5 @80, rows 5x5 @50', '5k run in 28 min', 'badminton 1 hr'].map((words, i) => {
    const read = readLine(words)
    const stations = read.flatMap((r) => (r.kind === 'lift' ? [r.station] : []))
    const classes = read.flatMap((r) => (r.kind === 'class' ? [r.block] : []))
    return {
      id: `tour-${i}`,
      at: now,
      words,
      line: sessionLine(stations, classes),
      stations,
      classes,
      readBy: 'rules',
    }
  })
}

/** Page 1: a line as typed, and the stations it becomes. */
function Typed() {
  return (
    <>
      <div className="row" style={ink('strength')}>
        <Rail kind="origin" />
        <div className="words">
          <small>You type</small>
          <p>bench 4x8 @60, badminton 1 hr</p>
        </div>
      </div>
      <div className="row stn" style={ink('strength')}>
        <Rail kind="station" ticks={4} />
        <div className="stnbody" style={{ animationDelay: '260ms' }}>
          <div className="r1">
            <h2>Bench press</h2>
            <span className="kg">
              60<span>{unitLabel()}</span>
            </span>
          </div>
          <div className="r2">
            <span className="sr">4 × 8</span>
            <span className="unit">sets × reps</span>
          </div>
        </div>
      </div>
      <div className="row stn klass" style={ink('sport')}>
        <Rail kind="class" />
        <div className="stnbody" style={{ animationDelay: '420ms' }}>
          <div className="r1">
            <h2>Badminton</h2>
            <span className="kg">
              60<span>min</span>
            </span>
          </div>
          <div className="r2">
            <span className="unit">Sport line</span>
          </div>
        </div>
      </div>
      <div className="row tail" style={ink('sport')}>
        <Rail kind="pass" />
      </div>
    </>
  )
}

const LINE_MAP: Array<{ line: Line; name: string; counts: string; stops: string[] }> = [
  { line: 'strength', name: 'Strength', counts: 'sets', stops: ['Bench press', 'Squats', 'Pull-ups'] },
  { line: 'cardio', name: 'Cardio', counts: 'minutes', stops: ['Run', 'Ride', 'Swim'] },
  { line: 'sport', name: 'Sport', counts: 'minutes', stops: ['Badminton', 'Football', 'Climbing'] },
  { line: 'mobility', name: 'Mobility', counts: 'minutes', stops: ['Yoga', 'Pilates', 'Stretching'] },
]

/** Page 2: the four lines as a small transit map, each with a few of its stations. */
function LineMap() {
  return (
    <ul className="linemap">
      {LINE_MAP.map((l, i) => (
        <li key={l.line} style={{ ...ink(l.line), animationDelay: `${i * 90}ms` }}>
          <h3>
            {l.name}
            <small>{l.counts}</small>
          </h3>
          <ol>
            {l.stops.map((x) => (
              <li key={x}>{x}</li>
            ))}
          </ol>
        </li>
      ))}
    </ul>
  )
}

/** Page 3: the week's dials, the line Home writes, and something that needs attention. */
function Week({ sessions }: { sessions: Session[] }) {
  return (
    <>
      <section className="homesum tourcard">
        <h3>How you&rsquo;re doing</h3>
        <p>A strong start: two strength days and a run. Pull has had no sets yet this week.</p>
      </section>
      <Dials sessions={sessions} active={null} drop={false} />
      <section className="attention tourattn" aria-label="Needs attention">
        <h3>Needs attention</h3>
        <ul>
          <li style={ink('strength')}>
            <i aria-hidden="true" />
            <span>Push 14 sets, pull 0 this week: lopsided</span>
          </li>
        </ul>
      </section>
    </>
  )
}

function Planned() {
  const lifts = [
    ['Barbell row', '3 × 8', '50'],
    ['Lat pulldown', '3 × 10', '45'],
    ['Face pull', '3 × 15', '15'],
  ]
  return (
    <>
      <section className="homesum tourcard">
        <h3>Tomorrow</h3>
        <p>Pull has rested longest this week, so tomorrow is back and biceps.</p>
      </section>
      {lifts.map(([name, work, kg], i) => (
        <div className="row stn" key={name} style={ink('strength')}>
          <Rail kind="planned" ticks={3} />
          <div className="stnbody" style={{ animationDelay: `${i * 80}ms` }}>
            <div className="r1">
              <h2>{name}</h2>
              <span className="kg">
                {kg}
                <span>{unitLabel()}</span>
              </span>
            </div>
            <div className="r2">
              <span className="sr">{work}</span>
              <span className="unit">sets × reps</span>
            </div>
          </div>
        </div>
      ))}
      <div className="row tail" style={ink('strength')}>
        <Rail kind="pass" />
      </div>
    </>
  )
}

/** Page 5: the same session on a phone and on a computer, joined by the red line. */
function Devices() {
  const station = (
    <div className="minist">
      <span className="ministrail" />
      <div>
        <b>Bench press</b>
        <span>4 × 8 · 60 {unitLabel()}</span>
      </div>
    </div>
  )
  return (
    <div className="devices" style={ink('strength')}>
      <div className="device phone">
        <small>Phone</small>
        {station}
      </div>
      <div className="devlink" aria-hidden="true">
        <i />
      </div>
      <div className="device laptop">
        <small>Web</small>
        {station}
      </div>
    </div>
  )
}

export function Tour({
  onSkip,
  onLog,
  onSample,
  replay = false,
  account,
}: {
  /** Skip, from any page. */
  onSkip: () => void
  /** The last page's main button when there is no account page: log what was done. */
  onLog: () => void
  /** Start with the labelled sample data. Left out when there is already something logged. */
  onSample?: () => void
  /** Opened again from Settings: the last button is Done. */
  replay?: boolean
  /** Offered when signing in is possible and nobody is signed in. */
  account?: { busy: boolean; error: string | null; onSignIn: () => void }
}) {
  const [page, setPage] = useState(0)
  const [dir, setDir] = useState<1 | -1>(1)
  const week = useMemo(demoWeek, [])
  const pages = account ? [...PAGES, ACCOUNT_PAGE] : PAGES
  const last = page === pages.length - 1
  const go = (to: number) => {
    if (to < 0 || to >= pages.length || to === page) return
    setDir(to > page ? 1 : -1)
    setPage(to)
  }

  // Arrow keys move between pages.
  const goRef = useRef(go)
  goRef.current = go
  const pageRef = useRef(page)
  pageRef.current = page
  useEffect(() => {
    const key = (e: KeyboardEvent) => {
      if (e.key === 'ArrowRight') goRef.current(pageRef.current + 1)
      if (e.key === 'ArrowLeft') goRef.current(pageRef.current - 1)
    }
    window.addEventListener('keydown', key)
    return () => window.removeEventListener('keydown', key)
  }, [])

  // A swipe moves between pages on a touch screen.
  const touch = useRef<{ x: number; y: number } | null>(null)
  const p = pages[page]

  return (
    <div className="app solo tourapp" style={ink(p.line)}>
      <header className="head tourhead">
        <h1 className="wordmark">
          Unhinged<small>The Workout Tracker</small>
        </h1>
        <button className="change" onClick={onSkip}>
          Skip
        </button>
      </header>
      <div className="stage">
        <main
          className="page log tour"
          aria-roledescription="carousel"
          onTouchStart={(e) =>
            (touch.current = {
              x: e.touches[0].clientX,
              y: e.touches[0].clientY,
            })
          }
          onTouchEnd={(e) => {
            const t = touch.current
            touch.current = null
            if (!t) return
            const dx = e.changedTouches[0].clientX - t.x
            const dy = e.changedTouches[0].clientY - t.y
            if (Math.abs(dx) > 48 && Math.abs(dx) > Math.abs(dy) * 1.5) go(page + (dx < 0 ? 1 : -1))
          }}
        >
          <section
            key={page}
            className={dir > 0 ? 'tourpage next' : 'tourpage back'}
            aria-label={`${page + 1} of ${pages.length}`}
          >
            <div className="pitch">
              <h2>{p.title}</h2>
              <p>{p.body}</p>
            </div>
            <div className="tourpic" aria-hidden="true">
              {page === 0 && <Typed />}
              {page === 1 && <LineMap />}
              {page === 2 && <Week sessions={week} />}
              {page === 3 && <Planned />}
              {page === 4 && <Devices />}
            </div>
          </section>
        </main>

        <div className="dock tourdock">
          <nav className="tournav" aria-label="Tour">
            {page > 0 ? (
              <button className="change" onClick={() => go(page - 1)}>
                Back
              </button>
            ) : (
              <span />
            )}
            <div className="dots" role="tablist" aria-label="Pages">
              {pages.map((x, i) => (
                <button
                  key={i}
                  role="tab"
                  aria-selected={i === page}
                  aria-label={`Page ${i + 1}: ${x.title.replace('\n', ' ')}`}
                  className={i === page ? 'cur' : undefined}
                  style={ink(x.line)}
                  onClick={() => go(i)}
                />
              ))}
            </div>
          </nav>
          {last && account ? (
            <>
              <button className="save" disabled={account.busy} onClick={account.onSignIn}>
                <span className="roundel" aria-hidden="true" />
                <span>{account.busy ? 'Signing in' : 'Continue with Google'}</span>
                <ArrowIcon />
              </button>
              <button className="btn wide" onClick={onSkip}>
                Not now
              </button>
              {account.error && (
                <p className="acerror" role="alert">
                  {account.error}
                </p>
              )}
            </>
          ) : last && replay ? (
            <button className="save" onClick={onSkip}>
              <span className="roundel" aria-hidden="true" />
              <span>Done</span>
              <ArrowIcon />
            </button>
          ) : last ? (
            <>
              <button className="save" onClick={onLog}>
                <span className="roundel" aria-hidden="true" />
                <span>Log my first workout</span>
                <ArrowIcon />
              </button>
              {onSample && (
                <button className="btn wide" onClick={onSample}>
                  Try it with sample data
                </button>
              )}
            </>
          ) : (
            <button className="save" onClick={() => go(page + 1)}>
              <span className="roundel" aria-hidden="true" />
              <span>Next</span>
              <ArrowIcon />
            </button>
          )}
          {(page === 0 || last) && (
            <footer>
            <p className="smallprint">
              For adults (18+). Unhinged keeps a log of what you tell it. It does not give medical advice.{' '}
              <a href="/privacy">Privacy</a>
            </p>
            </footer>
          )}
        </div>
      </div>
    </div>
  )
}
