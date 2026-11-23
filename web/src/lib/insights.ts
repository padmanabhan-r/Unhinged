import { MUSCLES, muscleOf, type Group, type Line, type Muscle } from './lifts'
import type { Session } from './model'
import { dayKey, weekStart } from './week'

// Every number on the dials and the Insights screen is counted here, in code. No model is involved.

const LINES: Line[] = ['strength', 'cardio', 'sport', 'mobility']
const GROUPS: Group[] = ['push', 'pull', 'legs', 'core']
const ALL_MUSCLES = GROUPS.flatMap((g) => MUSCLES[g])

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

/** One activity done in a week: how many times, and for how long in total. */
export interface ActivityRow {
  name: string
  count: number
  minutes: number
}

export interface Week {
  /** Sets per muscle. */
  muscles: Record<Muscle, number>
  /** Sets per part of the body. */
  groups: Record<Group, number>
  /** Sets from lifts the table does not know. */
  otherSets: number
  /** All sets lifted. */
  sets: number
  /** Minutes logged as time on each line: runs, games, classes. */
  minutes: Record<Line, number>
  /** How many different days each line was active. */
  days: Record<Line, number>
  /** How many different days had anything logged. */
  activeDays: number
  /** What was done as time on each line, longest first. */
  activities: Record<Line, ActivityRow[]>
  sessions: number
}

/** Everything logged between `start` and `end`, by line, by part of the body and by muscle. */
export function weekTotals(sessions: Session[], start: Date, end: Date): Week {
  const zero = <K extends string>(keys: K[]) => Object.fromEntries(keys.map((k) => [k, 0])) as Record<K, number>
  const days = Object.fromEntries(LINES.map((l) => [l, new Set<string>()])) as Record<Line, Set<string>>
  const allDays = new Set<string>()
  const rows = Object.fromEntries(LINES.map((l) => [l, new Map<string, ActivityRow>()])) as Record<Line, Map<string, ActivityRow>>
  const out: Week = {
    muscles: zero(ALL_MUSCLES),
    groups: zero(GROUPS),
    otherSets: 0,
    sets: 0,
    minutes: zero(LINES),
    days: zero(LINES),
    activeDays: 0,
    activities: { strength: [], cardio: [], sport: [], mobility: [] },
    sessions: 0,
  }
  for (const s of sessions) {
    if (!within(s, start, end)) continue
    out.sessions++
    const day = dayKey(new Date(s.at))
    if (s.stations.length || s.classes.length) allDays.add(day)
    for (const st of s.stations) {
      out.sets += st.sets
      days.strength.add(day)
      if (st.group) out.groups[st.group] += st.sets
      else out.otherSets += st.sets
      const m = muscleOf(st.name)
      if (m) out.muscles[m] += st.sets
    }
    for (const c of s.classes) {
      out.minutes[c.line] += c.minutes
      days[c.line].add(day)
      const row = rows[c.line].get(c.name) ?? { name: c.name, count: 0, minutes: 0 }
      row.count++
      row.minutes += c.minutes
      rows[c.line].set(c.name, row)
    }
  }
  for (const l of LINES) {
    out.days[l] = days[l].size
    out.activities[l] = [...rows[l].values()].sort((a, b) => b.minutes - a.minutes || a.name.localeCompare(b.name))
  }
  out.activeDays = allDays.size
  return out
}

/** What one dial shows. */
export interface Dial {
  /** Sets for Strength, minutes for the other three. Strength shows minutes when it was only logged as time. */
  value: number
  unit: 'sets' | 'min'
  /** How many of the week's seven days this line was active. */
  days: number
  /** The ring: `days` out of seven. */
  filled: number
}

/**
 * One dial per line. The number is what was done on it this week; the ring fills by how many of the
 * seven days it was active. That is a real fraction of the week, not progress toward a target.
 */
export function lineDials(week: Week): Record<Line, Dial> {
  const out = {} as Record<Line, Dial>
  for (const line of LINES) {
    const timed = line !== 'strength' || (week.sets === 0 && week.minutes.strength > 0)
    out[line] = {
      value: timed ? week.minutes[line] : week.sets,
      unit: timed ? 'min' : 'sets',
      days: week.days[line],
      filled: week.days[line] / 7,
    }
  }
  return out
}

const dayIndex = (d: Date) => Math.floor(new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime() / 864e5 + 0.5)

export interface Since {
  /** Whole calendar days since each muscle was last trained: 0 is today, null is never. */
  muscles: Record<Muscle, number | null>
  /** The same for each line, counting anything logged on it. */
  lines: Record<Line, number | null>
}

export function daysSince(sessions: Session[], now: Date): Since {
  const out: Since = {
    muscles: Object.fromEntries(ALL_MUSCLES.map((m) => [m, null])) as Record<Muscle, number | null>,
    lines: { strength: null, cardio: null, sport: null, mobility: null },
  }
  const sooner = (cur: number | null, days: number) => (cur === null || days < cur ? days : cur)
  const today = dayIndex(now)
  for (const s of sessions) {
    const days = today - dayIndex(new Date(s.at))
    if (days < 0) continue
    for (const st of s.stations) {
      out.lines.strength = sooner(out.lines.strength, days)
      const m = muscleOf(st.name)
      if (m) out.muscles[m] = sooner(out.muscles[m], days)
    }
    for (const c of s.classes) out.lines[c.line] = sooner(out.lines[c.line], days)
  }
  return out
}

export interface Best {
  name: string
  group: Group | null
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
      const next: Best = { name: st.name, group: st.group, by, kg: st.kg, reps: st.reps, seconds: st.seconds, at: s.at }
      const cur = best.get(st.name)
      if (!cur || beats(next, cur)) best.set(st.name, next)
    }
  }
  return [...best.values()].sort((a, b) => b.at.localeCompare(a.at) || a.name.localeCompare(b.name))
}

/** Whether effort `a` beats effort `b` of the same lift. */
export function beats(a: Best, b: Best): boolean {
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
