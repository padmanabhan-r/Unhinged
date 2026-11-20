import { findLift, type Line } from './lifts'
import { findClass, type Learned } from './classes'
import type { ClassBlock, Station } from './model'

export type { Station }

export type LastWeight = (liftName: string) => number | null

const SETS_REPS = /(\d{1,2})\s*(?:x|×|\*|by)\s*(\d{1,3})/i
const WEIGHT = /(?:@\s*|\bat\s+)(\d{1,3}(?:\.\d+)?)\s*(?:kg|kgs|kilos)?|(\d{1,3}(?:\.\d+)?)\s*(?:kg|kgs|kilos)\b/i

const DURATION = /(\d+(?:\.\d+)?)\s*(hours?|hrs?|h|minutes?|mins?|m)\b/i
const DISTANCE = /\d+(?:\.\d+)?\s*(?:km|k|mi|miles?)\b/gi
const FILLER = /\b(?:class|session|workout|of|for|in|a|an|did|went|to|the|today|this|morning|evening)\b/gi

/** One thing read from the user's words, in the order they wrote it. */
export type Read = { kind: 'lift'; station: Station } | { kind: 'class'; block: ClassBlock }

function readLift(source: string, lastWeight: LastWeight): Station | null {
  const sr = source.match(SETS_REPS)
  if (!sr) return null
  const rest = source.replace(SETS_REPS, ' ')
  const w = rest.match(WEIGHT)
  const label = rest.replace(WEIGHT, ' ').replace(/[^a-zA-Z\- ]+/g, ' ').trim()
  if (!label) return null
  const { info } = findLift(label)
  const guess: Station['guess'] = []
  let kg: number | null = w ? Number(w[1] ?? w[2]) : null
  if (kg === null) {
    kg = lastWeight(info.name)
    if (kg !== null) guess.push('kg')
  }
  return { source, name: info.name, group: info.group, sets: Number(sr[1]), reps: Number(sr[2]), seconds: null, kg, guess }
}

/** A stretch of time with no sets: a name and how long. "pilates 50 min", "ran 5k in 28 min", "badminton 1 hr". */
function readClass(source: string, learned: Learned): ClassBlock | null {
  const d = source.match(DURATION)
  if (!d) return null
  const hours = /^h/i.test(d[2])
  const minutes = Math.round(Number(d[1]) * (hours ? 60 : 1))
  if (minutes < 1 || minutes > 600) return null
  const label = source
    .replace(DURATION, ' ')
    .replace(DISTANCE, ' ')
    .replace(FILLER, ' ')
    .replace(/[^a-zA-Z\- ]+/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
  if (!label || /^(rest|rested|break)$/i.test(label)) return null
  const { info, known } = findClass(label, learned)
  return known ? { source, name: info.name, minutes, line: info.line } : { source, name: info.name, minutes, line: info.line, unsure: true }
}

/**
 * Reads clean gym shorthand without a model: "bench 4x8 @60, ohp 3x10 @30, pilates 50 min".
 * This is the instant path and the fallback when no model is available. Anything it has to
 * assume is listed in a station's `guess` so the interface can flag it.
 */
export function readLine(text: string, lastWeight: LastWeight = () => null, learned: Learned = {}): Read[] {
  const out: Read[] = []
  for (const part of text.split(/[,;\n]+|\bthen\b/i)) {
    const source = part.trim()
    if (!source) continue
    const station = readLift(source, lastWeight)
    if (station) {
      out.push({ kind: 'lift', station })
      continue
    }
    const block = readClass(source, learned)
    if (block) out.push({ kind: 'class', block })
  }
  return out
}

/** Only the lifts from `readLine`. */
export function readShorthand(text: string, lastWeight: LastWeight = () => null): Station[] {
  return readLine(text, lastWeight).flatMap((r) => (r.kind === 'lift' ? [r.station] : []))
}

/**
 * The line a session rides on. A session with lifts is a Strength session, unless the time spent on
 * another line clearly outweighs them (more than three minutes for every set). With no lifts it is the
 * line with the most minutes.
 */
export function sessionLine(stations: Station[], classes: ClassBlock[] = []): Line {
  const minutes = new Map<Line, number>()
  for (const c of classes) minutes.set(c.line, (minutes.get(c.line) ?? 0) + c.minutes)
  let best: Line = 'strength'
  let most = -1
  for (const [line, m] of minutes) if (m > most) [best, most] = [line, m]
  const sets = stations.reduce((n, s) => n + s.sets, 0)
  if (sets > 0 && (best === 'strength' || most <= sets * 3)) return 'strength'
  return best
}
