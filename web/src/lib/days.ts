import { dayKey } from './week'

// Days said in words. A line can cover several days ("rested Monday and Tuesday, Saturday bench 4x8 @60, Sunday 5k
// in 28 min"): it is split here, in code, into each day's words and the days that were rest, so each day is read and
// saved on its own. A weekday always means the most recent one, never a day still to come. The same as
// android/.../core/Days.kt.

const WEEKDAY: Record<string, number> = {
  sun: 0, sunday: 0, mon: 1, monday: 1, tue: 2, tues: 2, tuesday: 2, wed: 3, weds: 3, wednesday: 3,
  thu: 4, thur: 4, thurs: 4, thursday: 4, fri: 5, friday: 5, sat: 6, saturday: 6,
}
const WEEKDAY_WORDS = Object.keys(WEEKDAY).sort((a, b) => b.length - a.length).join('|')

/** A day named in words, with an optional "last", "this" or "on" in front of it. */
const DAY = new RegExp(
  `\\b(?:(?:on|last|this)\\s+)?(day before yesterday|yesterday|today|tonight|this morning|this evening|${WEEKDAY_WORDS})\\b`,
  'gi',
)

/** A rest day: a break, a day off, nothing done. Only when the words around it hold no number. */
const REST = /\b(?:rest(?:ed|ing)?|took (?:a|the) (?:break|day off)|a break|day off|off day|no (?:workout|training|gym)|skipped|did ?n[o']t (?:train|work ?out|go))\b/i

/** Words that only say a workout happened, with nothing to count in them. */
const FILLER = /\b(?:i|we|did|worked out|work out|trained|training|went to the gym|went|gym|but|and|then|also|on|at|the)\b/gi

export interface DayPart {
  /** The day, as YYYY-MM-DD. */
  day: string
  /** That day's words, to be read like any line. */
  text: string
}

export interface DaySplit {
  /** Whether the line named any day at all. */
  named: boolean
  /** Each day's words, oldest day first. */
  parts: DayPart[]
  /** Days said to be rest, oldest first. */
  rests: string[]
  /** Days named with nothing to count said about them. */
  empty: string[]
}

/** The date a day word means: the most recent such day, today included; "last" skips today. Null if it is not a day. */
export function resolveDay(phrase: string, now: Date): Date | null {
  const p = phrase.trim().toLowerCase().replace(/\s+/g, ' ')
  const back = (n: number) => new Date(now.getFullYear(), now.getMonth(), now.getDate() - n)
  if (p === 'this morning' || p === 'this evening') return back(0)
  const m = /^(?:(on|last|this)\s+)?(.+)$/.exec(p)
  if (!m) return null
  const [, before, word] = m
  if (word === 'today' || word === 'tonight') return back(0)
  if (word === 'yesterday') return back(1)
  if (word === 'day before yesterday') return back(2)
  const wd = WEEKDAY[word]
  if (wd === undefined) return null
  let ago = (now.getDay() - wd + 7) % 7
  if (before === 'last' && ago === 0) ago = 7
  return back(ago)
}

const WEEKDAY_NAME = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday']

/** Days from `day` (YYYY-MM-DD) back to today; 0 for today. */
export function daysAgo(day: string, now: Date): number {
  const [y, m, d] = day.split('-').map(Number)
  const then = new Date(y, m - 1, d)
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate())
  return Math.round((today.getTime() - then.getTime()) / 864e5)
}

/**
 * A day put back into words that `splitDays` reads as the same day: "today", "yesterday", a weekday within the
 * last week, "last" and a weekday the week before.
 */
export function phraseFor(day: string, now: Date): string {
  const ago = daysAgo(day, now)
  const [y, m, d] = day.split('-').map(Number)
  const name = WEEKDAY_NAME[new Date(y, m - 1, d).getDay()]
  if (ago <= 0) return 'today'
  if (ago === 1) return 'yesterday'
  return ago < 7 ? name : `last ${name}`
}

const tidy = (s: string) =>
  s
    .replace(/\s+/g, ' ')
    .replace(/^[\s:,;\-–—]+|[\s:,;\-–—]+$/g, '')
    .replace(/^(?:and|then|but|also)\s+/i, '')
    .trim()

/** Splits a line into each day's words and the rest days. A line that names no day is all today. */
export function splitDays(text: string, now: Date): DaySplit {
  const today = dayKey(now)
  // A point between digits is a decimal ("@62.5"), not the end of a clause.
  const clauses = text.split(/[,;]|\.(?!\d)|\bthen\b|\bbut\b/i).map((c) => c.trim()).filter(Boolean)
  const parts: DayPart[] = []
  const rests = new Set<string>()
  const empty = new Set<string>()
  let current = today
  let named = false
  for (const clause of clauses) {
    const days: string[] = []
    for (const m of clause.matchAll(DAY)) {
      const d = resolveDay(m[0], now)
      if (d && !days.includes(dayKey(d))) days.push(dayKey(d))
    }
    if (days.length) named = true
    const words = tidy(clause.replace(DAY, ' '))
    const hasNumber = /\d/.test(words)
    if (REST.test(clause) && !hasNumber) {
      for (const d of days.length ? days : [current]) rests.add(d)
      if (days.length) current = days[days.length - 1]
      continue
    }
    const targets = days.length ? days : [current]
    if (days.length) current = days[days.length - 1]
    const content = words.replace(FILLER, ' ').replace(/[^a-z0-9@]/gi, '').length > 0
    if (!content) {
      for (const d of targets) if (days.length) empty.add(d)
      continue
    }
    const said = tidy(words.replace(/^(?:(?:i|we)\s+)?(?:did|trained|worked out)\s+/i, ''))
    for (const d of targets) {
      const last = parts[parts.length - 1]
      if (last && last.day === d) last.text = `${last.text}, ${said}`
      else parts.push({ day: d, text: said })
    }
  }
  // A day that got words after all is not empty; nor is a rest day.
  for (const p of parts) empty.delete(p.day)
  for (const r of rests) empty.delete(r)
  const byDay = (a: string, b: string) => a.localeCompare(b)
  // Parts for the same day said apart are joined; then oldest first.
  const joined: DayPart[] = []
  for (const p of parts) {
    const same = joined.find((j) => j.day === p.day)
    if (same) same.text = `${same.text}, ${p.text}`
    else joined.push({ ...p })
  }
  return {
    named,
    parts: joined.sort((a, b) => byDay(a.day, b.day)),
    rests: [...rests].sort(byDay),
    empty: [...empty].sort(byDay),
  }
}

/**
 * The words the model gets. A line about one day only is read exactly as typed: rewriting it (the day dropped, its
 * full stops made commas) left the model listing each lift twice and running out of room. A line that covers several
 * days, or names rest days, is read one day at a time: the first day's words.
 */
export function readingText(split: DaySplit | null, words: string): string {
  if (!split?.named) return words
  const oneDay = split.parts.length === 1 && split.rests.length === 0 && split.empty.length === 0
  return oneDay ? words : (split.parts[0]?.text ?? '')
}

/** The words the rules read at once and the session keeps: the first day's words, without the day itself. */
export function dayText(split: DaySplit | null, words: string): string {
  return split?.named ? (split.parts[0]?.text ?? '') : words
}
