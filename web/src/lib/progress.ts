import { fmtMinutes, GROUP_NAME, GROUPS, LINE_NAME, LINES } from './format'
import { daysSince, weekRange, weekTotals, type Week } from './insights'
import { MUSCLES, type Line } from './lifts'
import type { Session } from './model'
import { dayKey, weekStart } from './week'

// How the person is doing, worked out in code from saved sessions. A model may phrase it (see SUMMARY_RULES),
// but every number and every flag here is counted, never written by a model. The same rules are in
// android/.../core/Progress.kt; the thresholds are in docs/specs/2026-11-23-home-plan-settings.md.

export interface WeekSum {
  activeDays: number
  sets: number
  /** All minutes logged as time, on every line. */
  minutes: number
}

/** Something that looks off. An observation, never advice. */
export interface Attention {
  kind: 'much' | 'rest' | 'lopsided' | 'oneLine' | 'neglected'
  line: Line
  text: string
}

export interface Progress {
  /** Nothing has been logged at all. */
  empty: boolean
  /** Which day of the week today is: 1 is Monday, 7 is Sunday. */
  dayOfWeek: number
  week: WeekSum
  lastWeek: WeekSum
  /** The average week before this one, from at most four full weeks since the first session; null with fewer than two. */
  usual: { sets: number; minutes: number } | null
  /** At most four, most pressing first. */
  attention: Attention[]
}

const sum = (w: Week): WeekSum => ({ activeDays: w.activeDays, sets: w.sets, minutes: LINES.reduce((a, l) => a + w.minutes[l], 0) })

const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`

/** The lines active on each local day from `days` days ago up to today. */
function linesByDay(sessions: Session[], now: Date, days: number): Map<string, Set<Line>> {
  const from = new Date(now.getFullYear(), now.getMonth(), now.getDate() - (days - 1)).getTime()
  const to = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1).getTime()
  const out = new Map<string, Set<Line>>()
  for (const s of sessions) {
    const t = new Date(s.at).getTime()
    if (t < from || t >= to || (!s.stations.length && !s.classes.length)) continue
    const key = dayKey(new Date(s.at))
    const lines = out.get(key) ?? new Set<Line>()
    if (s.stations.length) lines.add('strength')
    for (const c of s.classes) lines.add(c.line)
    out.set(key, lines)
  }
  return out
}

/** The line on most of these days; ties go to the earlier line in LINES. */
function mostDays(days: Map<string, Set<Line>>): Line {
  let best: Line = 'strength'
  let bestN = -1
  for (const l of LINES) {
    const n = [...days.values()].filter((d) => d.has(l)).length
    if (n > bestN) {
      best = l
      bestN = n
    }
  }
  return best
}

export function progress(sessions: Session[], now: Date): Progress {
  const thisWeek = weekRange(now, 0)
  const prev = weekRange(now, -1)
  const totals = weekTotals(sessions, thisWeek.start, thisWeek.end)
  const week = sum(totals)
  const lastWeek = sum(weekTotals(sessions, prev.start, prev.end))

  // The usual week: up to four full weeks before this one, from the week of the first session on.
  const first = sessions.reduce<string | null>((a, s) => (a === null || s.at < a ? s.at : a), null)
  const firstWeek = first ? weekStart(new Date(first)).getTime() : Infinity
  const before: WeekSum[] = []
  for (let k = 1; k <= 4; k++) {
    const r = weekRange(now, -k)
    if (r.start.getTime() >= firstWeek) before.push(sum(weekTotals(sessions, r.start, r.end)))
  }
  const usual =
    before.length >= 2
      ? { sets: before.reduce((a, w) => a + w.sets, 0) / before.length, minutes: before.reduce((a, w) => a + w.minutes, 0) / before.length }
      : null

  const attention: Attention[] = []
  if (usual && usual.sets >= 10 && week.sets > 1.5 * usual.sets) {
    attention.push({ kind: 'much', line: 'strength', text: `${week.sets} sets so far this week, against about ${Math.round(usual.sets)} in a usual week` })
  }
  if (usual && usual.minutes >= 60 && week.minutes > 1.5 * usual.minutes) {
    const line = LINES.reduce((a, l) => (totals.minutes[l] > totals.minutes[a] ? l : a), LINES[0])
    attention.push({
      kind: 'much',
      line,
      text: `${fmtMinutes(week.minutes)} so far this week, against about ${fmtMinutes(Math.round(usual.minutes / 5) * 5)} in a usual week`,
    })
  }
  const week7 = linesByDay(sessions, now, 7)
  if (week7.size === 7) {
    attention.push({ kind: 'rest', line: mostDays(week7), text: 'Something logged on each of the last 7 days, with no rest day' })
  }
  const push = totals.groups.push
  const pull = totals.groups.pull
  if (Math.max(push, pull) >= 8 && Math.max(push, pull) >= 2 * Math.min(push, pull)) {
    attention.push({ kind: 'lopsided', line: 'strength', text: `Push ${push} sets, pull ${pull} this week: lopsided` })
  }
  const fortnight = linesByDay(sessions, now, 14)
  const linesSeen = new Set([...fortnight.values()].flatMap((d) => [...d]))
  if (fortnight.size >= 4 && linesSeen.size === 1) {
    const only = [...linesSeen][0]
    attention.push({ kind: 'oneLine', line: only, text: `Only ${LINE_NAME[only]} in the last two weeks` })
  }
  const since = daysSince(sessions, now)
  if (since.lines.strength !== null && since.lines.strength <= 7) {
    const strengthDays = [...fortnight.values()].filter((d) => d.has('strength')).length
    for (const g of GROUPS) {
      const trained = MUSCLES[g].map((m) => since.muscles[m]).filter((d): d is number => d !== null)
      const last = trained.length ? Math.min(...trained) : null
      if (last !== null && last > 7) {
        attention.push({ kind: 'neglected', line: 'strength', text: `${GROUP_NAME[g]}: last trained ${last} days ago` })
      } else if (last === null && strengthDays >= 3) {
        attention.push({ kind: 'neglected', line: 'strength', text: `${GROUP_NAME[g]}: none logged yet` })
      }
    }
  }

  return { empty: sessions.length === 0, dayOfWeek: ((now.getDay() + 6) % 7) + 1, week, lastWeek, usual, attention: attention.slice(0, 4) }
}

/** The sentence written by code: shown at once, and whenever no model can phrase it. Null when nothing is logged. */
export function progressLine(p: Progress): string | null {
  if (p.empty) return null
  if (p.week.activeDays === 0) {
    return 'Nothing logged yet this week.' + (p.lastWeek.activeDays > 0 ? ` Last week: ${plural(p.lastWeek.activeDays, 'active day')}.` : '')
  }
  const compare = p.lastWeek.activeDays > 0 ? `, against ${p.lastWeek.activeDays} last week` : ''
  const after = p.attention.length ? ` ${p.attention[0].text}.` : ' Nothing looks off.'
  return `${plural(p.week.activeDays, 'active day')} so far this week${compare}.${after}`
}

/** The facts a model is given to phrase, in plain words. Never anything about the body. */
export function progressFacts(p: Progress): string {
  // What looks off comes first: small on-device models give most weight to the first lines they read.
  const facts = p.attention.length ? p.attention.map((a) => `Worth a look: ${a.text}`) : ['Nothing looks off']
  facts.push(
    `Today is day ${p.dayOfWeek} of 7 of the week (the week starts on Monday)`,
    `Active days so far this week: ${p.week.activeDays} (last week: ${p.lastWeek.activeDays})`,
    `Sets lifted so far this week: ${p.week.sets} (last week: ${p.lastWeek.sets})`,
    `Minutes of timed activity so far this week: ${p.week.minutes} (last week: ${p.lastWeek.minutes})`,
  )
  if (p.usual) facts.push(`A usual week: about ${Math.round(p.usual.sets)} sets and ${Math.round(p.usual.minutes)} minutes`)
  return facts.map((f) => `- ${f}`).join('\n')
}

/** How the model is asked to phrase the facts. */
export const SUMMARY_RULES =
  "You write the one-line summary at the top of a workout log. In one or two short sentences, under 35 words, say how this person's training is going, using only the facts below. Plain, warm and direct, like a training partner. Do not add numbers or facts that are not listed. No medical advice, no diagnosis, no mention of pain or injury. No greeting, no emoji, no quotation marks. Early in the week, low numbers so far are normal: do not call them a drop. When a fact starts with Worth a look, your first sentence must say what it is."

export const summaryPrompt = (facts: string) => `${SUMMARY_RULES}\n\nFacts:\n${facts}`

/** A model's sentence, tidied, or null when it is not usable. */
export function tidySummary(text: string): string | null {
  const t = text.trim().replace(/^["'“”‘’]+|["'“”‘’]+$/g, '').trim()
  return t.length >= 1 && t.length <= 300 ? t : null
}

/** A short, stable key for a set of facts, so a summary is only asked for again when they change. */
export function factsKey(facts: string): string {
  // The rules are part of the key, so a summary written under older rules is asked for again.
  const all = SUMMARY_RULES + facts
  let h = 5381
  for (let i = 0; i < all.length; i++) h = ((h << 5) + h + all.charCodeAt(i)) | 0
  return (h >>> 0).toString(36)
}
