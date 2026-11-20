import type { PlannedLift, Session, Station, Suggestion } from './model'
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
  const loggedToday = sessions.filter((s) => dayKey(new Date(s.at)) === today)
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
