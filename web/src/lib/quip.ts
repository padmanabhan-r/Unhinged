import type { ClassBlock, OffRail, Session, Station } from './model'

// The app's one line about a day that went off the rails ("Three beers, ten push-ups. The beers are winning."). A
// model writes it from facts made here in code, never from the words as typed; when no model can answer, a line
// written here is used. It jokes about the ratio, never about the person or their body, and says nothing at all
// about anything touchy. The same as android/.../core/Quip.kt.

const lower = (s: string) => s.toLowerCase()
const cap = (s: string) => s.charAt(0).toUpperCase() + s.slice(1)
/** The usual English plural of a word; a word already ending in a single s is taken as plural already ("beers"). */
const pluralWord = (w: string) =>
  /ss$/i.test(w) || /(?:sh|ch|x|z)$/i.test(w) ? `${w}es` : /[^aeiou]y$/i.test(w) ? `${w.slice(0, -1)}ies` : /s$/i.test(w) ? w : `${w}s`
/** A name made plural: "glass of wine" becomes "glasses of wine". */
const plural = (s: string) => {
  const m = /^(\S+)( of .+)$/i.exec(s)
  return m ? pluralWord(m[1]) + m[2] : pluralWord(s)
}
/** An activity said as the doing of it: "20 minutes of running", not "of run". */
const DOING: Record<string, string> = {
  run: 'running', swim: 'swimming', walk: 'walking', ride: 'riding', row: 'rowing', hike: 'hiking', jog: 'jogging',
  cycle: 'cycling', spin: 'spinning', climb: 'climbing', skate: 'skating', ski: 'skiing', dance: 'dancing', box: 'boxing', stretch: 'stretching',
}
const one = (n: number) => String(Math.round(n * 10) / 10)

/** Words that mean the day was not a joke: illness, injury, grief, medicine, diets, the body's weight. */
const TOUCHY =
  /\b(?:hospitals?|funerals?|sick|ill|illness|flu|fever|covid|migraines?|headaches?|diet\w*|weight|weigh|pain\w*|injur\w*|medicine|medication|meds|\w*therap\w*|physio|rehab|doctors?|surgery|chemo|cancer|died|death|dead|passed away|grief|grieving|memorial|depress\w*|anxiety|calories?|pregnan\w*|miscarriage|icu|a&e|clinic|hospice|ambulance|vet|stitches|fractur\w*|ibuprofen|paracetamol|antibiotics?|insulin)\b/i

/** Whether the line should not be written at all. */
export const touchy = (text: string): boolean => TOUCHY.test(text)

const railText = (r: OffRail) => (r.count !== null ? `${r.name} ×${r.count}` : r.name)

function trainedText(stations: Station[], classes: ClassBlock[]): string {
  const parts = [
    ...stations.map((s) => (s.sets === 0 ? s.name : s.reps !== null ? `${s.name} ${s.sets * s.reps} reps` : s.seconds !== null ? `${s.name} ${s.sets * s.seconds} s` : `${s.name} ${s.sets} sets`)),
    ...classes.map((c) => (c.minutes === 0 ? c.name : `${c.name} ${c.minutes} min`)),
  ]
  return parts.length ? parts.join(', ') : 'nothing'
}

/** What the model is told: each thing, what was trained, and one ratio worked out here. */
export function quipFacts(stations: Station[], classes: ClassBlock[], rails: OffRail[]): string {
  const reps = stations.reduce((n, s) => n + (s.reps !== null ? s.sets * s.reps : 0), 0)
  const counted = rails.filter((r) => r.count !== null)
  const ratio = counted.length === 1 && reps > 0 ? ` That is ${one(reps / counted[0].count!)} reps per ${lower(counted[0].name)}.` : ''
  return `Off the rails: ${rails.map(railText).join(', ')}. Trained: ${trainedText(stations, classes)}.${ratio}`
}

const railWords = (r: OffRail) => (r.count !== null && r.count > 1 ? `${r.count} ${plural(lower(r.name))}` : lower(r.name))
const list = (xs: string[]) => (xs.length > 1 ? `${xs.slice(0, -1).join(', ')} and ${xs[xs.length - 1]}` : xs[0] ?? '')

function trainedWords(stations: Station[], classes: ClassBlock[]): string | null {
  const reps = stations.reduce((n, s) => n + (s.reps !== null ? s.sets * s.reps : 0), 0)
  const secs = stations.reduce((n, s) => n + (s.reps === null ? s.sets * (s.seconds ?? 0) : 0), 0)
  const mins = classes.reduce((n, c) => n + c.minutes, 0)
  const parts = [
    reps ? `${reps} reps` : '',
    secs ? `${secs} seconds of holding still` : '',
    mins ? (classes.length === 1 ? `${mins} minutes of ${DOING[lower(classes[0].name)] ?? lower(classes[0].name)}` : `${mins} minutes moving`) : '',
  ].filter(Boolean)
  if (parts.length) return list(parts)
  // Training done with no amount said: named, so it still counts against the rest.
  const named = [...stations.map((s) => plural(lower(s.name))), ...classes.map((c) => lower(c.name))]
  return named.length ? `some ${list(named)}` : null
}

const seedOf = (seed: string) => [...seed].reduce((h, ch) => (h * 31 + ch.charCodeAt(0)) >>> 0, 7)

/** A line written in code, for when no model can answer: the same line for the same session. */
export function fallbackQuip(stations: Station[], classes: ClassBlock[], rails: OffRail[], seed: string): string {
  const items = list(rails.map(railWords))
  const first = rails[0]
  const many = first && first.count !== null && first.count > 1
  const thing = first ? (many ? plural(lower(first.name)) : lower(first.name)) : 'rest'
  const trained = trainedWords(stations, classes)
  const lines = trained
    ? [
        `${cap(items)}, ${trained}. The ${thing} ${many ? 'are' : 'is'} winning.`,
        `${cap(trained)} and ${items}. Balance, of a kind.`,
        `${cap(items)} against ${trained}. Bold strategy.`,
      ]
    : [`${cap(items)} logged. No training to report. The rails are officially off.`, `${cap(items)}. A rest day with extra steps.`]
  return lines[seedOf(seed) % lines.length]
}

const numbers = (s: string) => s.match(/\d+(?:\.\d+)?/g) ?? []

/**
 * The model's line, tidied: no quotes or emoji, two sentences at most. Null when too long, empty or touchy, or when it
 * brings in a number the facts do not have (a small model sometimes invents "50 kg" or "10 hours of naps").
 */
export function tidyQuip(text: string, facts?: string): string | null {
  const t = text
    .replace(/\p{Extended_Pictographic}/gu, '')
    .replace(/^[\s"'“”‘’`*]+|[\s"'“”‘’`*]+$/g, '')
    .replace(/\s+/g, ' ')
    .trim()
  const kept = t.split(/(?<=[.!?])\s+/).slice(0, 2).join(' ').trim()
  if (!kept || kept.length > 160 || touchy(kept)) return null
  if (facts !== undefined) {
    // A number from the facts, or a ratio from them rounded or cut to a whole number ("13.3 reps per beer" said as 13).
    const known = new Set(numbers(facts))
    for (const n of numbers(facts)) {
      const x = Number(n)
      if (!Number.isInteger(x)) [Math.round(x), Math.floor(x)].forEach((w) => known.add(String(w)))
    }
    if (numbers(kept).some((n) => !known.has(n))) return null
  }
  return kept
}

/** The prompt for the line: the rules, then the facts. */
export function quipPrompt(facts: string): string {
  return (
    'You are Unhinged, a workout tracker with a dry, deadpan sense of humour. React to this day in one or two short sentences, 15 words at most, in plain words, using the numbers given. ' +
    'Be funny about the ratio of training to the rest, never about the person, their body or their weight. No health numbers, no advice, no emojis. ' +
    'For example, for "Off the rails: Pizza ×2. Trained: Running 30 min." you might say: Thirty minutes of running, two pizzas. The pizzas won on points.\n' +
    facts
  )
}

/**
 * The line shown the moment a day is saved: the one written in code, until a model's arrives. Null when nothing went
 * off the rails, or when the words or any thing are touchy: then there is no line at all.
 */
export function firstQuip(stations: Station[], classes: ClassBlock[], rails: OffRail[], words: string, seed: string, bodyNote = false): string | null {
  // A note about the body saved with it (a sore knee) means no joke next to it.
  if (!rails.length || bodyNote || touchy(words) || rails.some((r) => touchy(r.name))) return null
  return fallbackQuip(stations, classes, rails, seed)
}

/**
 * A model's line that arrives after the session was saved: it lands on the session as it is now, so a change made
 * meanwhile is kept. Null when the session is gone or its line is no longer the one written in code at the save.
 */
export function lateQuip(current: Session | undefined, codeLine: string, text: string): Session | null {
  if (!current || current.quip !== codeLine) return null
  return { ...current, quip: text }
}

/**
 * The line of a session that was changed: the line it had while the same things are off the rails and the day is not
 * touchy; otherwise the line written in code afresh, or none.
 */
export function revisedQuip(was: Session, stations: Station[], classes: ClassBlock[], rails: OffRail[], words: string, bodyNote: boolean): string | null {
  const same = JSON.stringify(was.offRails ?? []) === JSON.stringify(rails)
  if (same && was.quip && !bodyNote && !touchy(words)) return was.quip
  return firstQuip(stations, classes, rails, words, was.id, bodyNote)
}
