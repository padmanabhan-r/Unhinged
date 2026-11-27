import { useState } from 'react'
import { fmtKg, fmtMinutes, GROUP_NAME, GROUPS, LINE_NAME, LINES } from '../lib/format'
import { bestLifts, daysSince, weekRange, weekTotals, type Best } from '../lib/insights'
import { MUSCLE_NAME, MUSCLES, type Line } from '../lib/lifts'
import type { Session } from '../lib/model'
import { dayLabel } from '../lib/week'
import { Dials } from './Dials'
import { unitLabel } from '../lib/units'

const MAX_TICKS = 30
const BESTS_SHOWN = 6

const fmtDay = (d: Date) => d.toLocaleDateString('en-GB', { day: 'numeric', month: 'short' })

function sinceLabel(days: number | null): string {
  if (days === null) return 'Not logged yet'
  if (days === 0) return 'Today'
  if (days === 1) return 'Yesterday'
  return `${days} days ago`
}

const sinceShort = (days: number | null) => (days === null ? 'never' : days === 0 ? 'today' : `${days}d`)

function bestLabel(b: Best): { value: string; unit: string; detail: string } {
  if (b.by === 'kg') return { value: fmtKg(b.kg!), unit: unitLabel(), detail: b.reps !== null ? `× ${b.reps}` : '' }
  if (b.by === 'seconds') return { value: String(b.seconds), unit: 'sec', detail: 'hold' }
  return { value: String(b.reps ?? 0), unit: 'reps', detail: 'no weight' }
}

const EMPTY: Record<Exclude<Line, 'strength'>, string> = {
  cardio: 'No runs, rides or swims',
  sport: 'No games',
  mobility: 'No yoga, Pilates or stretching',
}

/**
 * The week as a network of four lines. Strength carries the parts of the body as stations, each set a
 * tick; Cardio, Sport and Mobility carry whatever was done on them. Every number here is counted in
 * code from saved sessions (see lib/insights.ts).
 */
/** The week map and best lifts. `embedded` puts it inside Home, which shows this week's dials above it. */
export function Insights({ sessions, embedded = false, inSide = false }: { sessions: Session[]; embedded?: boolean; inSide?: boolean }) {
  const [offset, setOffset] = useState(0)
  const [allBests, setAllBests] = useState(false)
  const now = new Date()
  const { start, end } = weekRange(now, offset)
  const lastDay = new Date(end.getTime() - 864e5)

  const week = weekTotals(sessions, start, end)
  const since = daysSince(sessions, now)
  const bests = bestLifts(sessions)
  const hasEarlier = sessions.some((s) => new Date(s.at).getTime() < start.getTime())
  const title = offset === 0 ? 'This week' : offset === -1 ? 'Last week' : `${-offset} weeks ago`
  const minutes = LINES.reduce((n, l) => n + week.minutes[l], 0)

  return (
    <Shell className={embedded ? 'insights embedded' : 'page insights'} embedded={embedded} inSide={inSide}>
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
        Active <b>{week.activeDays}</b> of 7 days: <b>{week.sets}</b> {week.sets === 1 ? 'set' : 'sets'} and <b>{fmtMinutes(minutes)}</b>
        {sessions.length === 0 && <span>Log something and this map fills in.</span>}
      </p>

      {(!embedded || offset !== 0) && <Dials key={`d${offset}`} sessions={sessions} active={null} offset={offset} drop={false} />}

      {/* Re-keyed by week so the ticks count in again when the week changes. */}
      <div className="map" key={offset}>
        <section style={{ ['--line' as string]: 'var(--strength)' }}>
          <header>
            <i />
            <h3>{LINE_NAME.strength}</h3>
            <span className="tot">
              <b>{week.sets}</b> {week.sets === 1 ? 'set' : 'sets'}
              {week.minutes.strength > 0 && (
                <>
                  , <b>{fmtMinutes(week.minutes.strength)}</b>
                </>
              )}
            </span>
          </header>
          <ol>
            {GROUPS.map((g) => {
              const sets = week.groups[g]
              const groupSince = MUSCLES[g].reduce<number | null>((best, m) => {
                const d = since.muscles[m]
                return d === null ? best : best === null || d < best ? d : best
              }, null)
              return (
                <li key={g} className={sets ? undefined : 'idle'}>
                  <span className="mrail" aria-hidden="true">
                    <span className="mdot" />
                  </span>
                  <div className="mhead">
                    <h4>{GROUP_NAME[g]}</h4>
                    <span className="msets">
                      <b>{sets}</b>
                      <span>{sets === 1 ? 'set' : 'sets'}</span>
                    </span>
                  </div>
                  <div className="mfoot">
                    <span className={`since${groupSince !== null && groupSince > 7 ? ' long' : ''}`}>
                      <span className="vh">Last trained: </span>
                      {sinceLabel(groupSince)}
                    </span>
                    {sets > 0 && (
                      <span className="tks" aria-hidden="true">
                        {Array.from({ length: Math.min(sets, MAX_TICKS) }, (_, i) => (
                          <i key={i} style={{ animationDelay: `${80 + i * 22}ms` }} />
                        ))}
                      </span>
                    )}
                  </div>
                  {/* Each muscle in this part of the body: sets this week, and how long since it was trained. */}
                  <ul className="muscles">
                    {MUSCLES[g].map((m) => (
                      <li key={m} className={week.muscles[m] ? undefined : 'none'}>
                        <span>{MUSCLE_NAME[m]}</span>
                        <b>{week.muscles[m]}</b>
                        <em>
                          <span className="vh">last trained </span>
                          {sinceShort(since.muscles[m])}
                        </em>
                      </li>
                    ))}
                  </ul>
                </li>
              )
            })}
            {week.otherSets > 0 && (
              <li className="other">
                <span className="mrail" aria-hidden="true" />
                <div className="mhead">
                  <h4>Other lifts</h4>
                  <span className="msets">
                    <b>{week.otherSets}</b>
                    <span>{week.otherSets === 1 ? 'set' : 'sets'}</span>
                  </span>
                </div>
              </li>
            )}
            {week.activities.strength.map((a) => (
              <ActivityStation key={a.name} name={a.name} count={a.count} minutes={a.minutes} />
            ))}
          </ol>
        </section>

        {(['cardio', 'sport', 'mobility'] as const).map((line) => (
          <section key={line} style={{ ['--line' as string]: `var(--${line})` }}>
            <header>
              <i />
              <h3>{LINE_NAME[line]}</h3>
              <span className="tot">
                <b>{fmtMinutes(week.minutes[line])}</b>
              </span>
            </header>
            <ol>
              {week.activities[line].map((a) => (
                <ActivityStation key={a.name} name={a.name} count={a.count} minutes={a.minutes} />
              ))}
              {week.activities[line].length === 0 && (
                <li className="idle">
                  <span className="mrail" aria-hidden="true">
                    <span className="mdot" />
                  </span>
                  <div className="mhead">
                    <h4>{EMPTY[line]}</h4>
                  </div>
                  <div className="mfoot">
                    <span className={`since${since.lines[line] !== null && since.lines[line] > 7 ? ' long' : ''}`}>
                      <span className="vh">Last time: </span>
                      {sinceLabel(since.lines[line])}
                    </span>
                  </div>
                </li>
              )}
            </ol>
          </section>
        ))}
      </div>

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
                  <li key={b.name} style={{ ['--line' as string]: 'var(--strength)' }}>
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
    </Shell>
  )
}

/** Something done as time, as a station on its line: a run, a game, a class. */
function ActivityStation({ name, count, minutes }: { name: string; count: number; minutes: number }) {
  return (
    <li>
      <span className="mrail" aria-hidden="true">
        <span className="mdot" />
      </span>
      <div className="mhead">
        <h4>{name}</h4>
        <span className="msets">
          <b>{minutes}</b>
          <span>min</span>
        </span>
      </div>
      <div className="mfoot">
        <span className="since">{count === 1 ? 'Once' : `${count} times`}</span>
      </div>
    </li>
  )
}

const Chevron = ({ dir }: { dir: 'left' | 'right' }) => (
  <svg width="22" height="22" viewBox="0 0 22 22" fill="none" stroke="currentColor" strokeWidth="2.8" strokeLinecap="square" aria-hidden="true">
    <path d={dir === 'left' ? 'M13.500 4.500 7 11l6.500 6.500' : 'M8.500 4.500 15 11l-6.500 6.500'} />
  </svg>
)

/** A page of its own, or a section inside another page. */
function Shell({ embedded, inSide = false, className, children }: { embedded: boolean; inSide?: boolean; className: string; children: React.ReactNode }) {
  // One main region per page: embedded in Home, or in the desktop side panel, this is a section.
  return embedded || inSide ? (
    <section className={className} aria-label={inSide ? 'This week' : 'The week'}>
      {children}
    </section>
  ) : (
    <main className={className}>{children}</main>
  )
}
