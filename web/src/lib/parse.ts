import { findLift, type Line } from './lifts'
import { findClass, type Learned } from './classes'
import type { ClassBlock, OffRail, Station } from './model'
import { splitNote } from './notes'
import { toKg, unitOfWord } from './units'

export type { Station }

export type LastWeight = (liftName: string) => number | null

const SETS_REPS = /(\d{1,2})\s*(?:x|×|\*|by|sets? of)\s*(\d{1,3})/i
/** Sets of a timed hold: "plank 3x60s", "3 x 45 sec", "3x1 min". */
const SETS_HOLD = /(\d{1,2})\s*(?:x|×|\*|by|sets? of)\s*(\d{1,3}(?:\.\d+)?)\s*(s|secs?|seconds?|min|mins?|minutes?)\b/i
const WEIGHT = /(?:@\s*|\bat\s+|\bwith\s+|\+\s*)(\d{1,3}(?:\.\d+)?)s?\s*(kg|kgs|kilos|lb|lbs|pounds)?\b|(\d{1,3}(?:\.\d+)?)\s*(kg|kgs|kilos|lb|lbs|pounds)\b/i
/** A bare number left after the sets and reps is the weight: "bench 60 4x8". */
const BARE = /(?:^|\s)(\d{1,3}(?:\.\d+)?)(?:\s|$)/

const DURATION = /(\d+(?:\.\d+)?)\s*(hours?|hrs?|h|minutes?|mins?|m)\b/i
/** Seconds said straight after the minutes: "5 minutes 37 seconds", "5m 37s". */
const AND_SECONDS = /^\s*(?:and\s+)?(\d{1,2})\s*(?:s|secs?|seconds?)\b/i
const DISTANCE = /\d+(?:\.\d+)?\s*(?:km|k|mi|miles?)\b/gi
const FILLER = /\b(?:class|session|workout|of|for|in|a|an|did|went|to|the|today|this|morning|evening)\b/gi

/** One thing read from the user's words, in the order they wrote it. */
export type Read = { kind: 'lift'; station: Station } | { kind: 'class'; block: ClassBlock } | { kind: 'other'; item: OffRail }


function readLift(source: string, lastWeight: LastWeight): Station | null {
  const hold = source.match(SETS_HOLD)
  const sr = hold ?? source.match(SETS_REPS)
  if (!sr) return null
  const sets = Number(sr[1])
  // "60x8" is a weight and reps, not sixty sets: leave it for the model.
  if (sets < 1 || sets > 20) return null
  const seconds = hold ? Math.round(Number(hold[2]) * (/^m/i.test(hold[3]) ? 60 : 1)) : null
  if (seconds !== null && (seconds < 1 || seconds > 1800)) return null
  let rest = source.replace(hold ? SETS_HOLD : SETS_REPS, ' ')
  const w = rest.match(WEIGHT)
  if (w) rest = rest.replace(WEIGHT, ' ')
  const bare = w ? null : rest.match(BARE)
  if (bare) rest = rest.replace(BARE, ' ')
  const label = rest.replace(/[^a-zA-Z\- ]+/g, ' ').replace(/\s+/g, ' ').trim()
  if (!label) return null
  const { info } = findLift(label)
  const guess: Station['guess'] = []
  let kg: number | null = null
  if (w) {
    // A number with no unit is in the unit in use; "kg", "lb" or "pounds" with it wins.
    kg = toKg(Number(w[1] ?? w[3]), unitOfWord(w[2] ?? w[4]))
  } else if (bare) kg = toKg(Number(bare[1]))
  if (kg === null) {
    kg = lastWeight(info.name)
    if (kg !== null) guess.push('kg')
  }
  return { source, name: info.name, group: info.group, sets, reps: seconds === null ? Number(sr[2]) : null, seconds, kg, guess }
}

/** A stretch of time with no sets: a name and how long. "pilates 50 min", "ran 5k in 28 min", "badminton 1 hr". */
function readClass(source: string, learned: Learned): ClassBlock | null {
  const d = source.match(DURATION)
  if (!d) return null
  const hours = /^h/i.test(d[2])
  const after = source.slice(d.index! + d[0].length)
  const secs = hours ? null : after.match(AND_SECONDS)
  const minutes = Math.round(Number(d[1]) * (hours ? 60 : 1) + (secs ? Number(secs[1]) / 60 : 0))
  if (minutes < 1 || minutes > 600) return null
  const label = (source.slice(0, d.index) + ' ' + after.slice(secs ? secs[0].length : 0))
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
  return readParts(text, lastWeight, learned).flatMap((p) => p.read)
}

/** The comma-separated parts of a line, in order. */
export const SEPARATORS = /[,;\n]+|\bthen\b/i

/** One part of the user's words and what the rules made of it. */
export interface Part {
  /** The part as typed. */
  source: string
  /** The part with any body note removed: what is read as a workout. */
  workout: string
  /** What was said about the body, kept on the device. */
  note: string
  read: Read[]
  /**
   * True when the rules could not read the workout here, or read a lift they do not know:
   * a part for the model to try.
   */
  unread: boolean
}

/** Splits a line into its parts and reads each with the rules. */
/** Words that say nothing about which lift: a part made only of these and numbers goes with the part before it. */
const NO_LIFT = /^(?:sets?|reps?|x|of|for|at|on|the|last|first|one|only|then|and|kg|kgs|lb|lbs|with|each|more|drop|set|was|were|did|on|top|plus)$/i

/** "65x6", "5, 4", "last set only 6": a part that names no lift continues the one before it. */
function continues(piece: string): boolean {
  const words = piece.replace(/[\d.@x×*+,]+/gi, ' ').split(/\s+/).filter(Boolean)
  return /\d/.test(piece) && words.every((w) => NO_LIFT.test(w))
}

/** The parts of a line: split on commas, with a part that names no lift joined to the one before it. */
function pieces(text: string): string[] {
  const out: string[] = []
  for (const raw of text.split(SEPARATORS)) {
    const piece = raw.trim()
    if (!piece) continue
    if (out.length && continues(piece)) out[out.length - 1] += ', ' + piece
    else out.push(piece)
  }
  return out
}

const PAIR = /^(\d{2,3}(?:\.\d+)?)\s*(?:x|×|\*)\s*(\d{1,2})$/i

/** Identical sets in a row become one station. */
function merge(stations: Station[]): Station[] {
  const out: Station[] = []
  for (const st of stations) {
    const prev = out[out.length - 1]
    if (prev && prev.name === st.name && prev.reps === st.reps && prev.seconds === st.seconds && prev.kg === st.kg) out[out.length - 1] = { ...prev, sets: prev.sets + st.sets }
    else out.push(st)
  }
  return out
}

/**
 * A lift with a different weight or reps on each set, written over several comma-separated pieces:
 * "bench 60x8, 65x6, 70x4" (weight x reps), "squat 100 for 5, 5, 4" (one weight, reps per set),
 * "ohp 3x8 @40, last set only 6". Returns null when the pieces do not fit one of these.
 */
function readPerSet(source: string): Station[] | null {
  const bits = source.split(',').map((b) => b.trim())
  const head = bits[0]
  const lift = (label: string) => findLift(label.replace(/[^a-zA-Z\- ]+/g, ' ').replace(/\s+/g, ' ').trim())
  const station = (name: string, group: Station['group'], reps: number, kg: number | null, sets = 1): Station => ({ source, name, group, sets, reps, seconds: null, kg, guess: [] })

  // bench 60x8, 65x6, 70x4
  const first = head.match(/^(.*?)\s+(\d{2,3}(?:\.\d+)?)\s*(?:x|×|\*)\s*(\d{1,2})$/i)
  if (first && Number(first[2]) > 20) {
    const { info, known } = lift(first[1])
    if (!known) return null
    const sets = [station(info.name, info.group, Number(first[3]), toKg(Number(first[2])))]
    for (const b of bits.slice(1)) {
      const m = b.match(PAIR)
      if (!m) return null
      sets.push(station(info.name, info.group, Number(m[2]), toKg(Number(m[1]))))
    }
    return merge(sets)
  }

  // squat 100 for 5, 5, 4
  const forReps = head.match(/^(.*?)\s+(\d{2,3}(?:\.\d+)?)\s*(kg|kgs|lb|lbs)?\s+for\s+(\d{1,2})$/i)
  if (forReps) {
    const { info, known } = lift(forReps[1])
    if (!known) return null
    const kg = toKg(Number(forReps[2]), unitOfWord(forReps[3]))
    const sets = [station(info.name, info.group, Number(forReps[4]), kg)]
    for (const b of bits.slice(1)) {
      if (!/^\d{1,2}$/.test(b)) return null
      sets.push(station(info.name, info.group, Number(b), kg))
    }
    return merge(sets)
  }

  // ohp 3x8 @40, last set only 6
  if (bits.length === 2) {
    const last = bits[1].match(/^last (?:set|one)(?: only| was)?\s+(\d{1,2})(?:\s*reps?)?$/i)
    const base = readLift(head, () => null)
    if (last && base && base.sets >= 2 && base.group !== null) {
      return [{ ...base, source, sets: base.sets - 1 }, { ...base, source, sets: 1, reps: Number(last[1]) }]
    }
  }
  return null
}

export function readParts(text: string, lastWeight: LastWeight = () => null, learned: Learned = {}): Part[] {
  const out: Part[] = []
  for (const piece of pieces(text)) {
    const source = piece.trim()
    if (!source) continue
    const joined = source.includes(',')
    const { workout, note } = splitNote(source)
    const read: Read[] = []
    if (workout && joined) {
      const sets = readPerSet(workout)
      if (sets) read.push(...sets.map((station) => ({ kind: 'lift' as const, station })))
    }
    if (workout && !joined) {
      const station = readLift(workout, lastWeight)
      if (station) read.push({ kind: 'lift', station: { ...station, source } })
      else {
        const block = readClass(workout, learned)
        if (block) read.push({ kind: 'class', block: { ...block, source } })
      }
    }
    const unknownLift = read.some((r) => r.kind === 'lift' && r.station.group === null)
    // A part that is only words with no number in it is not a workout the model could read either.
    const readable = /\d|\b(?:one|two|three|four|five|six|seven|eight|nine|ten|twelve|fifteen|twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety|hundred)\b/i.test(workout)
    out.push({ source, workout, note, read, unread: readable && (read.length === 0 || unknownLift) })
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
/**
 * Every line a session touches, in the order they appear: Strength when it has lifts, then the line of each
 * activity. A lift is always drawn on the Strength line and an activity on its own, whatever else is in the session.
 */
export function linesOf(stations: Station[], classes: ClassBlock[] = []): Line[] {
  const out: Line[] = stations.length ? ['strength'] : []
  for (const c of classes) if (!out.includes(c.line)) out.push(c.line)
  return out
}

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
