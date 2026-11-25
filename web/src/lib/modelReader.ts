import { findClass, type Learned } from './classes'
import { findLift, isLiftName, LIFT_NAMES } from './lifts'
import type { ClassBlock, OffRail, Station } from './model'
import { scrubForCloud } from './notes'
import type { LastWeight, Read } from './parse'
import { DEFAULTS, READING_RULES } from './settings'
import type { Line } from './lifts'

// The model reads the whole line as it was typed or said, in any wording, and answers in one fixed shape:
// what the person meant (logging a workout, a note, a question) and each lift or activity in it. Its answer is
// checked and tidied here in code; nothing it says is used until it fits this shape. Kept in step with
// android/.../core/ModelReader.kt.

/** What the person meant by the line, as the model judged it. */
export type Intent = 'log' | 'note' | 'question' | 'unclear'

/** The model's judgement of what the line is for, or null when it did not say. */
export function intentOf(json: unknown): Intent | null {
  const k = String((json as { intent?: unknown })?.intent ?? '').trim().toLowerCase()
  return k === 'log' || k === 'note' || k === 'question' || k === 'unclear' ? k : null
}

/** One thing the model read, before it is checked. */
export interface ModelItem {
  kind: 'lift' | 'activity' | 'other'
  name: string
  sets: number | null
  reps: number | null
  seconds: number | null
  weight: number | null
  unit: 'kg' | 'lb' | 'none' | null
  minutes: number | null
  /** For an activity: the line it rides on, as the model judged it. */
  line?: Line | null
  /** For something that is not training: how many, when said or countable. */
  count?: number | null
}

/** The JSON Schema the model's answer must follow, on the device and in the cloud. */
export const READING_SCHEMA = {
  type: 'object',
  properties: {
    intent: { type: 'string', enum: ['log', 'note', 'question', 'unclear'] },
    items: {
      type: 'array',
      items: {
        type: 'object',
        properties: {
          kind: { type: 'string', enum: ['lift', 'activity', 'other'] },
          name: { type: 'string' },
          sets: { type: ['integer', 'null'] },
          reps: { type: ['integer', 'null'] },
          seconds: { type: ['integer', 'null'] },
          weight: { type: ['number', 'null'] },
          unit: { type: ['string', 'null'], enum: ['kg', 'lb', 'none', null] },
          minutes: { type: ['integer', 'null'] },
          line: { type: ['string', 'null'], enum: ['strength', 'cardio', 'sport', 'mobility', null] },
          count: { type: ['integer', 'null'] },
        },
        required: ['kind', 'name', 'sets', 'reps', 'seconds', 'weight', 'unit', 'minutes', 'line', 'count'],
      },
    },
  },
  required: ['intent', 'items'],
} as const

/**
 * The prompt sent with a line: the instructions (short, because the on-device model is small; they can be
 * changed from Remote Config), the intents, the app's own lift names, then the entry.
 */
export function readingPrompt(text: string, instructions: string = DEFAULTS.readingInstructions): string {
  return [instructions, READING_RULES, `Lift names to use when they fit: ${LIFT_NAMES.join(', ')}.`, `Entry: ${text}`].join('\n')
}

const LB = 0.45359237

/** Rounds to the nearest 0.5 kg, the smallest step on most gym equipment. */
const roundKg = (kg: number) => Math.round(kg * 2) / 2

function toStation(item: ModelItem, source: string, lastWeight: LastWeight): Station | null {
  const timed = item.seconds !== null && item.seconds > 0 && (item.reps === null || item.reps === 0)
  // A lift named with no sets, reps or time ("glute bridges") is logged as done, the amount not known: sets 0.
  const unsaid = item.sets === null && !timed && item.reps === null
  const sets = unsaid ? 0 : (item.sets ?? 1)
  if (!unsaid && (!Number.isInteger(sets) || sets < 1 || sets > 20)) return null
  // Sets said but no reps ("3 sets of planks") keeps the sets, the reps not known.
  // Reps of 0 is a bad reading, not an unsaid amount, and is refused below.
  const reps = timed || unsaid || item.reps === null ? null : item.reps
  if (reps !== null && (!Number.isInteger(reps) || reps < 1 || reps > 200)) return null
  // A number is a weight whatever unit came with it: the model sometimes says "none" for "at 80".
  let kg: number | null = null
  if (item.weight !== null && item.weight > 0) {
    kg = item.unit === 'lb' ? roundKg(item.weight * LB) : item.weight
    if (kg > 500) return null
  }
  const { info } = findLift(item.name)
  // No weight said, and not said to be bodyweight: last time's weight, marked as a guess to confirm (not for a lift
  // whose reps were not said either).
  const guessed = kg === null && item.unit !== 'none' && reps !== null ? lastWeight(info.name) : null
  return { source, name: info.name, group: info.group, sets, reps, seconds: timed ? item.seconds : null, kg: kg ?? guessed, guess: guessed !== null ? ['kg'] : [] }
}

function toBlock(item: ModelItem, source: string, learned: Learned): ClassBlock | null {
  // An activity with no time said ("a 5k run") is logged as done, the time not known: minutes 0.
  const minutes = item.minutes ?? 0
  if (!Number.isInteger(minutes) || minutes < 0 || minutes > 600) return null
  const { info, known } = findClass(item.name, learned)
  if (known) return { source, name: info.name, minutes, line: info.line }
  // An activity the app does not know rides on the line the model gave it, so nothing is asked.
  const said = (['strength', 'cardio', 'sport', 'mobility'] as const).find((l) => l === String(item.line ?? '').trim().toLowerCase())
  return said ? { source, name: info.name, minutes, line: said } : { source, name: info.name, minutes, line: info.line, unsure: true }
}

/** A thing that is not training, tidied: a short name with a capital, and a count only when it is a sensible whole number. */
function toOffRail(item: ModelItem): OffRail {
  let name = item.name.trim().replace(/\s+/g, ' ')
  if (name.length > 40) name = name.slice(0, 41).replace(/\s+\S*$/, '').slice(0, 40)
  const n = Number(item.count)
  return { name: name.charAt(0).toUpperCase() + name.slice(1), count: Number.isInteger(n) && n >= 1 && n <= 100 ? n : null }
}

/** A thing and its plural are the same thing: "Beer" and "Beers" share a key ("glass" keeps its double s). */
const railKey = (name: string) => {
  const k = name.toLowerCase()
  return /ss$/.test(k) ? k : k.replace(/s$/, '')
}

const sameSet = (a: Station, b: Station) =>
  a.name === b.name && a.reps === b.reps && a.seconds === b.seconds && a.kg === b.kg

/**
 * Turns the model's answer into readings, or null when it does not fit. Lift and activity names are
 * matched against the app's own tables; pounds become kilograms; identical sets in a row are merged.
 */
export function fromModel(json: unknown, source: string, learned: Learned = {}, lastWeight: LastWeight = () => null): Read[] | null {
  const items = (json as { items?: unknown })?.items
  if (!Array.isArray(items)) return null
  const out: Read[] = []
  // Each thing off the rails, by name, with every count said for it.
  const counts = new Map<string, Array<number | null>>()
  for (const said of items as ModelItem[]) {
    if (!said || typeof said.name !== 'string' || !said.name.trim()) continue
    let raw = said
    // Exercise is never off the rails, whatever a small model says: a lift it filed as something else goes on as a
    // lift to check (its count as the reps), and a known activity as an activity.
    if (raw.kind === 'other' && isLiftName(raw.name)) raw = { ...raw, kind: 'lift', sets: raw.sets ?? 1, reps: raw.reps ?? raw.count ?? null }
    else if (raw.kind === 'other' && findClass(raw.name, learned).known) raw = { ...raw, kind: 'activity' }
    if (raw.kind === 'other') {
      const item = toOffRail(raw)
      const key = railKey(item.name)
      const seen = counts.get(key)
      if (seen) seen.push(item.count)
      else {
        counts.set(key, [item.count])
        out.push({ kind: 'other', item })
      }
      continue
    }
    if (raw.kind === 'activity') {
      const block = toBlock(raw, source, learned)
      if (block) out.push({ kind: 'class', block })
      continue
    }
    const station = toStation(raw, source, lastWeight)
    if (!station) continue
    const prev = out[out.length - 1]
    if (prev?.kind === 'lift' && sameSet(prev.station, station)) prev.station = { ...prev.station, sets: prev.station.sets + station.sets }
    else out.push({ kind: 'lift', station })
  }
  // The same thing named more than once: a count above 1 is a total the model also gave mention by mention, so the
  // largest is kept ("beer 3, beer 1, beer 1" is 3); otherwise each mention is one more ("beer, beer, beer" is 3).
  for (const r of out) {
    if (r.kind !== 'other') continue
    const said = counts.get(railKey(r.item.name)) ?? []
    if (said.length < 2) continue
    const each = said.map((c) => c ?? 1)
    r.item = { ...r.item, count: each.some((c) => c > 1) ? Math.max(...each) : each.reduce((a, b) => a + b, 0) }
  }
  // A lift or activity mentioned with no numbers and again with them ("a pull up session ... 20x1 pullups") is the
  // same thing once: the mention with no amount is dropped.
  const counted = new Set(out.flatMap((r) => (r.kind === 'lift' && r.station.sets > 0 ? [`l:${r.station.name}`] : r.kind === 'class' && r.block.minutes > 0 ? [`c:${r.block.name}`] : [])))
  const seen = new Set<string>()
  const kept = out.filter((r) => {
    const key = r.kind === 'lift' && r.station.sets === 0 ? `l:${r.station.name}` : r.kind === 'class' && r.block.minutes === 0 ? `c:${r.block.name}` : null
    if (key === null) return true
    if (counted.has(key) || seen.has(key)) return false
    seen.add(key)
    return true
  })
  return kept.length ? kept : null
}

/** Parses the model's text, which may arrive wrapped in a code fence. */
export function parseModelText(text: string): unknown {
  const t = text.trim().replace(/^```(?:json)?\s*/i, '').replace(/```$/, '').trim()
  try {
    return JSON.parse(t)
  } catch {
    return null
  }
}

/** What is sent to the model for a line: never a body note, since the model may be in the cloud. */
export const modelInput = (workout: string) => scrubForCloud(workout)
