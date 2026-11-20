import { useState } from 'react'
import { fmtKg, fmtMinutes, LINE_NAME, LINES } from '../lib/format'
import { bestLifts, classesInRange, daysSince, setsInRange, weekRange, type Best } from '../lib/insights'
import { MUSCLE_NAME, MUSCLES } from '../lib/lifts'
import type { Session } from '../lib/model'
import { dayLabel } from '../lib/week'
import { Dials } from './Dials'

const MAX_TICKS = 30
const BESTS_SHOWN = 6

const fmtDay = (d: Date) => d.toLocaleDateString('en-GB', { day: 'numeric', month: 'short' })

function sinceLabel(days: number | null): string {
  if (days === null) return 'Not logged yet'
  if (days === 0) return 'Today'
  if (days === 1) return 'Yesterday'
  return `${days} days ago`
}

function bestLabel(b: Best): { value: string; unit: string; detail: string } {
  if (b.by === 'kg') return { value: fmtKg(b.kg!), unit: 'kg', detail: b.reps !== null ? `× ${b.reps}` : '' }
  if (b.by === 'seconds') return { value: String(b.seconds), unit: 'sec', detail: 'hold' }
  return { value: String(b.reps ?? 0), unit: 'reps', detail: 'no weight' }
}

/**
 * The week as a network: each line carries its muscles as stations, each set is a tick.
 * Every number here is counted in code from saved sessions (see lib/insights.ts).
 */
export function Insights({ sessions }: { sessions: Session[] }) {
  const [offset, setOffset] = useState(0)
  const [allBests, setAllBests] = useState(false)
  const now = new Date()
  const { start, end } = weekRange(now, offset)
  const lastDay = new Date(end.getTime() - 864e5)

  const week = setsInRange(sessions, start, end)
  const since = daysSince(sessions, now)
  const bests = bestLifts(sessions)
  const classes = classesInRange(sessions, start, end)
  const hasEarlier = sessions.some((s) => new Date(s.at).getTime() < start.getTime())
  const title = offset === 0 ? 'This week' : offset === -1 ? 'Last week' : `${-offset} weeks ago`

  return (
    <main className="page insights">
      <div className="weekbar">
        <button aria-label="Earlier week" disabled={!hasEarlier} onClick={() => setOffset((o) => o - 1)}>
          <Chevron dir="left" />
        </button>
        <div aria-live="polite">
          <h2>{title}</h2>
          <p>
            {fmtDay(start)} to {fmtDay(lastDay)}
          </p>
        </div>
        <button aria-label="Later week" disabled={offset === 0} onClick={() => setOffset((o) => o + 1)}>
          <Chevron dir="right" />
        </button>
      </div>

      <p className="weektotal">
        <b>{week.sets}</b> {week.sets === 1 ? 'set' : 'sets'} in <b>{week.sessions}</b>{' '}
        {week.sessions === 1 ? 'session' : 'sessions'}
        {sessions.length === 0 && <span>Log a session and this map fills in.</span>}
      </p>

      <Dials key={`d${offset}`} sessions={sessions} active={null} offset={offset} drop={false} />

      {/* Re-keyed by week so the ticks count in again when the week changes. */}
      <div className="map" key={offset}>
        {LINES.map((line) => (
          <section key={line} style={{ ['--line' as string]: `var(--${line})` }}>
            <header>
              <i />
              <h3>{LINE_NAME[line]}</h3>
              <span className="tot">
                <b>{week.lines[line]}</b> {week.lines[line] === 1 ? 'set' : 'sets'}
              </span>
            </header>
            <ol>
              {MUSCLES[line].map((m) => {
                const sets = week.muscles[m]
                return (
                  <li key={m} className={sets ? undefined : 'idle'}>
                    <span className="mrail" aria-hidden="true">
                      <span className="mdot" />
                    </span>
                    <div className="mhead">
                      <h4>{MUSCLE_NAME[m]}</h4>
                      <span className="msets">
                        <b>{sets}</b>
                        <span>{sets === 1 ? 'set' : 'sets'}</span>
                      </span>
                    </div>
                    <div className="mfoot">
                      <span className={`since${since[m] !== null && since[m] > 7 ? ' long' : ''}`}>
                        <span className="vh">Last trained: </span>
                        {sinceLabel(since[m])}
                      </span>
                      {sets > 0 && (
                        <span className="tks" aria-hidden="true">
                          {Array.from({ length: Math.min(sets, MAX_TICKS) }, (_, i) => (
                            <i key={i} style={{ animationDelay: `${80 + i * 22}ms` }} />
                          ))}
                        </span>
                      )}
                    </div>
                  </li>
                )
              })}
              {week.other[line] > 0 && (
                <li className="other">
                  <span className="mrail" aria-hidden="true" />
                  <div className="mhead">
                    <h4>Other lifts</h4>
                    <span className="msets">
                      <b>{week.other[line]}</b>
                      <span>{week.other[line] === 1 ? 'set' : 'sets'}</span>
                    </span>
                  </div>
                </li>
              )}
            </ol>
          </section>
        ))}
      </div>

      {classes.count > 0 && (
        <section className="block">
          <header>
            <h3>Classes</h3>
            <span className="tot">
              <b>{classes.count}</b> in <b>{fmtMinutes(classes.minutes)}</b>
            </span>
          </header>
          <ul className="rows">
            {classes.byName.map((c) => (
              <li key={c.name} style={{ ['--line' as string]: `var(--${c.line})` }}>
                <i />
                <span className="rname">{c.name}</span>
                <span className="rnote">{c.count === 1 ? 'once' : `${c.count} times`}</span>
                <span className="rval">{fmtMinutes(c.minutes)}</span>
              </li>
            ))}
          </ul>
        </section>
      )}

      <section className="block">
        <header>
          <h3>Best lifts</h3>
          <span className="tot">All time</span>
        </header>
        {bests.length === 0 ? (
          <p className="none">Your heaviest set of each lift will be kept here.</p>
        ) : (
          <>
            <ul className="rows">
              {(allBests ? bests : bests.slice(0, BESTS_SHOWN)).map((b) => {
                const l = bestLabel(b)
                return (
                  <li key={b.name} style={{ ['--line' as string]: `var(--${b.line})` }}>
                    <i />
                    <span className="rname">{b.name}</span>
                    <span className="rnote">{dayLabel(new Date(b.at), now)}</span>
                    <span className="rval">
                      {l.value}
                      <small>{l.unit}</small>
                      {l.detail && <em>{l.detail}</em>}
                    </span>
                  </li>
                )
              })}
            </ul>
            {bests.length > BESTS_SHOWN && (
              <button className="change more" onClick={() => setAllBests((v) => !v)}>
                {allBests ? 'Show fewer' : `Show all ${bests.length}`}
              </button>
            )}
          </>
        )}
      </section>
    </main>
  )
}

const Chevron = ({ dir }: { dir: 'left' | 'right' }) => (
  <svg width="22" height="22" viewBox="0 0 22 22" fill="none" stroke="currentColor" strokeWidth="2.8" strokeLinecap="square" aria-hidden="true">
    <path d={dir === 'left' ? 'M13.500 4.500 7 11l6.500 6.500' : 'M8.500 4.500 15 11l-6.500 6.500'} />
  </svg>
)
