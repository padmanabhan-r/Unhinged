import { beats, bestLifts, weekRange, weekTotals, type Best, type Week } from './insights'
import type { Group, Line } from './lifts'
import type { Session, Station } from './model'
import { weekStart } from './week'

// The numbers behind the line pages, the lift pages and "your usual". All counted here; no model is involved.

const LINES: Line[] = ['strength', 'cardio', 'sport', 'mobility']
const GROUPS: Group[] = ['push', 'pull', 'legs', 'core']

/** What a usual week holds: the average of up to four complete weeks before this one. */
export interface Usual {
  /** How many complete weeks it is the average of (two to four). */
  weeks: number
  /** Sets for Strength, minutes for the other three, per week. */
  line: Record<Line, number>
  /** Active days on each line, per week. */
  days: Record<Line, number>
  /** Sets per part of the body, per week. */
  groups: Record<Group, number>
  /** The lowest and highest week of the ones averaged, per line, for the band behind a chart. */
  range: Record<Line, [number, number]>
}

/** The amount a dial or a chart counts on a line: sets on Strength, minutes on the others. */
export const amount = (w: Week, line: Line) => (line === 'strength' ? w.sets : w.minutes[line])

/**
 * The usual week, from the complete weeks before this one (up to four, and none before the first session).
 * Null until there are two such weeks: one week is not a usual.
 */
export function usual(sessions: Session[], now: Date): Usual | null {
  const first = sessions.reduce<string | null>((a, s) => (a === null || s.at < a ? s.at : a), null)
  if (!first) return null
  const firstWeek = weekStart(new Date(first)).getTime()
  const weeks: Week[] = []
  for (let k = 1; k <= 4; k++) {
    const r = weekRange(now, -k)
    if (r.start.getTime() >= firstWeek) weeks.push(weekTotals(sessions, r.start, r.end))
  }
  if (weeks.length < 2) return null
  const avg = (f: (w: Week) => number) => weeks.reduce((a, w) => a + f(w), 0) / weeks.length
  const per = <K extends string>(keys: K[], f: (w: Week, k: K) => number) => Object.fromEntries(keys.map((k) => [k, avg((w) => f(w, k))])) as Record<K, number>
  return {
    weeks: weeks.length,
    line: per(LINES, amount),
    days: per(LINES, (w, l) => w.days[l]),
    groups: per(GROUPS, (w, g) => w.groups[g]),
    range: Object.fromEntries(LINES.map((l) => [l, [Math.min(...weeks.map((w) => amount(w, l))), Math.max(...weeks.map((w) => amount(w, l)))]])) as Record<Line, [number, number]>,
  }
}

/** Above, below or about the usual: more than 10% either way counts. */
export function against(value: number, usualValue: number): 'above' | 'below' | 'about' {
  if (usualValue === 0) return value > 0 ? 'above' : 'about'
  if (value > usualValue * 1.1) return 'above'
  if (value < usualValue * 0.9) return 'below'
  return 'about'
}

export const GLYPH = { above: '▲', below: '▼', about: '–' } as const

/** A usual amount as shown: whole numbers, minutes to the nearest five. */
export function roundUsual(value: number, line: Line): number {
  return line === 'strength' ? Math.round(value) : Math.round(value / 5) * 5
}

/** One week on a line page's chart. */
export interface WeekBar {
  start: Date
  value: number
  days: number
}

/** The last `count` weeks on a line, oldest first, ending with the week `offset` (0 is this week). */
export function weeksOn(sessions: Session[], now: Date, line: Line, count = 8, offset = 0): WeekBar[] {
  const out: WeekBar[] = []
  for (let k = count - 1; k >= 0; k--) {
    const r = weekRange(now, offset - k)
    const w = weekTotals(sessions, r.start, r.end)
    out.push({ start: r.start, value: amount(w, line), days: w.days[line] })
  }
  return out
}

/** Estimated one-rep max (Epley), only from sets of ten reps or fewer, to the nearest 0.5 kg. */
export function oneRepMax(kg: number | null, reps: number | null): number | null {
  if (kg === null || kg <= 0 || reps === null || reps < 1 || reps > 10) return null
  return Math.round(kg * (1 + reps / 30) * 2) / 2
}

/** One time a lift was logged. */
export interface LiftEntry {
  at: string
  station: Station
  /** The top set's estimated one-rep max, when it can be estimated. */
  e1rm: number | null
  /** Since the time before: "+2.5 KG", "-1 SET", "SAME", or null for the first. */
  change: string | null
}

const sameLift = (a: string, b: string) => a.toLowerCase() === b.toLowerCase()

/** Every time a lift was logged, oldest first (one entry per session: the heaviest station of that lift). */
export function liftHistory(sessions: Session[], name: string): LiftEntry[] {
  const out: LiftEntry[] = []
  for (const s of [...sessions].sort((a, b) => a.at.localeCompare(b.at))) {
    const sts = s.stations.filter((st) => sameLift(st.name, name))
    if (!sts.length) continue
    const top = sts.reduce((a, b) => ((b.kg ?? 0) > (a.kg ?? 0) || ((b.kg ?? 0) === (a.kg ?? 0) && (b.reps ?? 0) > (a.reps ?? 0)) ? b : a))
    const prev = out[out.length - 1]?.station
    out.push({ at: s.at, station: top, e1rm: oneRepMax(top.kg, top.reps), change: prev ? changeSince(prev, top) : null })
  }
  return out
}

function changeSince(a: Station, b: Station): string {
  const fmt = (n: number) => (Number.isInteger(n) ? String(n) : n.toFixed(1))
  if ((a.kg ?? 0) !== (b.kg ?? 0)) {
    const d = (b.kg ?? 0) - (a.kg ?? 0)
    return `${d > 0 ? '+' : '−'}${fmt(Math.abs(d))} KG`
  }
  if (a.sets !== b.sets) return `${b.sets > a.sets ? '+' : '−'}${Math.abs(b.sets - a.sets)} ${Math.abs(b.sets - a.sets) === 1 ? 'SET' : 'SETS'}`
  if ((a.reps ?? 0) !== (b.reps ?? 0)) return `${(b.reps ?? 0) > (a.reps ?? 0) ? '+' : '−'}${Math.abs((b.reps ?? 0) - (a.reps ?? 0))} REPS`
  return 'SAME'
}

/** Every lift logged on Strength in the last `weeks` weeks, most recently logged first. */
export function liftsOn(sessions: Session[], now: Date, weeks = 8): Array<{ name: string; group: Group | null; times: number; top: Station; last: string }> {
  const since = weekRange(now, -(weeks - 1)).start.getTime()
  const rows = new Map<string, { name: string; group: Group | null; times: number; top: Station; last: string }>()
  for (const s of [...sessions].sort((a, b) => a.at.localeCompare(b.at))) {
    if (new Date(s.at).getTime() < since) continue
    const seen = new Set<string>()
    for (const st of s.stations) {
      const key = st.name.toLowerCase()
      const row = rows.get(key) ?? { name: st.name, group: st.group, times: 0, top: st, last: s.at }
      if (!seen.has(key)) row.times++
      seen.add(key)
      if ((st.kg ?? 0) > (row.top.kg ?? 0) || ((st.kg ?? 0) === (row.top.kg ?? 0) && (st.reps ?? 0) > (row.top.reps ?? 0))) row.top = st
      row.last = s.at
      rows.set(key, row)
    }
  }
  return [...rows.values()].sort((a, b) => b.last.localeCompare(a.last) || a.name.localeCompare(b.name))
}

/** The three best sets of a lift, best first: heaviest, then most reps. */
export function bestSets(history: LiftEntry[]): LiftEntry[] {
  return [...history]
    .sort((a, b) => (b.station.kg ?? 0) - (a.station.kg ?? 0) || (b.station.reps ?? 0) - (a.station.reps ?? 0) || (b.station.seconds ?? 0) - (a.station.seconds ?? 0) || a.at.localeCompare(b.at))
    .slice(0, 3)
}

/**
 * The lifts in `session` that beat everything logged before it. A first time is not a new best: there was
 * nothing to beat.
 */
export function newBests(session: Session, before: Session[]): string[] {
  const earlier = before.filter((s) => s.id !== session.id && s.at < session.at)
  const was = new Map<string, Best>(bestLifts(earlier).map((b) => [b.name.toLowerCase(), b]))
  const out = new Set<string>()
  for (const st of session.stations) {
    const prev = was.get(st.name.toLowerCase())
    const by: Best['by'] = st.kg !== null && st.kg > 0 ? 'kg' : st.seconds !== null ? 'seconds' : 'reps'
    const mine: Best = { name: st.name, group: st.group, by, kg: st.kg, reps: st.reps, seconds: st.seconds, at: session.at }
    if (prev && beats(mine, prev)) out.add(st.name)
  }
  return [...out]
}
