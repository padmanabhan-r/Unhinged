import type { Line } from './lifts'
import type { Session } from './model'

/** The most recent weight logged for a lift, by when the session was saved, or null. */
export function lastWeightFrom(sessions: Session[]) {
  const newestFirst = [...sessions].sort((a, b) => b.at.localeCompare(a.at))
  return (liftName: string): number | null => {
    for (const session of newestFirst) {
      const hit = session.stations.find((s) => s.name === liftName && s.kg !== null)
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

/** The local calendar day of a timestamp, as YYYY-MM-DD. */
export function dayKey(d: Date): string {
  const p = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
}

/** "Today", "Yesterday", or the date. */
export function dayLabel(d: Date, now: Date): string {
  const days = Math.round(
    (new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime() -
      new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime()) /
      864e5,
  )
  if (days === 0) return 'Today'
  if (days === 1) return 'Yesterday'
  return d.toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short' })
}

/** Sessions newest first, grouped by the local day they were saved on. */
export function byDay(sessions: Session[]): Array<{ day: string; sessions: Session[] }> {
  const sorted = [...sessions].sort((a, b) => b.at.localeCompare(a.at))
  const out: Array<{ day: string; sessions: Session[] }> = []
  for (const s of sorted) {
    const day = dayKey(new Date(s.at))
    const last = out[out.length - 1]
    if (last && last.day === day) last.sessions.push(s)
    else out.push({ day, sessions: [s] })
  }
  return out
}
