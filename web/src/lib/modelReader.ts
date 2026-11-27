import { findClass, type Learned } from './classes'
import { findLift, isLiftName, LIFT_NAMES } from './lifts'
import type { ClassBlock, OffRail, Station } from './model'
import { scrubForCloud } from './notes'
import { readParts, type LastWeight, type Read } from './parse'
import { DEFAULTS, READING_RULES } from './settings'
import { toKg, unitOfLine, unitOfWord, weightUnit, writtenUnits, type WeightUnit } from './units'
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

/**
 * The unit of a weight the model read: the one written in the line when only one is, the model's own when the line
 * has both, else the unit in use (a small model says "kg" for a number written with no unit).
 */
function unitFor(item: ModelItem, line: string): WeightUnit {
  const w = writtenUnits(line)
  if (w.kg && w.lb) return item.unit === 'lb' || item.unit === 'kg' ? item.unit : weightUnit()
  return unitOfLine(line)
}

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
    kg = toKg(item.weight, unitFor(item, source))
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
  for (const given of items as ModelItem[]) {
    if (!given || typeof given.name !== 'string' || !given.name.trim()) continue
    // A small model leaves keys out: a number it did not give is not said (null), never undefined.
    const said: ModelItem = { ...given, sets: num(given.sets), reps: num(given.reps), seconds: num(given.seconds), weight: num(given.weight), minutes: num(given.minutes), unit: given.unit ?? null }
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

/**
 * The model's answer for a line as the app uses it: shaped by fromModel, then checked against the rules in the same
 * words (checkWithRules). `line` is the whole line as typed or said. Null when nothing is left to log.
 */
export function readModelAnswer(json: unknown, line: string, learned: Learned = {}, lastWeight: LastWeight = () => null): Read[] | null {
  const read = fromModel(json, line, learned, lastWeight)
  if (read === null) return null
  const checked = checkWithRules(read, line, intentOf(json), learned, lastWeight)
  return checked.length ? checked : null
}

const num = (v: unknown): number | null => (typeof v === 'number' && Number.isFinite(v) ? v : null)

const WORD_NUMBERS: Record<string, number> = {
  one: 1, two: 2, three: 3, four: 4, five: 5, six: 6, seven: 7, eight: 8, nine: 9, ten: 10, eleven: 11, twelve: 12,
  fifteen: 15, twenty: 20, thirty: 30, forty: 40, fifty: 50, sixty: 60, seventy: 70, eighty: 80, ninety: 90, hundred: 100,
}

/** Every number written in the line, in digits or as a word. */
function numbersIn(text: string): Set<number> {
  const out = new Set<number>()
  for (const m of text.matchAll(/\d+(?:\.\d+)?/g)) out.add(Number(m[0]))
  for (const w of text.toLowerCase().match(/[a-z]+/g) ?? []) if (w in WORD_NUMBERS) out.add(WORD_NUMBERS[w])
  return out
}

/** "3x10 @30", "4 x 12 at 45": sets, reps and the weight written right after them. */
function weightsAfterSets(text: string): Array<{ sets: number; reps: number; kg: number }> {
  return [...text.matchAll(/(\d{1,2})\s*(?:x|×|\*|by)\s*(\d{1,3})\s*(?:@|at)\s*(\d{1,3}(?:\.\d+)?)\s*(kg|kgs|kilos|lb|lbs|pounds)?\b/gi)].map((m) => {
    const lb = /^(?:lb|lbs|pounds)$/i.test(m[4] ?? '')
    return { sets: Number(m[1]), reps: Number(m[2]), kg: toKg(Number(m[3]), lb ? 'lb' : unitOfWord(m[4])) }
  })
}

const knownWeight = (s: Station) => s.kg !== null && !s.guess.includes('kg')

/**
 * Checks the model's reading against what the rules read in the same words, because a small model slips on exactly
 * what the rules are sure of: "1 hr" as 1 minute, a weight after "@" left out, "5 by 5" as one set, a lift made up
 * from "felt great today". Kept in step with checkWithRules in android/.../core/ModelReader.kt.
 * - What a small model made up is dropped (see madeUp below).
 * - A line the model calls a note or a question, where the rules find nothing either, logs nothing (things off the
 *   rails stay).
 * - When the rules read every part of the line, each with a lift or activity they know, their reading is used.
 * - Otherwise, when both found as many lifts (or activities), they are paired in order and the rules' sets, reps,
 *   weight and minutes are used where the rules have them; a weight written after the sets ("3x10 @30") fills one
 *   the model left out; "N hr" read as N minutes is put right.
 */
export function checkWithRules(read: Read[], text: string, intent: Intent | null, learned: Learned = {}, lastWeight: LastWeight = () => null): Read[] {
  const numbers = numbersIn(text)
  const typed = text.toLowerCase().match(/[a-z]{3,}/g) ?? []
  // A name shares a word with the line: the same word, or the same first four letters ("Beer" and "beers").
  const shares = (name: string) =>
    (name.toLowerCase().match(/[a-z]{3,}/g) ?? []).some((w) => typed.some((t) => t === w || (w.length >= 4 && t.length >= 4 && t.slice(0, 4) === w.slice(0, 4))))
  // A small model fills a line with no workout in it from its own instructions ("Beer, Another, Another one", "Run
  // 60 min" from "left knee a bit sore"). Made up, and dropped: something not training whose name is not in the line;
  // a lift the app does not know with no word of the line in its name or a number that is not in it; and on a line
  // with no number at all, a lift or activity with a number, or with no word of the line in its name.
  const noNumbers = numbers.size === 0
  // A weight is in the line when its number is, or when it is a number of pounds in the line turned into kilograms.
  const weightIn = (kg: number) => [...numbers].some((n) => Math.abs(n - kg) < 0.05 || Math.abs(toKg(n, 'lb') - kg) < 0.05)
  const madeUp = (r: Read) => {
    if (r.kind === 'other') return !shares(r.item.name)
    if (r.kind === 'class') return noNumbers && (r.block.minutes > 0 || !shares(r.block.name))
    const s = r.station
    if (noNumbers && (s.sets > 0 || s.reps !== null || knownWeight(s) || !shares(s.name))) return true
    return !findLift(s.name).known && (!shares(s.name) || ([s.sets > 1 ? s.sets : null, s.reps].some((n) => n !== null && !numbers.has(n)) || (knownWeight(s) && !weightIn(s.kg!))))
  }
  const own = read.filter((r) => !madeUp(r))
  const others = own.filter((r) => r.kind === 'other')
  const parts = readParts(text, lastWeight, learned)
  const rules = parts.flatMap((p) => p.read)
  const loggable = intent !== 'note' && intent !== 'question'
  if (!loggable && rules.length === 0) return others
  const sure = (r: Read) => (r.kind === 'lift' ? r.station.group !== null : r.kind === 'class' ? !r.block.unsure && r.block.minutes > 0 : false)
  const clean = loggable && rules.length > 0 && parts.every((p) => !p.workout.trim() || (p.read.length > 0 && !p.unread && p.read.every(sure)))
  if (clean) return [...rules, ...others]

  const ruleLifts = rules.flatMap((r) => (r.kind === 'lift' ? [r.station] : []))
  const ruleClasses = rules.flatMap((r) => (r.kind === 'class' ? [r.block] : []))
  const lifts = own.filter((r) => r.kind === 'lift').length
  const classes = own.filter((r) => r.kind === 'class').length
  // Each weight written after its sets is used once, in order; one the model already gave is taken first.
  const written = weightsAfterSets(text)
  for (const r of own) {
    if (r.kind !== 'lift' || !knownWeight(r.station)) continue
    const i = written.findIndex((x) => x.sets === r.station.sets && x.reps === r.station.reps && Math.abs(x.kg - r.station.kg!) < 0.05)
    if (i >= 0) written.splice(i, 1)
  }
  let li = 0
  let ci = 0
  return own.map((r): Read => {
    if (r.kind === 'lift') {
      let s = r.station
      const rule = lifts === ruleLifts.length ? ruleLifts[li] : undefined
      li++
      if (rule) {
        s = { ...s, sets: rule.sets > 0 ? rule.sets : s.sets, reps: rule.reps ?? s.reps, seconds: rule.seconds ?? s.seconds }
        if (knownWeight(rule)) s = { ...s, kg: rule.kg, guess: s.guess.filter((g) => g !== 'kg') }
      }
      if (!knownWeight(s)) {
        const i = written.findIndex((x) => x.sets === s.sets && x.reps === s.reps)
        if (i >= 0) {
          s = { ...s, kg: written[i].kg, guess: s.guess.filter((g) => g !== 'kg') }
          written.splice(i, 1)
        }
      }
      return { kind: 'lift', station: s }
    }
    if (r.kind === 'class') {
      let b = r.block
      const rule = classes === ruleClasses.length ? ruleClasses[ci] : undefined
      ci++
      if (rule && rule.minutes > 0) b = b.unsure && !rule.unsure ? { ...rule, source: b.source } : { ...b, minutes: rule.minutes }
      else if (b.minutes > 0 && b.minutes < 10 && new RegExp(`\\b${b.minutes}\\s*(?:hours?|hrs?|h)\\b`, 'i').test(text)) b = { ...b, minutes: b.minutes * 60 }
      return { kind: 'class', block: b }
    }
    return r
  })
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
