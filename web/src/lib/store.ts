import type { Line } from './lifts'
import type { Station } from './parse'

export interface Session {
  id: string
  /** ISO timestamp of when it was saved. */
  at: string
  /** The user's words, verbatim. */
  words: string
  line: Line
  stations: Station[]
}

const KEY = 'unhinged.sessions.v1'

export function loadSessions(): Session[] {
  try {
    const raw = localStorage.getItem(KEY)
    return raw ? (JSON.parse(raw) as Session[]) : []
  } catch {
    return []
  }
}

export function saveSessions(sessions: Session[]): void {
  localStorage.setItem(KEY, JSON.stringify(sessions))
}

/** The most recent weight logged for a lift, or null. */
export function lastWeightFrom(sessions: Session[]) {
  return (liftName: string): number | null => {
    for (let i = sessions.length - 1; i >= 0; i--) {
      const hit = sessions[i].stations.find((s) => s.name === liftName && s.kg !== null)
      if (hit) return hit.kg
    }
    return null
  }
}

/** Monday 00:00 of the week containing `d`, local time. */
export function weekStart(d: Date): Date {
  const s = new Date(d.getFullYear(), d.getMonth(), d.getDate())
  s.setDate(s.getDate() - ((s.getDay() + 6) % 7))
  return s
}

/** For each line, which weekdays (0 = Monday) had a session this week. */
export function weekStops(sessions: Session[], now: Date): Record<Line, number[]> {
  const start = weekStart(now).getTime()
  const end = start + 7 * 864e5
  const out: Record<Line, number[]> = { push: [], pull: [], legs: [], core: [] }
  for (const s of sessions) {
    const t = new Date(s.at).getTime()
    if (t < start || t >= end) continue
    const day = (new Date(s.at).getDay() + 6) % 7
    if (!out[s.line].includes(day)) out[s.line].push(day)
  }
  return out
}
