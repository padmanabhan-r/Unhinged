import { findClass, type Learned } from './classes'
import { findLift, LIFT_NAMES } from './lifts'
import type { ClassBlock, Station } from './model'
import { scrubForCloud } from './notes'
import type { Read } from './parse'

// The model reads the parts of a line the rules could not: other word orders, typos, spoken numbers,
// a different weight on each set, pounds. Its answer is checked and tidied here in code; nothing it says
// is used until it fits this shape.

/** One thing the model read, before it is checked. */
export interface ModelItem {
  kind: 'lift' | 'activity'
  name: string
  sets: number | null
  reps: number | null
  seconds: number | null
  weight: number | null
  unit: 'kg' | 'lb' | 'none' | null
  minutes: number | null
}

/** The JSON Schema the model's answer must follow, on the device and in the cloud. */
export const READING_SCHEMA = {
  type: 'object',
  properties: {
    items: {
      type: 'array',
      items: {
        type: 'object',
        properties: {
          kind: { type: 'string', enum: ['lift', 'activity'] },
          name: { type: 'string' },
          sets: { type: ['integer', 'null'] },
          reps: { type: ['integer', 'null'] },
          seconds: { type: ['integer', 'null'] },
          weight: { type: ['number', 'null'] },
          unit: { type: ['string', 'null'], enum: ['kg', 'lb', 'none', null] },
          minutes: { type: ['integer', 'null'] },
        },
        required: ['kind', 'name', 'sets', 'reps', 'seconds', 'weight', 'unit', 'minutes'],
      },
    },
  },
  required: ['items'],
} as const

/** The instruction sent with each part. Short, because the on-device model is small. */
export function readingPrompt(text: string): string {
  return [
    'Read this gym log entry into JSON. Use only what is written; never invent a number.',
    'A lift: kind "lift", its usual name, sets, reps (or seconds for a timed hold), weight and unit ("kg", "lb", or "none" for bodyweight; null when no weight is given).',
    'When sets differ, write one item per distinct set, each with sets 1, in order. "60x8" means 60 kg for 8 reps.',
    'A run, a game or a class: kind "activity", its name and minutes.',
    'Numbers may be words ("four sets of eight at sixty"). "20s" means 20 kg dumbbells.',
    `Lift names to use when they fit: ${LIFT_NAMES.join(', ')}.`,
    `Entry: ${text}`,
  ].join('\n')
}

const LB = 0.45359237

/** Rounds to the nearest 0.5 kg, the smallest step on most gym equipment. */
const roundKg = (kg: number) => Math.round(kg * 2) / 2

function toStation(item: ModelItem, source: string): Station | null {
  const sets = item.sets ?? 1
  if (!Number.isInteger(sets) || sets < 1 || sets > 20) return null
  const timed = item.seconds !== null && item.seconds > 0 && (item.reps === null || item.reps === 0)
  const reps = timed ? null : item.reps
  if (!timed && (reps === null || !Number.isInteger(reps) || reps < 1 || reps > 200)) return null
  let kg: number | null = null
  if (item.weight !== null && item.weight > 0 && item.unit !== 'none') {
    kg = item.unit === 'lb' ? roundKg(item.weight * LB) : item.weight
    if (kg > 500) return null
  }
  const { info } = findLift(item.name)
  return { source, name: info.name, group: info.group, sets, reps, seconds: timed ? item.seconds : null, kg, guess: [] }
}

function toBlock(item: ModelItem, source: string, learned: Learned): ClassBlock | null {
  if (item.minutes === null || item.minutes < 1 || item.minutes > 600) return null
  const { info, known } = findClass(item.name, learned)
  return known ? { source, name: info.name, minutes: item.minutes, line: info.line } : { source, name: info.name, minutes: item.minutes, line: info.line, unsure: true }
}

const sameSet = (a: Station, b: Station) =>
  a.name === b.name && a.reps === b.reps && a.seconds === b.seconds && a.kg === b.kg

/**
 * Turns the model's answer into readings, or null when it does not fit. Lift and activity names are
 * matched against the app's own tables; pounds become kilograms; identical sets in a row are merged.
 */
export function fromModel(json: unknown, source: string, learned: Learned = {}): Read[] | null {
  const items = (json as { items?: unknown })?.items
  if (!Array.isArray(items)) return null
  const out: Read[] = []
  for (const raw of items as ModelItem[]) {
    if (!raw || typeof raw.name !== 'string' || !raw.name.trim()) continue
    if (raw.kind === 'activity') {
      const block = toBlock(raw, source, learned)
      if (block) out.push({ kind: 'class', block })
      continue
    }
    const station = toStation(raw, source)
    if (!station) continue
    const prev = out[out.length - 1]
    if (prev?.kind === 'lift' && sameSet(prev.station, station)) prev.station = { ...prev.station, sets: prev.station.sets + station.sets }
    else out.push({ kind: 'lift', station })
  }
  return out.length ? out : null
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

/** What is sent to the model for one part: never a body note, since the model may be in the cloud. */
export const modelInput = (workout: string) => scrubForCloud(workout)
