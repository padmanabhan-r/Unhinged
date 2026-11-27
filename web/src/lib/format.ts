import type { Group, Line } from './lifts'
import { fmtWeight } from './units'

export const LINE_NAME: Record<Line, string> = { strength: 'Strength', cardio: 'Cardio', sport: 'Sport', mobility: 'Mobility' }
export const LINES: Line[] = ['strength', 'cardio', 'sport', 'mobility']

export const GROUP_NAME: Record<Group, string> = { push: 'Push', pull: 'Pull', legs: 'Legs', core: 'Core' }
export const GROUPS: Group[] = ['push', 'pull', 'legs', 'core']

export const fmtDate = (d: Date) =>
  d.toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short' })

/** A number as typed: "4", "62.5". */
export const fmtNumber = (n: number) => (Number.isInteger(n) ? String(n) : n.toFixed(1))

/** A weight stored in kilograms, shown in the unit in use (kilograms or pounds), without the unit. */
export const fmtKg = (kg: number) => fmtWeight(kg)

/** "4 × 8" for reps, "3 × 45s" for a timed hold. */
/** "4 × 8", "3 × 45s"; "3 sets" when only the sets were said; "Amount not known" when nothing was (sets 0). */
export const fmtWork = (s: { sets: number; reps: number | null; seconds: number | null }) =>
  s.sets === 0 ? 'Amount not known' : s.seconds !== null ? `${s.sets} × ${s.seconds}s` : s.reps === null ? `${s.sets} ${s.sets === 1 ? 'set' : 'sets'}` : `${s.sets} × ${s.reps}`

/** "50 min", "1 h 30". */
export const fmtMinutes = (m: number) => (m < 90 || m % 60 ? `${m} min` : `${m / 60} h`)

/** One activity's time: "Time not known" when none was said (0), else as fmtMinutes. Totals use fmtMinutes. */
export const fmtClassTime = (m: number) => (m === 0 ? 'Time not known' : fmtMinutes(m))
