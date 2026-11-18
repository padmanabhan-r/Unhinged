import { findLift, type Line } from './lifts'

export interface Station {
  /** The fragment of the user's words this station was read from. */
  source: string
  name: string
  line: Line
  sets: number
  reps: number
  /** Weight in kg, or null when none was typed and none is known. */
  kg: number | null
  /** What was not typed and had to be assumed. */
  guess: Array<'kg' | 'lift'>
}

export type LastWeight = (liftName: string) => number | null

const SETS_REPS = /(\d{1,2})\s*(?:x|×|\*|by)\s*(\d{1,3})/i
const WEIGHT = /(?:@\s*|\bat\s+)(\d{1,3}(?:\.\d+)?)\s*(?:kg|kgs|kilos)?|(\d{1,3}(?:\.\d+)?)\s*(?:kg|kgs|kilos)\b/i

/**
 * Reads clean gym shorthand without a model: "bench 4x8 @60, ohp 3x10 @30, laterals 3x15".
 * This is the instant path and the fallback when no model is available. Anything it has to
 * assume is listed in `guess` so the interface can flag it.
 */
export function readShorthand(text: string, lastWeight: LastWeight = () => null): Station[] {
  const out: Station[] = []
  for (const part of text.split(/[,;\n]+|\bthen\b/i)) {
    const source = part.trim()
    if (!source) continue
    const sr = source.match(SETS_REPS)
    if (!sr) continue
    const rest = source.replace(SETS_REPS, ' ')
    const w = rest.match(WEIGHT)
    const label = rest.replace(WEIGHT, ' ').replace(/[^a-zA-Z\- ]+/g, ' ').trim()
    if (!label) continue
    const { info, known } = findLift(label)
    const guess: Station['guess'] = []
    let kg: number | null = w ? Number(w[1] ?? w[2]) : null
    if (kg === null) {
      kg = lastWeight(info.name)
      if (kg !== null) guess.push('kg')
    }
    if (!known) guess.push('lift')
    out.push({ source, name: info.name, line: info.line, sets: Number(sr[1]), reps: Number(sr[2]), kg, guess })
  }
  return out
}

/** The line a session rides on: the one most of its sets belong to. */
export function sessionLine(stations: Station[]): Line {
  const count = new Map<Line, number>()
  for (const s of stations) count.set(s.line, (count.get(s.line) ?? 0) + s.sets)
  let best: Line = 'push'
  let n = -1
  for (const [line, c] of count) if (c > n) [best, n] = [line, c]
  return best
}
