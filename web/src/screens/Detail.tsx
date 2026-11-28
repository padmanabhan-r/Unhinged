import { useMemo, useState } from 'react'
import { against, bestSets, GLYPH, liftHistory, liftsOn, roundUsual, usual as usualOf, weeksOn, type LiftEntry, type Usual, type WeekBar } from '../lib/depth'
import { daysSince, lineDials, weekRange, weekTotals } from '../lib/insights'
import { fmtKg, fmtWork, GROUP_NAME, GROUPS, LINE_NAME, LINES } from '../lib/format'
import type { Group, Line } from '../lib/lifts'
import type { Session } from '../lib/model'
import { useWidth } from '../lib/useWidth'
import { dayKey } from '../lib/week'
import { Count } from './Dials'
import { unitLabel } from '../lib/units'

// The depth behind Home: the week as seven stations, a page for each line, and a page for each lift. Every
// number is counted in code (lib/depth.ts); the accent on each page is its line's colour and nothing else.

const ink = (line: Line) => ({ ['--line' as string]: `var(--${line})` })
const DAY_LETTERS = ['M', 'T', 'W', 'T', 'F', 'S', 'S']
const shortDate = (d: Date) => d.toLocaleDateString('en-GB', { day: 'numeric', month: 'short' })
const R = 31
const C = 2 * Math.PI * R

/** After a top weight: the reps, or a hold in seconds; with neither said (sets only), the number of sets. */
function topEach(t: { sets: number; reps: number | null; seconds?: number | null }): string {
  if (t.reps !== null && t.reps !== undefined) return ` × ${t.reps}`
  if (t.seconds !== null && t.seconds !== undefined) return ` × ${t.seconds}s`
  return t.sets > 0 ? ` · ${t.sets} ${t.sets === 1 ? 'set' : 'sets'}` : ''
}

/* --------------------------------------------------------- the week as stations */

/** Monday to Sunday as seven stations: filled in the colours of the lines that day, rest drawn as a station too. */
export function WeekStrip({ sessions, now, onDay }: { sessions: Session[]; now: Date; onDay?: (day: string) => void }) {
  const { start } = weekRange(now, 0)
  const today = dayKey(now)
  const days = Array.from({ length: 7 }, (_, i) => {
    const d = new Date(start)
    d.setDate(d.getDate() + i)
    const key = dayKey(d)
    const lines = LINES.filter((l) => sessions.some((s) => dayKey(new Date(s.at)) === key && (l === 'strength' ? s.stations.length > 0 || s.classes.some((c) => c.line === l) : s.classes.some((c) => c.line === l))))
    // Today counts as rest once a rest day is logged for it, as an earlier day with nothing logged does.
    const rested = sessions.some((s) => s.rest && dayKey(new Date(s.at)) === key)
    return { key, lines, rested, when: key === today ? 'today' : key < today ? 'past' : 'future' }
  })
  return (
    <section className="weekstrip" aria-label="This week, day by day">
      <ol>
        {days.map((d, i) => {
          const fill = d.lines.length ? `conic-gradient(${d.lines.map((l, k) => `var(--${l}) ${(k / d.lines.length) * 100}% ${((k + 1) / d.lines.length) * 100}%`).join(', ')})` : undefined
          const label = `${DAY_LETTERS[i]}: ${d.lines.length ? d.lines.map((l) => LINE_NAME[l]).join(' and ') : d.when === 'past' || d.rested ? 'rest' : d.when === 'today' ? 'nothing yet today' : 'to come'}`
          const stop = <span className={`ws ${d.lines.length ? 'on' : d.when}`} style={{ background: fill, animationDelay: `${i * 40}ms` }} />
          return (
            <li key={d.key} className={d.when === 'today' ? 'today' : undefined}>
              {d.lines.length && onDay ? (
                <button aria-label={`${label}. Open in History`} onClick={() => onDay(d.key)}>
                  {stop}
                </button>
              ) : (
                <span role="img" aria-label={label}>
                  {stop}
                </span>
              )}
              <b aria-hidden="true">{DAY_LETTERS[i]}</b>
              {!d.lines.length && (d.when === 'past' || d.rested) && <small aria-hidden="true">Rest</small>}
            </li>
          )
        })}
      </ol>
    </section>
  )
}

/* ------------------------------------------------------------------ charts */

/** Eight weeks as bars on a line, this week brightest, with the usual range as a pale band behind them. */
function WeekBars({ bars, line, usual, current = true }: { bars: WeekBar[]; line: Line; usual: Usual | null; current?: boolean }) {
  const [ref, w] = useWidth<HTMLDivElement>(360)
  const h = 150
  const top = Math.max(1, ...bars.map((b) => b.value), usual ? usual.range[line][1] : 0) * 1.15
  const y = (v: number) => h - 22 - (v / top) * (h - 40)
  const step = w / bars.length
  const bw = Math.min(28, step * 0.56)
  return (
    <div className="chart" ref={ref}>
      <svg width={w} height={h} role="img" aria-label={`${LINE_NAME[line]}, ${line === 'strength' ? 'sets' : 'minutes'} per week for eight weeks: ${bars.map((b) => b.value).join(', ')}`}>
        {usual && (
          <g className="band">
            <rect x="0" width={w} y={y(usual.range[line][1])} height={Math.max(2, y(usual.range[line][0]) - y(usual.range[line][1]))} />
            <line x1="0" x2={w} y1={y(usual.line[line])} y2={y(usual.line[line])} />
          </g>
        )}
        {bars.map((b, i) => {
          const x = i * step + (step - bw) / 2
          const last = i === bars.length - 1
          return (
            <g key={i} className={last ? 'bar now' : 'bar'} style={{ animationDelay: `${i * 30}ms` }}>
              <rect x={x} y={y(b.value)} width={bw} height={Math.max(0, h - 22 - y(b.value))} rx="3" />
              {(last || b.value === Math.max(...bars.map((x) => x.value))) && b.value > 0 && (
                <text x={x + bw / 2} y={y(b.value) - 6} textAnchor="middle">
                  {b.value}
                </text>
              )}
              <text className="axis" x={x + bw / 2} y={h - 4} textAnchor="middle">
                {last && current ? 'NOW' : shortDate(b.start).toUpperCase()}
              </text>
            </g>
          )
        })}
      </svg>
      {usual && <p className="chartkey">Pale band: your usual range. Line: your usual week.</p>}
    </div>
  )
}

/** Push against pull, centred on even: push extends left, pull right, with an even zone in the middle. */
function Balance({ push, pull }: { push: number; pull: number }) {
  const most = Math.max(push, pull, 1)
  return (
    <div className="balance" role="img" aria-label={`Push ${push} sets, pull ${pull} sets this week`}>
      <div className="track">
        <span className="even" />
        <span className="side push" style={{ width: `${(push / most) * 50}%` }} />
        <span className="side pull" style={{ width: `${(pull / most) * 50}%` }} />
        <i />
      </div>
      <p>
        <span>Push {push}</span>
        <em>Even</em>
        <span>Pull {pull}</span>
      </p>
    </div>
  )
}

/** A comparison with the usual week, as a small line under a number. */
function UsualTag({ value, usual, line }: { value: number; usual: number | null; line: Line }) {
  if (usual === null) return <span className="utag">Usual after 2 weeks</span>
  return (
    <span className="utag">
      Usual {roundUsual(usual, line)} <i>{GLYPH[against(value, usual)]}</i>
    </span>
  )
}

/* ------------------------------------------------------------------ line page */

export function LinePage({ line, sessions, now, onBack, onLift }: { line: Line; sessions: Session[]; now: Date; onBack: () => void; onLift: (name: string) => void }) {
  // Early in a week with nothing on this line yet, open on last week, which has something to show.
  const [offset, setOffset] = useState(() => {
    const amountIn = (k: number) => {
      const r = weekRange(now, k)
      const w = weekTotals(sessions, r.start, r.end)
      return line === 'strength' ? w.sets : w.minutes[line]
    }
    return amountIn(0) === 0 && amountIn(-1) > 0 ? -1 : 0
  })
  const range = weekRange(now, offset)
  const week = useMemo(() => weekTotals(sessions, range.start, range.end), [sessions, range.start.getTime()])
  // The usual is the weeks before the one shown.
  const shownDay = new Date(range.start.getTime() + 3 * 864e5)
  const u = useMemo(() => usualOf(sessions, shownDay), [sessions, shownDay.toDateString()])
  const bars = useMemo(() => weeksOn(sessions, shownDay, line), [sessions, line, shownDay.toDateString()])
  const first = sessions.reduce<number>((a, s) => Math.min(a, new Date(s.at).getTime()), Infinity)
  const canBack = weekRange(now, offset - 1).end.getTime() > first
  const which = offset === 0 ? 'this week' : offset === -1 ? 'last week' : `the week of ${shortDate(range.start)}`
  const dial = lineDials(week)[line]
  const since = daysSince(sessions, now)
  const lifts = line === 'strength' ? liftsOn(sessions, now) : []
  const usualValue = u ? u.line[line] : null
  const how = usualValue === null ? '' : against(dial.value, usualValue)
  const word = how === 'above' ? 'above' : how === 'below' ? 'below' : 'about'
  const sentence =
    line === 'strength'
      ? `${dial.value} ${dial.value === 1 ? 'set' : 'sets'} ${which}${usualValue !== null ? `, ${word} your usual ${roundUsual(usualValue, line)}` : ''}.`
      : `${dial.value} minutes over ${dial.days} ${dial.days === 1 ? 'day' : 'days'} ${which}${usualValue !== null ? `, ${word} your usual ${roundUsual(usualValue, line)}` : ''}.`
  const behind = line === 'strength' && offset === 0 ? GROUPS.filter((g) => groupSince(sessions, g, now) !== null && groupSince(sessions, g, now)! > 7) : []

  return (
    <main className="page detail" style={ink(line)}>
      <div className="dhead">
        <button className="back" aria-label="Back" onClick={onBack}>
          <BackIcon />
        </button>
        <h2>{LINE_NAME[line]}</h2>
        <div className="stepper">
          <button aria-label="The week before" disabled={!canBack} onClick={() => setOffset((o) => o - 1)}>
            <BackIcon />
          </button>
          <span className="dweek" aria-live="polite">
            {offset === 0 ? 'This week' : offset === -1 ? 'Last week' : `${shortDate(range.start)} – ${shortDate(new Date(range.end.getTime() - 864e5))}`}
          </span>
          <button aria-label="The week after" disabled={offset >= 0} onClick={() => setOffset((o) => Math.min(0, o + 1))}>
            <ChevronIcon />
          </button>
        </div>
      </div>

      <section className="dhero" key={offset}>
        <div className="bigdial" style={{ viewTransitionName: `dial-${line}` }}>
          <svg viewBox="0 0 74 74" aria-hidden="true">
            <circle cx="37" cy="37" r={R} className="groove" />
            {dial.filled > 0 && <circle cx="37" cy="37" r={R} className="arc" strokeDasharray={`${dial.filled * C} ${C}`} transform="rotate(-90 37 37)" />}
          </svg>
          <div className="in">
            <b>
              <Count to={dial.value} run />
            </b>
            <small>{dial.unit === 'min' ? 'min' : 'sets'}</small>
          </div>
        </div>
        <div className="dfacts">
          <UsualTag value={dial.value} usual={usualValue} line={line} />
          <p>
            Active <b>{dial.days}</b> of 7 days
          </p>
          <p className="dsentence">
            {sentence}
            {behind.length > 0 && ` ${behind.map((g) => GROUP_NAME[g]).join(' and ')} last trained over a week ago.`}
          </p>
        </div>
      </section>

      {line === 'strength' ? (
        <>
          <Section title="By part of the body">
            <ul className="drows">
              {GROUPS.map((g) => {
                const d = groupSince(sessions, g, now)
                return (
                  <li key={g}>
                    <span className="dname2">{GROUP_NAME[g]}</span>
                    <span className="dval">
                      {week.groups[g]}
                      <small>sets</small>
                    </span>
                    <UsualTag value={week.groups[g]} usual={u ? u.groups[g] : null} line="strength" />
                    <span className="dlast">{d === null ? 'Not yet' : d === 0 ? 'Today' : d === 1 ? 'Yesterday' : `${d} days ago`}</span>
                  </li>
                )
              })}
            </ul>
          </Section>
          <Section title="Push and pull">
            <Balance push={week.groups.push} pull={week.groups.pull} />
          </Section>
        </>
      ) : (
        <Section title="By activity">
          {week.activities[line].length ? (
            <>
              <div className="mix" role="img" aria-label={week.activities[line].map((a) => `${a.name} ${a.minutes} minutes`).join(', ')}>
                {week.activities[line].map((a, i) => (
                  <span key={a.name} style={{ flex: a.minutes, opacity: 1 - i * 0.22 }} />
                ))}
              </div>
              <ul className="drows">
                {week.activities[line].map((a) => (
                  <li key={a.name}>
                    <span className="dname2">{a.name}</span>
                    <span className="dval">
                      {a.minutes}
                      <small>min</small>
                    </span>
                    <span className="utag">
                      {a.count} {a.count === 1 ? 'time' : 'times'}
                    </span>
                  </li>
                ))}
              </ul>
            </>
          ) : (
            <p className="dempty">
              Nothing on {LINE_NAME[line]} {which}
              {offset === 0 && since.lines[line] !== null ? `. Last time: ${since.lines[line] === 1 ? 'yesterday' : `${since.lines[line]} days ago`}.` : '.'}
            </p>
          )}
        </Section>
      )}

      <Section title={line === 'strength' ? 'Sets per week' : 'Minutes per week'}>
        <WeekBars bars={bars} line={line} usual={u} current={offset === 0} />
      </Section>

      {line === 'strength' && (
        <Section title="Lifts">
          {lifts.length ? (
            <ul className="liftrows">
              {lifts.map((l) => (
                <li key={l.name}>
                  <button onClick={() => onLift(l.name)}>
                    <span className="dname2">{l.name}</span>
                    <span className="lmeta">
                      {l.top.kg !== null && l.top.kg > 0 ? `Top ${fmtKg(l.top.kg)} ${unitLabel()}${topEach(l.top)}` : `Top ${fmtWork(l.top)}`} · {l.times} {l.times === 1 ? 'time' : 'times'}
                    </span>
                    <ChevronIcon />
                  </button>
                </li>
              ))}
            </ul>
          ) : (
            <p className="dempty">Lifts logged in the last eight weeks show here.</p>
          )}
        </Section>
      )}
      <div className="dfoot" />
    </main>
  )
}

function groupSince(sessions: Session[], g: Group, now: Date): number | null {
  let last: Date | null = null
  for (const s of sessions) if (s.stations.some((st) => st.group === g)) if (!last || new Date(s.at) > last) last = new Date(s.at)
  if (!last) return null
  const a = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime()
  const b = new Date(last.getFullYear(), last.getMonth(), last.getDate()).getTime()
  return Math.round((a - b) / 864e5)
}

/** A section of a detail page: a station on the page's rail, with its heading. */
function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <section className="dsec">
      <h3>{title}</h3>
      {children}
    </section>
  )
}

/* ------------------------------------------------------------------ lift page */

export function LiftPage({ name, sessions, onBack }: { name: string; sessions: Session[]; onBack: () => void }) {
  const history = useMemo(() => liftHistory(sessions, name), [sessions, name])
  const best = bestSets(history)
  const top = best[0]?.station
  const group = history[history.length - 1]?.station.group ?? null
  const e1rm = Math.max(0, ...history.map((h) => h.e1rm ?? 0)) || null
  const weighted = history.some((h) => (h.station.kg ?? 0) > 0)

  return (
    <main className="page detail" style={ink('strength')}>
      <div className="dhead">
        <button className="back" aria-label="Back" onClick={onBack}>
          <BackIcon />
        </button>
        <h2>{history[history.length - 1]?.station.name ?? name}</h2>
        <span className="dweek">{group ? `${GROUP_NAME[group]} · Strength` : 'Strength'}</span>
      </div>

      <section className="lhero">
        <div>
          <small>Best</small>
          {top && weighted ? (
            <b>
              {fmtKg(top.kg ?? 0)}
              <span>{unitLabel()}</span> × {top.reps ?? `${top.seconds}s`}
            </b>
          ) : top ? (
            <b>
              {top.reps ?? top.seconds}
              <span>{top.reps !== null ? 'reps' : 's'}</span>
            </b>
          ) : (
            <b>–</b>
          )}
        </div>
        {e1rm && (
          <div className="est">
            <small>Est. 1RM</small>
            <b>
              {fmtKg(e1rm)}
              <span>{unitLabel()}</span>
            </b>
          </div>
        )}
      </section>

      <Section title="Every time, top set">
        {history.length >= 3 && weighted ? (
          <LiftChart history={history} />
        ) : (
          <div className="unlock">
            <ol aria-hidden="true">
              {[0, 1, 2].map((i) => (
                <li key={i} className={i < history.length ? 'on' : undefined} />
              ))}
            </ol>
            <p>{weighted ? 'The chart starts at 3 sessions.' : 'A chart appears for lifts logged with a weight.'}</p>
          </div>
        )}
      </Section>

      {best.length > 0 && (
        <Section title="Best sets">
          <ol className="bests">
            {best.map((b, i) => (
              <li key={b.at + i}>
                <span className="dname2">{weighted ? `${fmtKg(b.station.kg ?? 0)} ${unitLabel()} × ${b.station.reps ?? `${b.station.seconds}s`}` : fmtWork(b.station)}</span>
                <span className="lmeta">{shortDate(new Date(b.at))}</span>
              </li>
            ))}
          </ol>
        </Section>
      )}

      <Section title="Sessions">
        <ul className="lsessions">
          {[...history].reverse().map((h) => (
            <li key={h.at}>
              <span className="lmeta">{shortDate(new Date(h.at))}</span>
              <span className="dname2">
                {fmtWork(h.station)}
                {h.station.kg !== null && h.station.kg > 0 ? ` · ${fmtKg(h.station.kg)} ${unitLabel()}` : ''}
              </span>
              {h.change && <span className={`chg ${h.change === 'SAME' ? 'same' : h.change.startsWith('+') ? 'up' : 'down'}`}>{h.change}</span>}
            </li>
          ))}
        </ul>
      </Section>
      <div className="dfoot" />
    </main>
  )
}

/** Each session as a station on the top set's weight, the estimated one-rep max dashed above, sets as ticks below. */
function LiftChart({ history }: { history: LiftEntry[] }) {
  const [ref, w] = useWidth<HTMLDivElement>(360)
  const h = 190
  const pts = history.slice(-12)
  const kgs = pts.map((p) => p.station.kg ?? 0)
  const est = pts.map((p) => p.e1rm ?? p.station.kg ?? 0)
  const lo = Math.min(...kgs) * 0.92
  const hi = Math.max(...est) * 1.04
  const left = 14
  const right = 44
  const x = (i: number) => left + (i / Math.max(1, pts.length - 1)) * (w - left - right)
  const y = (v: number) => 14 + (1 - (v - lo) / Math.max(1, hi - lo)) * (h - 64)
  const path = (vals: number[]) => vals.map((v, i) => `${i ? 'L' : 'M'}${x(i).toFixed(1)} ${y(v).toFixed(1)}`).join('')
  const last = pts.length - 1
  return (
    <div className="chart" ref={ref}>
      <svg width={w} height={h} role="img" aria-label={`Top set over the last ${pts.length} sessions: ${kgs.map((k) => `${fmtKg(k)} ${unitLabel()}`).join(', ')}`}>
        <path className="estline" d={path(est)} pathLength={1} />
        <path className="kgline" d={path(kgs)} pathLength={1} />
        {pts.map((p, i) => (
          <g key={p.at}>
            <circle className="kgstop" cx={x(i)} cy={y(kgs[i])} r={i === last ? 6.5 : 4.5} style={{ animationDelay: `${200 + i * 40}ms` }} />
            {Array.from({ length: Math.min(p.station.sets, 6) }, (_, k) => (
              <rect key={k} className="tick" x={x(i) - 6} y={h - 20 - k * 5} width="12" height="3" rx="1" />
            ))}
          </g>
        ))}
        <text className="vlabel" x={x(last) + 10} y={y(kgs[last]) + 4}>
          {fmtKg(kgs[last])}
        </text>
        {pts[last].e1rm && (
          <text className="vlabel est" x={x(last) + 10} y={y(est[last]) + 4}>
            {fmtKg(est[last])}
          </text>
        )}
      </svg>
      <p className="chartkey">
        <i className="k1" /> Top set, {unitLabel()} <i className="k2" /> Estimated one-rep max <i className="k3" /> Sets
      </p>
    </div>
  )
}

function BackIcon() {
  return (
    <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M15 5l-7 7 7 7" />
    </svg>
  )
}

function ChevronIcon() {
  return (
    <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M9 5l7 7-7 7" />
    </svg>
  )
}
