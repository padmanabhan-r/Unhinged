import type { Group, Line } from './lifts'

export const LINE_NAME: Record<Line, string> = { strength: 'Strength', cardio: 'Cardio', sport: 'Sport', mobility: 'Mobility' }
export const LINES: Line[] = ['strength', 'cardio', 'sport', 'mobility']

export const GROUP_NAME: Record<Group, string> = { push: 'Push', pull: 'Pull', legs: 'Legs', core: 'Core' }
export const GROUPS: Group[] = ['push', 'pull', 'legs', 'core']

export const fmtDate = (d: Date) =>
  d.toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short' })

export const fmtKg = (n: number) => (Number.isInteger(n) ? String(n) : n.toFixed(1))

/** "4 × 8" for reps, "3 × 45s" for a timed hold. */
export const fmtWork = (s: { sets: number; reps: number | null; seconds: number | null }) =>
  s.seconds !== null ? `${s.sets} × ${s.seconds}s` : `${s.sets} × ${s.reps ?? 0}`

/** "50 min", "1 h 30". */
export const fmtMinutes = (m: number) => (m < 90 || m % 60 ? `${m} min` : `${m / 60} h`)
