import type { ClassBlock, PlannedLift, Session, Station, Suggestion } from './model'
import { dayKey } from './week'

/** What the Today screen has to show. */
export type TodayView =
  | { kind: 'plan'; suggestion: Suggestion; when: 'today' | 'tomorrow' }
  | { kind: 'done'; sessions: Session[] }
  | { kind: 'empty'; hasHistory: boolean }

const tomorrowOf = (now: Date) => new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1)

/** The newest suggestion written for a given day, or undefined. */
function latestFor(suggestions: Suggestion[], day: string): Suggestion | undefined {
  return suggestions.filter((s) => s.forDay === day).sort((a, b) => b.at.localeCompare(a.at))[0]
}

/**
 * Today's suggested session until something is logged today; after that, tomorrow's once it has been
 * written; otherwise what was done today, or an empty state.
 */
export function todayView(suggestions: Suggestion[], sessions: Session[], now: Date): TodayView {
  const today = dayKey(now)
  // Only training counts as done: a rest day or a day of things off the rails has no lifts and no activities.
  const loggedToday = sessions.filter((s) => (s.stations.length > 0 || s.classes.length > 0) && dayKey(new Date(s.at)) === today)
  const forToday = latestFor(suggestions, today)
  const forTomorrow = latestFor(suggestions, dayKey(tomorrowOf(now)))

  if (forToday && loggedToday.length === 0) return { kind: 'plan', suggestion: forToday, when: 'today' }
  if (forTomorrow) return { kind: 'plan', suggestion: forTomorrow, when: 'tomorrow' }
  if (loggedToday.length) return { kind: 'done', sessions: loggedToday }
  return { kind: 'empty', hasHistory: sessions.length > 0 }
}

/** A planned lift laid on the confirm sheet, ready to be checked and saved as done. */
export function toStation(l: PlannedLift): Station {
  return { source: '', name: l.name, group: l.group, sets: l.sets, reps: l.reps, seconds: l.seconds, kg: l.kg, guess: [] }
}

/** A planned activity laid on the sheet, the same way. */
export function toClass(a: NonNullable<Suggestion['activities']>[number]): ClassBlock {
  return { source: '', name: a.name, minutes: a.minutes, line: a.line }
}

/** A session being written or changed by the person: the one it started from, if any, and the day it is for. */
export interface Draft {
  from: Suggestion | null
  forDay: string
}

/** The day a new session is drafted for when it does not start from one: tomorrow. */
export const draftDay = (now: Date) => dayKey(tomorrowOf(now))

/**
 * What the sheet holds, kept as the session for that day, set by the person. Null with nothing on the sheet.
 */
export function fromSheet(stations: Station[], classes: ClassBlock[], draft: Draft, now: Date, id: string): Suggestion | null {
  if (!stations.length && !classes.length) return null
  return {
    id,
    forDay: draft.forDay,
    at: now.toISOString(),
    servedBy: 'you',
    line: stations.length ? 'strength' : classes[0].line,
    lifts: stations.map((st) => ({ name: st.name, group: st.group, sets: st.sets, reps: st.reps, seconds: st.seconds, kg: st.kg })),
    activities: classes.map((c) => ({ name: c.name, minutes: c.minutes, line: c.line })),
    why: draft.from ? 'Edited by you.' : 'Set by you.',
    adjusted: [],
  }
}
