import { findLift } from './lifts'
import type { Plan, PlannedLift, Session, Suggestion } from './model'
import { lastWeightFrom } from './week'

// Plan import: a photo or a PDF of a training plan, read by the cloud model through Firebase AI Logic (the
// on-device models cannot take a PDF through it, and a page of small type needs the larger model). What it
// reads is checked here, shown to the person, and only stored once they say so. The picture or file itself
// is not kept.

/** The longest side a photo is shrunk to before it is sent. Enough to read a printed plan. */
export const MAX_SIDE = 1600
/** The largest PDF that is sent. */
export const MAX_PDF_BYTES = 4 * 1024 * 1024

/** The JSON Schema the model's answer must follow. */
export const IMPORT_SCHEMA = {
  type: 'object',
  properties: {
    title: { type: 'string' },
    days: {
      type: 'array',
      items: {
        type: 'object',
        properties: {
          name: { type: 'string' },
          lifts: {
            type: 'array',
            items: {
              type: 'object',
              // Reps and seconds may come as text: a range ("8-10") is kept and read as its top number in code; held to
              // whole numbers only, the model sometimes left a range empty and the lift was lost.
              properties: { name: { type: 'string' }, sets: { type: 'integer' }, reps: { type: ['integer', 'string', 'null'] }, seconds: { type: ['integer', 'string', 'null'] } },
              required: ['name', 'sets', 'reps', 'seconds'],
            },
          },
        },
        required: ['name', 'lifts'],
      },
    },
  },
  required: ['title', 'days'],
} as const

interface RawPlan {
  title?: unknown
  days?: Array<{ name?: unknown; lifts?: Array<{ name?: unknown; sets?: unknown; reps?: unknown; seconds?: unknown }> }>
}

/**
 * A whole number in a range. The model sometimes writes one as text ("15"), and a plan's range as text ("6–10",
 * "8 to 12"); a range counts as its top, which is what the model picks when made to give a single number.
 */
const int = (x: unknown, lo: number, hi: number) => {
  const n = typeof x === 'number' ? x : typeof x === 'string' ? topOf(x) : null
  return n !== null && Number.isInteger(n) && n >= lo && n <= hi ? n : null
}
const topOf = (s: string) => {
  const m = /^\s*(\d+)(?:\s*(?:-|–|—|to)\s*(\d+))?/i.exec(s)
  return m ? Number(m[2] ?? m[1]) : null
}
const text = (x: unknown, max: number) => (typeof x === 'string' ? x.replace(/\s+/g, ' ').trim().slice(0, max) : '')

/**
 * Turns the model's answer into a plan, or null when there is no plan in it. Lift names are matched to the
 * app's own where they are known; sets and reps must be sensible; a day with nothing readable in it is dropped.
 * No weights are taken from the page: the app fills those from the person's own history when a day is used.
 */
export function toPlan(json: unknown, from: Plan['from'], now: Date, id: string): Plan | null {
  const p = json as RawPlan
  if (!p || typeof p !== 'object' || !Array.isArray(p.days)) return null
  const days: Plan['days'] = []
  for (const d of p.days.slice(0, 14)) {
    const lifts: PlannedLift[] = []
    for (const l of Array.isArray(d?.lifts) ? d.lifts.slice(0, 12) : []) {
      const said = text(l?.name, 64)
      const sets = int(l?.sets, 1, 10)
      const seconds = int(l?.seconds, 5, 600)
      const reps = seconds === null ? int(l?.reps, 1, 50) : null
      if (!said || sets === null || (reps === null && seconds === null)) continue
      const { info, known } = findLift(said)
      const name = known ? info.name : said
      if (lifts.some((x) => x.name === name)) continue
      lifts.push({ name, group: known ? info.group : null, sets, reps, seconds, kg: null })
    }
    if (lifts.length) days.push({ name: text(d?.name, 40) || `Day ${days.length + 1}`, lifts })
  }
  if (!days.length) return null
  return { id, at: now.toISOString(), title: text(p.title, 80) || 'Imported plan', from, days }
}

/** The plan as one line per day, for the planner and for a report: "Push: Bench press 4x8, Dips 3x10". */
export function planLines(plan: Plan): string[] {
  return plan.days.map((d) => `${d.name}: ${d.lifts.map((l) => `${l.name} ${l.sets}x${l.seconds !== null ? `${l.seconds}s` : l.reps}`).join(', ')}`)
}

/**
 * Which day of the plan a session follows: the day sharing the most lifts with it, by the app's own lift names, or
 * -1 when none does. Used to open that day when the plan is shown.
 */
export function nextPlanDay(plan: Plan, lifts: PlannedLift[]): number {
  const key = (name: string) => findLift(name).info.name.toLowerCase()
  const want = new Set(lifts.map((l) => key(l.name)))
  let best = -1
  let most = 0
  plan.days.forEach((d, i) => {
    const shared = d.lifts.filter((l) => want.has(key(l.name))).length
    if (shared > most) {
      most = shared
      best = i
    }
  })
  return best
}

/**
 * The plan day to do next: the one after the day the last training session followed, in the plan's order and round
 * to the first again; the first day when nothing logged follows the plan. The person's own log counts over the sample.
 */
export function upNextDay(plan: Plan, sessions: Session[]): number {
  const own = sessions.filter((s) => !s.sample)
  const log = (own.length ? own : sessions).filter((s) => s.stations.length).sort((a, b) => b.at.localeCompare(a.at))
  for (const s of log) {
    const day = nextPlanDay(plan, s.stations.map((st) => ({ name: st.name, group: st.group, sets: st.sets, reps: st.reps, seconds: st.seconds, kg: st.kg })))
    if (day >= 0) return (day + 1) % plan.days.length
  }
  return 0
}

/**
 * A plan day set by the person as the session for a day: the day's lifts, sets and reps exactly as the plan writes
 * them, with weights from their own log, since a plan's weights are not kept. Plain code, no model, so it works offline.
 */
export function fromPlanDay(plan: Plan, index: number, sessions: Session[], forDay: string, now: Date, id: string): Suggestion {
  const day = plan.days[index]
  const last = lastWeightFrom(sessions)
  return {
    id,
    forDay,
    at: now.toISOString(),
    servedBy: 'you',
    line: 'strength',
    lifts: day.lifts.map((l) => ({ ...l, kg: last(l.name) })),
    activities: [],
    why: `Day ${index + 1} of your plan: ${day.name}.`,
    adjusted: [],
  }
}

/** The plan day a session was set from, by the person, with the day's lifts unchanged; -1 when it was not. */
export function setFromDay(plan: Plan, s: Suggestion): number {
  if (s.servedBy !== 'you') return -1
  const names = s.lifts.map((l) => l.name).join('|')
  return plan.days.findIndex((d) => d.lifts.map((l) => l.name).join('|') === names && !(s.activities ?? []).length)
}

/** The plan in use: the newest one stored. */
export const currentPlan = (plans: Plan[]): Plan | null => [...plans].sort((a, b) => b.at.localeCompare(a.at))[0] ?? null

/** Whether a picked file can be imported, and as what. */
export function kindOf(file: { type: string; name: string; size: number }): { from: Plan['from'] } | { error: string } {
  const pdf = file.type === 'application/pdf' || /\.pdf$/i.test(file.name)
  if (pdf) return file.size > MAX_PDF_BYTES ? { error: 'That PDF is too large. Try one under 4 MB, or a photo of the page.' } : { from: 'pdf' }
  if (file.type.startsWith('image/')) return { from: 'photo' }
  return { error: 'Pick a photo or a PDF.' }
}

/** Shrinks a photo so its longest side is at most MAX_SIDE and returns it as a JPEG in base64. Browser only. */
export async function photoToJpeg(file: Blob): Promise<string> {
  const bitmap = await createImageBitmap(file)
  const scale = Math.min(1, MAX_SIDE / Math.max(bitmap.width, bitmap.height))
  const canvas = document.createElement('canvas')
  canvas.width = Math.round(bitmap.width * scale)
  canvas.height = Math.round(bitmap.height * scale)
  canvas.getContext('2d')!.drawImage(bitmap, 0, 0, canvas.width, canvas.height)
  bitmap.close()
  return canvas.toDataURL('image/jpeg', 0.85).split(',')[1]
}

/**
 * What the wait says while a plan is read, by the seconds gone: how long it usually takes (a PDF took about 9 s when
 * measured), then that it is still going, then that the cloud is slow. The same as android/.../core/PlanImport.kt.
 */
export function readingNote(seconds: number, from: 'pdf' | 'photo'): string {
  if (seconds < 12) return from === 'pdf' ? 'A PDF takes about ten seconds.' : 'A photo takes a few seconds.'
  if (seconds < 30) return 'Still reading. A long plan takes a little longer.'
  return 'The cloud is slow right now. Hold on, or try again in a moment.'
}
