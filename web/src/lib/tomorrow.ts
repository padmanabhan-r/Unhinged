import { findClass } from './classes'
import { findLift, MUSCLES, type Group, type Line } from './lifts'
import type { Plan, PlannedLift, Session, Suggestion } from './model'
import { planLines } from './planImport'
import { DEFAULTS } from './settings'
import { lastWeightFrom, dayKey } from './week'

// Tomorrow's session. The facts about the last four weeks are counted here in code; the model only chooses
// what to do next from them. Weights come from the person's own history, never from the model.

const GROUPS: Group[] = ['push', 'pull', 'legs', 'core']
const LINES: Line[] = ['strength', 'cardio', 'sport', 'mobility']
const DAY = 864e5

const dayIndex = (d: Date) => Math.floor(new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime() / DAY + 0.5)

export interface Digest {
  /** How many days of the last 28 had anything logged. */
  activeDays: number
  /** Days since anything was logged, or null for never. */
  daysSinceAny: number | null
  /** For each line: days active in the last 28, and days since it was last done. */
  lines: Record<Line, { days: number; since: number | null; minutes: number; sets: number }>
  /** For each part of the body: sets in the last 7 and 28 days, and days since. */
  groups: Record<Group, { sets7: number; sets28: number; since: number | null }>
  /** Lifts done in the last 28 days, most recent first, with the last weight and reps. */
  lifts: Array<{ name: string; group: Group | null; lastKg: number | null; lastReps: number | null; since: number }>
  /** Activities done as time in the last 28 days. */
  activities: Array<{ name: string; line: Line; times: number; minutes: number }>
}

/** Counts the last 28 days. Body notes are not part of this: they never leave the device. */
export function digest(sessions: Session[], now: Date): Digest {
  const today = dayIndex(now)
  const recent = sessions.filter((s) => {
    const d = today - dayIndex(new Date(s.at))
    return d >= 0 && d < 28
  })
  const lines = Object.fromEntries(LINES.map((l) => [l, { days: 0, since: null as number | null, minutes: 0, sets: 0 }])) as Digest['lines']
  const groups = Object.fromEntries(GROUPS.map((g) => [g, { sets7: 0, sets28: 0, since: null as number | null }])) as Digest['groups']
  const lineDays = Object.fromEntries(LINES.map((l) => [l, new Set<number>()])) as Record<Line, Set<number>>
  const days = new Set<number>()
  const lifts = new Map<string, Digest['lifts'][number]>()
  const acts = new Map<string, Digest['activities'][number]>()
  const sooner = (cur: number | null, d: number) => (cur === null || d < cur ? d : cur)
  let since: number | null = null
  for (const s of [...recent].sort((a, b) => b.at.localeCompare(a.at))) {
    const d = today - dayIndex(new Date(s.at))
    if (s.stations.length || s.classes.length) {
      days.add(d)
      since = sooner(since, d)
    }
    for (const st of s.stations) {
      lineDays.strength.add(d)
      lines.strength.since = sooner(lines.strength.since, d)
      lines.strength.sets += st.sets
      if (st.group) {
        groups[st.group].sets28 += st.sets
        if (d < 7) groups[st.group].sets7 += st.sets
        groups[st.group].since = sooner(groups[st.group].since, d)
      }
      if (!lifts.has(st.name)) lifts.set(st.name, { name: st.name, group: st.group, lastKg: st.kg, lastReps: st.reps, since: d })
    }
    for (const c of s.classes) {
      lineDays[c.line].add(d)
      lines[c.line].since = sooner(lines[c.line].since, d)
      lines[c.line].minutes += c.minutes
      const a = acts.get(c.name) ?? { name: c.name, line: c.line, times: 0, minutes: 0 }
      a.times++
      a.minutes += c.minutes
      acts.set(c.name, a)
    }
  }
  for (const l of LINES) lines[l].days = lineDays[l].size
  return { activeDays: days.size, daysSinceAny: since, lines, groups, lifts: [...lifts.values()], activities: [...acts.values()] }
}

/** The JSON Schema the planner's answer must follow. */
export const PLAN_SCHEMA = {
  type: 'object',
  properties: {
    line: { type: 'string', enum: LINES },
    why: { type: 'string' },
    lifts: {
      type: 'array',
      items: {
        type: 'object',
        properties: { name: { type: 'string' }, sets: { type: 'integer' }, reps: { type: ['integer', 'null'] }, seconds: { type: ['integer', 'null'] } },
        required: ['name', 'sets', 'reps', 'seconds'],
      },
    },
    activities: {
      type: 'array',
      items: { type: 'object', properties: { name: { type: 'string' }, minutes: { type: 'integer' } }, required: ['name', 'minutes'] },
    },
  },
  required: ['line', 'why', 'lifts', 'activities'],
} as const

/**
 * The facts the planner sees, in plain lines, after its instructions (which can be changed from Remote
 * Config). No names, no body notes, no dates: only counts.
 */
export function planPrompt(d: Digest, instructions: string = DEFAULTS.planInstructions, plan: Plan | null = null): string {
  const group = (g: Group) => `${g}: ${d.groups[g].sets7} sets this week, ${d.groups[g].sets28} in 4 weeks, last ${d.groups[g].since === null ? 'never' : d.groups[g].since + ' days ago'}`
  const line = (l: Line) => `${l}: ${d.lines[l].days} days in 4 weeks, last ${d.lines[l].since === null ? 'never' : d.lines[l].since + ' days ago'}`
  const lifts = d.lifts.slice(0, 20).map((l) => `${l.name} (${l.group ?? 'other'}) ${l.lastReps ?? ''} reps, ${l.since} days ago`)
  const acts = d.activities.map((a) => `${a.name} (${a.line}) ${a.times} times, ${a.minutes} min`)
  return [
    instructions,
    // The answer is read the day before and in the gym the next day, so its reason names no day.
    'The session is for tomorrow, and every "days ago" below counts back from today. In "why", give the reason without the words today, yesterday or tomorrow: it is read both the day before and on the day.',
    `Active ${d.activeDays} of the last 28 days; last session ${d.daysSinceAny === null ? 'never' : d.daysSinceAny + ' days ago'}.`,
    // Only the lines the person uses: a line with nothing logged is not "rested", and was read as if it were.
    'Lines: ' + (LINES.filter((l) => d.lines[l].since !== null).map(line).join('; ') || 'none yet'),
    // Only the parts trained: "core: last never" read as "rested longest", and a plank came back for someone who
    // had never done one.
    'Strength by part of the body: ' + (GROUPS.filter((g) => d.groups[g].since !== null).map(group).join('; ') || 'none yet'),
    'Lifts done: ' + (lifts.join('; ') || 'none'),
    'Activities done: ' + (acts.join('; ') || 'none'),
    'Suggest only lifts and activities from the lists above. A line or an activity with nothing logged is not rested: leave it out.',
    // A plan the person imported: the planner picks the day of it that suits tomorrow.
    ...(plan
      ? [`Their plan, "${plan.title}". Follow it: pick the day that suits tomorrow, keep to its lifts, sets and reps, and name the day in "why". ${planLines(plan).join(' | ').slice(0, 1500)}`]
      : []),
  ].join('\n')
}

interface RawPlan {
  line?: unknown
  why?: unknown
  lifts?: Array<{ name?: unknown; sets?: unknown; reps?: unknown; seconds?: unknown }>
  activities?: Array<{ name?: unknown; minutes?: unknown }>
}

const int = (x: unknown, lo: number, hi: number) => (typeof x === 'number' && Number.isInteger(x) && x >= lo && x <= hi ? x : null)

/**
 * Turns the planner's answer into a stored suggestion, or null when it does not fit. Names are matched to the
 * app's own lifts; each weight is the person's last weight for that lift, counted in code.
 */
export function toSuggestion(
  json: unknown,
  sessions: Session[],
  forDay: Date,
  servedBy: Suggestion['servedBy'],
  now: Date,
  plan: Plan | null = null,
): Suggestion | null {
  const p = json as RawPlan
  if (!p || typeof p !== 'object') return null
  const last = lastWeightFrom(sessions)
  // A lift counts only if the person has logged it or their plan has it, as with activities below.
  const known = new Set(
    [...sessions.flatMap((s) => s.stations.map((st) => st.name)), ...(plan?.days.flatMap((d) => d.lifts.map((l) => l.name)) ?? [])].map(
      (n) => findLift(n).info.name,
    ),
  )
  const lifts: PlannedLift[] = []
  for (const l of p.lifts ?? []) {
    if (typeof l?.name !== 'string' || !l.name.trim()) continue
    const sets = int(l.sets, 1, 10)
    const seconds = int(l.seconds, 5, 600)
    const reps = seconds === null ? int(l.reps, 1, 50) : null
    if (sets === null || (reps === null && seconds === null)) continue
    const { info } = findLift(l.name)
    if (!known.has(info.name) || lifts.some((x) => x.name === info.name)) continue
    lifts.push({ name: info.name, group: info.group, sets, reps, seconds, kg: last(info.name) })
  }
  // An activity counts only if the person has logged it: the model once offered football to someone who never plays.
  const done = new Set(sessions.flatMap((s) => s.classes.map((c) => c.name.toLowerCase())))
  const activities = (p.activities ?? []).flatMap((a) => {
    const minutes = int(a?.minutes, 5, 240)
    if (typeof a?.name !== 'string' || minutes === null) return []
    const { info } = findClass(a.name)
    return done.has(info.name.toLowerCase()) ? [{ name: info.name, minutes, line: info.line }] : []
  })
  if (!lifts.length && !activities.length) return null
  // The heading line is one the session is on, whatever the model said.
  const on = new Set<Line>([...(lifts.length ? (['strength'] as Line[]) : []), ...activities.map((a) => a.line)])
  const line = on.has(p.line as Line) ? (p.line as Line) : lifts.length ? 'strength' : activities[0].line
  const why = typeof p.why === 'string' && p.why.trim() ? p.why.trim().slice(0, 200) : 'A session from what you have been doing.'
  return {
    id: `suggestion-${dayKey(forDay)}-${now.getTime()}`,
    forDay: dayKey(forDay),
    at: now.toISOString(),
    servedBy,
    line,
    lifts: lifts.slice(0, 8),
    activities: activities.slice(0, 2),
    why,
  }
}

const LINE_NAME: Record<Line, string> = { strength: 'Strength', cardio: 'Cardio', sport: 'Sport', mobility: 'Mobility' }

/**
 * Tomorrow's session written in plain code from the person's own log, for when the cloud cannot write one (offline,
 * the allowance used up, the request refused, or no Firebase at all): the line that has rested longest among the
 * ones they use, with their last session on it. Null with nothing logged.
 */
export function fallbackSuggestion(sessions: Session[], forDay: Date, now: Date): Suggestion | null {
  const own = sessions.filter((s) => !s.sample)
  const log = (own.length ? own : sessions).filter((s) => s.stations.length || s.classes.length).sort((a, b) => b.at.localeCompare(a.at))
  if (!log.length) return null
  // When each line was last done; the one done longest ago has rested longest.
  const lastOn = new Map<Line, Session>()
  for (const s of log) {
    if (s.stations.length && !lastOn.has('strength')) lastOn.set('strength', s)
    for (const c of s.classes) if (!lastOn.has(c.line)) lastOn.set(c.line, s)
  }
  const [line, from] = [...lastOn.entries()].sort((a, b) => a[1].at.localeCompare(b[1].at))[0]
  const last = lastWeightFrom(log)
  const lifts: PlannedLift[] =
    line === 'strength'
      ? from.stations.filter((st) => st.sets > 0 && (st.reps !== null || st.seconds !== null)).slice(0, 6).map((st) => ({ name: st.name, group: st.group, sets: st.sets, reps: st.reps, seconds: st.seconds, kg: last(st.name) }))
      : []
  const activities = line === 'strength' ? [] : from.classes.filter((c) => c.line === line && c.minutes > 0).slice(0, 1).map((c) => ({ name: c.name, minutes: c.minutes, line }))
  return {
    id: `suggestion-${dayKey(forDay)}-${now.getTime()}`,
    forDay: dayKey(forDay),
    at: now.toISOString(),
    servedBy: 'on-device',
    line,
    lifts,
    activities,
    why: lastOn.size === 1 ? `From your own log: your last ${LINE_NAME[line]} session again.` : `From your own log: ${LINE_NAME[line]} has had the longest rest of the lines you use.`,
  }
}

/** The day after `now`, local time. */
export const tomorrowOf = (now: Date) => new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1)

/** When the log's training last changed: the latest save or change of a real session. */
export function lastLogged(sessions: Session[]): number {
  let t = 0
  for (const s of sessions) {
    if (s.sample) continue
    const at = Date.parse(s.changedAt ?? s.at)
    if (!Number.isNaN(at) && at > t) t = at
  }
  return t
}

/**
 * Whether it is time to write tomorrow's session: from 5 pm, with something logged to go on, when there is none yet,
 * or when the one the app wrote is older than the last thing logged (a walk logged after the plan was written would
 * otherwise leave "Cardio has rested longest" standing). A session the person set themselves is never replaced.
 */
export function shouldPlan(suggestions: Suggestion[], sessions: Session[], now: Date): boolean {
  if (now.getHours() < 17 || sessions.filter((s) => !s.sample).length === 0) return false
  const tomorrow = dayKey(tomorrowOf(now))
  const mine = suggestions.filter((s) => s.forDay === tomorrow && s.servedBy !== 'sample')
  if (mine.length === 0) return true
  if (mine.some((s) => s.servedBy === 'you' || (s.adjusted?.length ?? 0) > 0)) return false
  const written = Math.max(...mine.map((s) => Date.parse(s.at)).filter((t) => !Number.isNaN(t)))
  return Number.isFinite(written) && lastLogged(sessions) > written
}

export { MUSCLES }
