import { MUSCLES, muscleOf, type Line, type Muscle } from './lifts'
import type { Session } from './model'
import { weekStart } from './week'

// Every number on the Insights screen is counted here, in code. No model is involved.

const LINES: Line[] = ['push', 'pull', 'legs', 'core']
const ALL_MUSCLES = LINES.flatMap((l) => MUSCLES[l])

/** Monday 00:00 to the next Monday 00:00, local time. `offset` 0 is this week, -1 the week before. */
export function weekRange(now: Date, offset = 0): { start: Date; end: Date } {
  const start = weekStart(now)
  start.setDate(start.getDate() + offset * 7)
  const end = new Date(start)
  end.setDate(end.getDate() + 7)
  return { start, end }
}

const within = (s: Session, start: Date, end: Date) => {
  const t = new Date(s.at).getTime()
  return t >= start.getTime() && t < end.getTime()
}

export interface WeekSets {
  /** Sets per muscle. */
  muscles: Record<Muscle, number>
  /** Sets per line, including lifts whose muscle is not known. */
  lines: Record<Line, number>
  /** Sets on each line from lifts whose muscle is not known. */
  other: Record<Line, number>
  sets: number
  sessions: number
}

/** Sets logged between `start` and `end`, by muscle and by line. */
export function setsInRange(sessions: Session[], start: Date, end: Date): WeekSets {
  const out: WeekSets = {
    muscles: Object.fromEntries(ALL_MUSCLES.map((m) => [m, 0])) as Record<Muscle, number>,
    lines: { push: 0, pull: 0, legs: 0, core: 0 },
    other: { push: 0, pull: 0, legs: 0, core: 0 },
    sets: 0,
    sessions: 0,
  }
  for (const s of sessions) {
    if (!within(s, start, end)) continue
    out.sessions++
    for (const st of s.stations) {
      out.sets += st.sets
      out.lines[st.line] += st.sets
      const m = muscleOf(st.name)
      if (m) out.muscles[m] += st.sets
      else out.other[st.line] += st.sets
    }
  }
  return out
}

/**
 * For each line's dial: the sets logged on it, and how much of the line was covered, as the share of its
 * muscles that were trained at least once (Push has three: train two and the ring is two-thirds full).
 */
export function lineDials(week: WeekSets): Record<Line, { sets: number; covered: number }> {
  const out = {} as Record<Line, { sets: number; covered: number }>
  for (const line of LINES) {
    const muscles = MUSCLES[line]
    const trained = muscles.filter((m) => week.muscles[m] > 0).length
    out[line] = { sets: week.lines[line], covered: trained / muscles.length }
  }
  return out
}

const dayIndex = (d: Date) => Math.floor(new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime() / 864e5 + 0.5)

/** Whole calendar days since each muscle was last trained: 0 is today, null is never. */
export function daysSince(sessions: Session[], now: Date): Record<Muscle, number | null> {
  const out = Object.fromEntries(ALL_MUSCLES.map((m) => [m, null])) as Record<Muscle, number | null>
  const today = dayIndex(now)
  for (const s of sessions) {
    const days = today - dayIndex(new Date(s.at))
    if (days < 0) continue
    for (const st of s.stations) {
      const m = muscleOf(st.name)
      if (m && (out[m] === null || days < out[m])) out[m] = days
    }
  }
  return out
}

export interface Best {
  name: string
  line: Line
  /** What makes it the best: the heaviest weight, or for an unweighted lift the most reps or the longest hold. */
  by: 'kg' | 'reps' | 'seconds'
  kg: number | null
  reps: number | null
  seconds: number | null
  /** When it was set, as an ISO timestamp. */
  at: string
}

/**
 * The best logged effort for each lift: the heaviest weight (more reps breaks a tie), or for a lift never
 * logged with weight, the most reps or the longest hold. Newest first.
 */
export function bestLifts(sessions: Session[]): Best[] {
  const best = new Map<string, Best>()
  const oldestFirst = [...sessions].sort((a, b) => a.at.localeCompare(b.at))
  for (const s of oldestFirst) {
    for (const st of s.stations) {
      const by: Best['by'] = st.kg !== null && st.kg > 0 ? 'kg' : st.seconds !== null ? 'seconds' : 'reps'
      const next: Best = { name: st.name, line: st.line, by, kg: st.kg, reps: st.reps, seconds: st.seconds, at: s.at }
      const cur = best.get(st.name)
      if (!cur || beats(next, cur)) best.set(st.name, next)
    }
  }
  return [...best.values()].sort((a, b) => b.at.localeCompare(a.at) || a.name.localeCompare(b.name))
}

function beats(a: Best, b: Best): boolean {
  // A weighted effort always outranks an unweighted one of the same lift.
  if (a.by === 'kg' || b.by === 'kg') {
    const ak = a.by === 'kg' ? a.kg! : -1
    const bk = b.by === 'kg' ? b.kg! : -1
    if (ak !== bk) return ak > bk
    return (a.reps ?? 0) > (b.reps ?? 0)
  }
  if (a.by !== b.by) return false
  return a.by === 'seconds' ? (a.seconds ?? 0) > (b.seconds ?? 0) : (a.reps ?? 0) > (b.reps ?? 0)
}

export interface ClassTotals {
  count: number
  minutes: number
  byName: Array<{ name: string; line: Line; count: number; minutes: number }>
}

/** Classes logged between `start` and `end`. */
export function classesInRange(sessions: Session[], start: Date, end: Date): ClassTotals {
  const byName = new Map<string, { name: string; line: Line; count: number; minutes: number }>()
  for (const s of sessions) {
    if (!within(s, start, end)) continue
    for (const c of s.classes) {
      const row = byName.get(c.name) ?? { name: c.name, line: c.line, count: 0, minutes: 0 }
      row.count++
      row.minutes += c.minutes
      byName.set(c.name, row)
    }
  }
  const rows = [...byName.values()].sort((a, b) => b.minutes - a.minutes || a.name.localeCompare(b.name))
  return { count: rows.reduce((n, r) => n + r.count, 0), minutes: rows.reduce((n, r) => n + r.minutes, 0), byName: rows }
}
