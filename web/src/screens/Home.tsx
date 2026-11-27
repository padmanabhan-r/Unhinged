import { useEffect, useMemo, useState } from 'react'
import { writeSummary, type Served } from '../lib/ai'
import { firebaseConfigured } from '../lib/firebase'
import { fmtKg, fmtWork } from '../lib/format'
import type { Plan, Session, Suggestion } from '../lib/model'
import { upNextDay } from '../lib/planImport'
import { factsKey, progress, progressFacts, progressLine } from '../lib/progress'
import { todayView } from '../lib/today'
import { usual } from '../lib/depth'
import type { Line } from '../lib/lifts'
import { Dials } from './Dials'
import { WeekStrip } from './Detail'
import { Insights } from './Insights'
import { ArrowIcon } from './Log'
import { useShowWhere } from '../lib/showWhere'
import { unitLabel } from '../lib/units'

// The last summary a model wrote, kept so it is only asked for again when the facts behind it change.
const KEY = 'unhinged.summary.v1'
interface Written {
  key: string
  text: string
  served: Served
  at: string
}

function readWritten(): Written | null {
  try {
    const raw = localStorage.getItem(KEY)
    return raw ? (JSON.parse(raw) as Written) : null
  } catch {
    return null
  }
}

function keepWritten(w: Written): void {
  try {
    localStorage.setItem(KEY, JSON.stringify(w))
  } catch {
    // Storage full or blocked: it is asked for again next time.
  }
}

/** Up to three of a planned session's lifts and activities, as short lines. */
function items(s: Suggestion): Array<[string, string]> {
  const lifts = s.lifts.map((l): [string, string] => [
    l.name,
    [fmtWork(l), l.kg !== null ? `${fmtKg(l.kg)} ${unitLabel()}` : ''].filter(Boolean).join(' · '),
  ])
  const acts = (s.activities ?? []).map((a): [string, string] => [a.name, `${a.minutes} min`])
  return [...lifts, ...acts]
}

/**
 * The first screen: how the person is doing. A sentence on progress (counted in code, phrased by a model where
 * one can answer), the week's dials, what looks off, the next session, then the week map and best lifts.
 */
/** Lines to start from on an empty Home: one tap opens Log with the line read. */
const EXAMPLES = [
  'bench 4x8 @60, squats 5x5 @80',
  '5k run in 28 min',
  'badminton 1 hr',
  'yoga 30 min, then a 20 min walk',
]

export function Home({
  sessions,
  suggestions,
  onLog,
  onPlan,
  onTry,
  onSample,
  onLine,
  onDay,
  plan = null,
  onPlanDay,
}: {
  sessions: Session[]
  suggestions: Suggestion[]
  /** The imported plan in use: with nothing planned, its next day is offered for tomorrow. */
  plan?: Plan | null
  /** Sets that day of the plan as tomorrow's session. */
  onPlanDay?: (day: number) => void
  onLog: () => void
  onPlan: () => void
  /** Opens Log with this line already typed and read. */
  onTry?: (line: string) => void
  /** Fills an empty log with the labelled sample data. */
  onSample?: () => void
  /** Opens a line's page from its dial. */
  onLine?: (line: Line) => void
  /** Opens History at a day. */
  onDay?: (day: string) => void
}) {
  const p = useMemo(() => progress(sessions, new Date()), [sessions])
  const u = useMemo(() => usual(sessions, new Date()), [sessions])
  // The dials count up the first time Home is shown each day, and are drawn still after that.
  const [count] = useState(() => {
    const today = new Date().toDateString()
    try {
      if (localStorage.getItem('unhinged.counted.v1') === today) return false
      localStorage.setItem('unhinged.counted.v1', today)
    } catch {
      return false
    }
    return true
  })
  const facts = progressFacts(p)
  const key = factsKey(facts)
  const [written, setWritten] = useState<Written | null>(readWritten)
  const showWhere = useShowWhere()

  // A model phrases the facts: on this device when it can, in the cloud otherwise. Until it answers, and
  // whenever it cannot, the sentence written by code stands.
  useEffect(() => {
    if (p.empty || !firebaseConfigured || written?.key === key) return
    let live = true
    void writeSummary(facts).then((r) => {
      if (!r) return
      const w: Written = {
        key,
        text: r.text,
        served: r.served,
        at: new Date().toISOString(),
      }
      keepWritten(w)
      if (live) setWritten(w)
    })
    return () => {
      live = false
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, p.empty])

  const model = written?.key === key ? written : null
  const view = todayView(suggestions, sessions, new Date())
  const next = view.kind === 'plan' ? view : null
  const shown = next ? items(next.suggestion) : []
  // With nothing planned and a plan in use, the day after the one last done is offered.
  const upNext = !next && plan && plan.days.length && onPlanDay ? upNextDay(plan, sessions) : -1
  const planDay = upNext >= 0 && plan ? plan.days[upNext] : null

  return (
    <>
      <main className="page home">
        {p.empty ? (
          <>
            <section className="homeempty">
              <h2>No plan? Start with what you did</h2>
              <p>
                Type or say a workout the way you would text a friend. Unhinged turns it into sets and minutes, and your
                week builds from there.
              </p>
              <div className="choices">
                <button className="choice" onClick={onLog}>
                  <span className="mark roundel" aria-hidden="true" />
                  <b>Log a workout</b>
                  <span>What you did today, in your own words</span>
                </button>
                <button className="choice" onClick={onPlan}>
                  <span className="mark planned" aria-hidden="true" />
                  <b>Plan a session</b>
                  <span>Type one, or bring a plan from a photo</span>
                </button>
              </div>
              <h3 className="trylabel">Or tap one to see how it is read</h3>
              <div className="trylines">
                {EXAMPLES.map((e) => (
                  <button key={e} className="tryline" onClick={() => onTry?.(e)}>
                    {e}
                  </button>
                ))}
              </div>
              {onSample && (
                <button className="change sample" onClick={onSample}>
                  Or see it with sample data
                </button>
              )}
            </section>
            <Dials sessions={sessions} active={null} drop={false} />
            <section className="willsay" aria-label="What Home will tell you">
              <h3>Once you log, Home tells you</h3>
              <ul>
                <li style={{ ['--line' as string]: 'var(--strength)' }}>
                  <i aria-hidden="true" />
                  <span>How this week compares with the last, in a line</span>
                </li>
                <li style={{ ['--line' as string]: 'var(--sport)' }}>
                  <i aria-hidden="true" />
                  <span>What needs attention: a lopsided week, a week far over your usual, no rest day</span>
                </li>
                <li style={{ ['--line' as string]: 'var(--cardio)' }}>
                  <i aria-hidden="true" />
                  <span>Your next session, written for you or set by you</span>
                </li>
              </ul>
            </section>
          </>
        ) : (
          <>
            <section className="homesum" aria-live="polite">
              <h2>How you&rsquo;re doing</h2>
              <p key={model ? 'model' : 'code'}>{model?.text ?? progressLine(p)}</p>
              {model && showWhere && (
                <span className={`servedtag ${model.served}`}>
                  {model.served === 'on-device' ? 'Written on this device' : 'Written in the cloud'}
                </span>
              )}
            </section>
            <Dials sessions={sessions} active={null} drop={false} usual={u} onOpen={onLine} count={count} />
            <WeekStrip sessions={sessions} now={new Date()} onDay={onDay} />
            {p.attention.length > 0 && (
              <section className="attention" aria-label="Needs attention">
                <h2>Needs attention</h2>
                <ul>
                  {p.attention.map((a) => (
                    <li key={a.kind + a.text} style={{ ['--line' as string]: `var(--${a.line})` }}>
                      <i aria-hidden="true" />
                      <span>{a.text}</span>
                    </li>
                  ))}
                </ul>
              </section>
            )}
          </>
        )}

        {(!p.empty || next) && (
          <section className="nextcard" aria-label="Next session">
            <h2>Next session</h2>
            {next ? (
              <button className="card" onClick={onPlan}>
                <b>{next.when === 'today' ? 'Today' : 'Tomorrow'}</b>
                <p className="why">{next.suggestion.why}</p>
                <ul>
                  {shown.slice(0, 3).map(([name, work], i) => (
                    <li key={i}>
                      <span>{name}</span>
                      <span>{work}</span>
                    </li>
                  ))}
                </ul>
                {shown.length > 3 && <p className="more">+ {shown.length - 3} more</p>}
                <span className="open">Open plan</span>
              </button>
            ) : planDay ? (
              <div className="card quietcard upnext">
                <b>Next in your plan</b>
                <p className="why">
                  {planDay.name}, day {upNext + 1} of {plan!.days.length}
                </p>
                <ul>
                  {planDay.lifts.slice(0, 3).map((l, i) => (
                    <li key={i}>
                      <span>{l.name}</span>
                      <span>{fmtWork(l)}</span>
                    </li>
                  ))}
                </ul>
                {planDay.lifts.length > 3 && <p className="more">+ {planDay.lifts.length - 3} more</p>}
                <button className="change" onClick={() => onPlanDay!(upNext)}>
                  Use it for tomorrow
                </button>
              </div>
            ) : (
              <div className="card quietcard">
                <p>Nothing planned yet</p>
                <button className="change" onClick={onPlan}>
                  Plan it
                </button>
              </div>
            )}
          </section>
        )}

        {!p.empty && <Insights sessions={sessions} embedded />}
      </main>
      {!p.empty && (
        <div className="dock">
          <button className="save" onClick={onLog}>
            <span className="roundel" aria-hidden="true" />
            <span>Log a workout</span>
            <ArrowIcon />
          </button>
        </div>
      )}
    </>
  )
}
