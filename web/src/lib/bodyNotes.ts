import { muscleOf, type Group, type Line } from './lifts'
import type { BodyNote, Niggle, PlannedLift, Session, Suggestion } from './model'
import { lastWeightFrom } from './week'

// Notes about the body: weight, a sore knee, how a session felt. They are typed in the same line as the workout,
// split off before anything is read (notes.ts), and handled here. They never leave the device: plain code reads
// them first, the on-device model reads them when there is one, and nothing in here is ever put in a cloud
// prompt or synced. The app logs and remembers what was said. It never diagnoses and never advises.

/** The parts of the body the app recognises in a note. */
export const AREAS = ['lower back', 'knee', 'shoulder', 'back', 'neck', 'elbow', 'wrist', 'hip', 'ankle', 'hamstring', 'calf', 'quad', 'chest', 'groin', 'foot'] as const
export type Area = (typeof AREAS)[number]

const AREA_WORDS: Array<[RegExp, Area]> = [
  [/\blower back\b/i, 'lower back'],
  [/\bknees?\b/i, 'knee'],
  [/\bshoulders?\b/i, 'shoulder'],
  [/\bback\b/i, 'back'],
  [/\bneck\b/i, 'neck'],
  [/\belbows?\b/i, 'elbow'],
  [/\bwrists?\b/i, 'wrist'],
  [/\bhips?\b/i, 'hip'],
  [/\bankles?\b/i, 'ankle'],
  [/\b(?:hamstrings?|hammy|hammies)\b/i, 'hamstring'],
  [/\b(?:calf|calves)\b/i, 'calf'],
  [/\bquads?\b/i, 'quad'],
  [/\bchest\b/i, 'chest'],
  [/\bgroin\b/i, 'groin'],
  [/\b(?:foot|feet)\b/i, 'foot'],
]

const clauses = (text: string) => text.split(/[,;.\n]+|\s+(?:and|but)\s+/i).map((c) => c.trim()).filter(Boolean)

const sideOf = (clause: string): Niggle['side'] => (/\bleft\b/i.test(clause) ? 'left' : /\bright\b/i.test(clause) ? 'right' : undefined)

/** Each part of the body named in a note, with the words said about it. Plain code, no model. */
export function nigglesIn(text: string): Niggle[] {
  const out: Niggle[] = []
  for (const clause of clauses(text)) {
    for (const [re, area] of AREA_WORDS) {
      if (!re.test(clause)) continue
      // "lower back" is one place, not the lower back and the back.
      if (area === 'back' && /\blower back\b/i.test(clause)) continue
      const side = sideOf(clause)
      if (!out.some((n) => n.area === area && n.side === side)) out.push(side ? { area, side, note: clause } : { area, note: clause })
    }
  }
  return out
}

const LB = 0.45359237

/** Body weight when the note states it ("weighed 72.4", "bodyweight is 160 lb"), in kg, else null. */
export function weightIn(text: string): number | null {
  const m = text.match(/\b(?:weigh(?:ed|ing|s|t)?|body ?weight(?: is| was)?|bw)\s*(?:in\s+)?(?:at\s+)?(\d{2,3}(?:\.\d+)?)\s*(kgs?|kilos?|lbs?|pounds)?/i)
  if (!m) return null
  const n = Number(m[1])
  const kg = m[2] && /^(?:lb|pound)/i.test(m[2]) ? Math.round(n * LB * 10) / 10 : n
  return kg >= 25 && kg <= 300 ? kg : null
}

/** How the session felt, in the person's own words, when a clause says so and names no part of the body. */
export function feelIn(text: string): string | null {
  for (const clause of clauses(text)) {
    if (/\b(?:felt|feel|feeling|feels|tired|exhausted|knackered|slept)\b/i.test(clause) && !AREA_WORDS.some(([re]) => re.test(clause)) && weightIn(clause) === null) return clause
  }
  return null
}

/** A note as plain code reads it. Saved at once; the on-device model may fill in more afterwards. */
export function noteFromRules(words: string, at: Date, id: string, sessionId?: string): BodyNote {
  const text = words.trim()
  return { id, at: at.toISOString(), sessionId, words: text, weightKg: weightIn(text), niggles: nigglesIn(text), feel: feelIn(text), readBy: 'rules' }
}

/** The JSON Schema the on-device model's answer must follow. */
export const NOTE_SCHEMA = {
  type: 'object',
  properties: {
    niggles: {
      type: 'array',
      items: {
        type: 'object',
        properties: {
          area: { type: 'string', enum: [...AREAS] },
          side: { type: ['string', 'null'], enum: ['left', 'right', null] },
          note: { type: 'string' },
        },
        required: ['area', 'side', 'note'],
      },
    },
    feel: { type: ['string', 'null'] },
  },
  required: ['niggles', 'feel'],
} as const

/** The instruction for the on-device model. It copies out what was written; it is told not to judge or advise. */
export function notePrompt(note: string): string {
  return [
    'Someone wrote this note about their own body after training. Copy out what it says into JSON. Add nothing, explain nothing, give no advice.',
    `niggles: one item for each part of the body they mention a problem with. area is the closest of: ${AREAS.join(', ')}. side is "left", "right" or null. note is their own words about it.`,
    'feel: their own words on how the session felt overall, or null if they did not say.',
    `Note: ${note}`,
  ].join('\n')
}

const wordsOf = (s: string) => s.toLowerCase().match(/[a-z0-9']+/g) ?? []

/** True when every word of `said` is in the note: the model may only hand back the person's own words. */
function ownWords(said: string, note: string): boolean {
  const have = new Set(wordsOf(note))
  const w = wordsOf(said)
  return w.length > 0 && w.every((x) => have.has(x))
}

/**
 * Adds what the on-device model read to a note. Its answer is checked first: an area must be one the app
 * knows, and its words must be the person's own, so nothing the model made up (a cause, a diagnosis, advice)
 * can be stored. Returns the note unchanged when nothing in the answer fits.
 */
export function withModelReading(note: BodyNote, json: unknown): BodyNote {
  const j = json as { niggles?: unknown; feel?: unknown } | null
  if (!j || typeof j !== 'object') return note
  const niggles = [...note.niggles]
  let added = false
  for (const raw of Array.isArray(j.niggles) ? (j.niggles as Array<{ area?: unknown; side?: unknown; note?: unknown }>) : []) {
    const area = AREAS.find((a) => a === raw?.area)
    if (!area) continue
    const side = raw.side === 'left' || raw.side === 'right' ? raw.side : undefined
    if (niggles.some((n) => n.area === area && (n.side === side || !side || !n.side))) continue
    const said = typeof raw.note === 'string' && raw.note.length <= 160 && ownWords(raw.note, note.words) ? raw.note.trim() : note.words
    niggles.push(side ? { area, side, note: said } : { area, note: said })
    added = true
  }
  const feel = note.feel ?? (typeof j.feel === 'string' && j.feel.length <= 120 && ownWords(j.feel, note.words) && !niggles.some((n) => n.note === j.feel) ? j.feel.trim() : null)
  if (!added && feel === note.feel) return { ...note, readBy: 'on-device' }
  return { ...note, niggles, feel, readBy: 'on-device' }
}

/** How long a note about a part of the body keeps marking lifts. */
export const NIGGLE_DAYS = 7

export interface ActiveNiggle extends Niggle {
  noteId: string
  at: string
}

/** What is being remembered right now: the newest note for each part of the body from the last week, unless it has eased. */
export function activeNiggles(notes: BodyNote[], now: Date): ActiveNiggle[] {
  const since = now.getTime() - NIGGLE_DAYS * 864e5
  const out: ActiveNiggle[] = []
  for (const n of [...notes].sort((a, b) => b.at.localeCompare(a.at))) {
    const t = new Date(n.at).getTime()
    if (n.easedAt || t < since || t > now.getTime() + 864e5) continue
    for (const g of n.niggles) {
      if (!out.some((x) => x.area === g.area && x.side === g.side)) out.push({ ...g, noteId: n.id, at: n.at })
    }
  }
  return out
}

const LOWER: string[] = ['knee', 'hip', 'ankle', 'hamstring', 'calf', 'quad', 'groin', 'foot']
const OVERHEAD_PULLS = ['Pull-ups', 'Lat pulldown', 'Face pull']
const LOADS_THE_BACK = ['Squat', 'Front squat', 'Romanian deadlift', 'Deadlift', 'Hip thrust', 'Barbell row']

/** Whether a lift loads a part of the body. Used only to mark a lift so the person can decide; it is not advice. */
export function loads(area: string, lift: { name: string; group: Group | null }): boolean {
  const muscle = muscleOf(lift.name)
  if (LOWER.includes(area)) return lift.group === 'legs'
  if (area === 'shoulder') return lift.group === 'push' || OVERHEAD_PULLS.includes(lift.name)
  if (area === 'elbow' || area === 'wrist') return lift.group === 'push' || lift.group === 'pull'
  if (area === 'lower back' || area === 'back') return muscle === 'back' || lift.group === 'core' || LOADS_THE_BACK.includes(lift.name)
  if (area === 'neck') return muscle === 'shoulders' || muscle === 'back'
  if (area === 'chest') return muscle === 'chest' || lift.name === 'Dips'
  return false
}

/** Whether a run, a game or a class is marked for a part of the body. */
export function loadsActivity(area: string, line: Line): boolean {
  if (LOWER.includes(area) || area === 'lower back' || area === 'back' || area === 'neck') return line === 'cardio' || line === 'sport'
  if (area === 'shoulder' || area === 'elbow' || area === 'wrist') return line === 'sport'
  return false
}

/** For each lift and activity of a suggested session, the remembered note that touches it, or null. */
export function marksFor(s: Suggestion, niggles: ActiveNiggle[]): { lifts: Array<ActiveNiggle | null>; activities: Array<ActiveNiggle | null> } {
  return {
    lifts: s.lifts.map((l) => niggles.find((n) => loads(n.area, l)) ?? null),
    activities: (s.activities ?? []).map((a) => niggles.find((n) => loadsActivity(n.area, a.line)) ?? null),
  }
}

/**
 * Something to do in place of a marked lift: a lift from the person's own last four weeks that no remembered
 * note touches and that is not already in the session. From the same part of the body when there is one, and
 * the one that has rested longest. Null when their history has nothing that fits; the lift can still be left out.
 */
export function swapFor(lift: PlannedLift, s: Suggestion, sessions: Session[], niggles: ActiveNiggle[], now: Date): PlannedLift | null {
  const since = now.getTime() - 28 * 864e5
  const seen = new Map<string, { name: string; group: Group | null; reps: number | null; seconds: number | null }>()
  for (const session of [...sessions].sort((a, b) => b.at.localeCompare(a.at))) {
    if (new Date(session.at).getTime() < since) continue
    for (const st of session.stations) if (!seen.has(st.name)) seen.set(st.name, { name: st.name, group: st.group, reps: st.reps, seconds: st.seconds })
  }
  // `seen` runs from the most recent lift to the one done longest ago; the swap is taken from the far end.
  const free = [...seen.values()].reverse().filter((c) => !s.lifts.some((l) => l.name === c.name) && !niggles.some((n) => loads(n.area, c)))
  const pick = free.find((c) => c.group === lift.group) ?? free[0]
  if (!pick) return null
  const timed = pick.seconds !== null
  return { name: pick.name, group: pick.group, sets: lift.sets, reps: timed ? null : (pick.reps ?? lift.reps ?? 10), seconds: timed ? pick.seconds : null, kg: lastWeightFrom(sessions)(pick.name) }
}

/** The suggestion with one lift swapped for another, or left out when `to` is null. Done on the device. */
export function adjust(s: Suggestion, index: number, to: PlannedLift | null): Suggestion {
  const from = s.lifts[index]
  if (!from) return s
  const lifts = to ? s.lifts.map((l, i) => (i === index ? to : l)) : s.lifts.filter((_, i) => i !== index)
  return { ...s, lifts, adjusted: [...(s.adjusted ?? []), { from: from.name, to: to?.name ?? null }] }
}

/** "left knee", "lower back". */
export const niggleName = (n: Niggle) => (n.side ? `${n.side} ${n.area}` : n.area)

/** "Left knee", for the start of a line. */
export const niggleTitle = (n: Niggle) => niggleName(n).replace(/^./, (c) => c.toUpperCase())
