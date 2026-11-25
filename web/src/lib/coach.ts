import type { ActiveNiggle } from './bodyNotes'
import { fmtWork } from './format'
import type { Plan } from './model'
import { planLines, toPlan } from './planImport'
import type { Digest } from './tomorrow'

// The coach: a conversation about the plan, in the cloud (Firebase AI Logic holds a conversation only there). Each
// answer is words, and, when the person asks for a change or agrees to one, the whole revised plan. Code checks that
// plan like an imported one and works out what changed, so the card the person applies says exactly what applying
// does. The coach sees the plan, the counts of the last four weeks, and only the limits the person shares: a part of
// the body and a side, made here in code from notes kept on the device, never the words of a note.

/** One turn of the conversation, as shown. */
export interface CoachTurn {
  role: 'user' | 'coach'
  text: string
  /** A revised plan the coach proposed, with what changed; applied or not. */
  proposal?: Proposal | null
  applied?: boolean
}

export interface Proposal {
  plan: Plan
  /** What changed, worked out in code: "Saturday Legs: Goblet squat → Leg press 3 × 15". */
  changes: string[]
}

/** A limit the coach may know: a part of the body and a side, nothing more. */
export interface Limit {
  id: string
  text: string
}

/** The JSON Schema every answer must follow. */
export const COACH_SCHEMA = {
  type: 'object',
  properties: {
    reply: { type: 'string' },
    plan: {
      type: ['object', 'null'],
      properties: {
        title: { type: 'string' },
        days: {
          type: 'array',
          items: {
            type: 'object',
            properties: {
              name: { type: 'string' },
              lifts: {
                type: 'array',
                items: {
                  type: 'object',
                  properties: { name: { type: 'string' }, sets: { type: 'integer' }, reps: { type: ['integer', 'null'] }, seconds: { type: ['integer', 'null'] } },
                  required: ['name', 'sets', 'reps', 'seconds'],
                },
              },
            },
            required: ['name', 'lifts'],
          },
        },
      },
      required: ['title', 'days'],
    },
  },
  required: ['reply', 'plan'],
} as const

const upper = (s: string) => s.charAt(0).toUpperCase() + s.slice(1)

/** Limits made from the notes kept on the device: the part of the body and the side, never the words. */
export function limitsFrom(niggles: ActiveNiggle[]): Limit[] {
  const out: Limit[] = []
  for (const n of niggles) {
    const id = `${n.side ?? ''}|${n.area.toLowerCase()}`
    if (out.some((l) => l.id === id)) continue
    out.push({ id, text: `${upper(`${n.side ? `${n.side} ` : ''}${n.area}`)}: go easy` })
  }
  return out
}

/** A lift or day name compared loosely: case, spacing and a "Superset:" in front do not make it a different lift. */
const key = (s: string) => s.trim().toLowerCase().replace(/^superset:\s*/, '').replace(/\s+/g, ' ')

/** What changed from one plan to the next, in plain words, day by day. */
export function planDiff(before: Plan | null, after: Plan): string[] {
  if (!before) return [`A new plan, ${after.title}: ${after.days.length} ${after.days.length === 1 ? 'day' : 'days'}`]
  const out: string[] = []
  for (const day of after.days) {
    const old = before.days.find((d) => key(d.name) === key(day.name))
    if (!old) {
      out.push(`${day.name}: a new day, ${day.lifts.length} ${day.lifts.length === 1 ? 'lift' : 'lifts'}`)
      continue
    }
    const gone = old.lifts.filter((l) => !day.lifts.some((n) => key(n.name) === key(l.name)))
    const added = day.lifts.filter((l) => !old.lifts.some((o) => key(o.name) === key(l.name)))
    for (let i = 0; i < Math.max(gone.length, added.length); i++) {
      if (gone[i] && added[i]) out.push(`${day.name}: ${gone[i].name} → ${added[i].name} ${fmtWork(added[i])}`)
      else if (gone[i]) out.push(`${day.name}: ${gone[i].name} removed`)
      else out.push(`${day.name}: ${added[i].name} ${fmtWork(added[i])} added`)
    }
    for (const l of day.lifts) {
      const o = old.lifts.find((x) => key(x.name) === key(l.name))
      if (o && (o.sets !== l.sets || o.reps !== l.reps || o.seconds !== l.seconds)) out.push(`${day.name}: ${l.name} ${fmtWork(o)} → ${fmtWork(l)}`)
    }
  }
  for (const d of before.days) if (!after.days.some((n) => key(n.name) === key(d.name))) out.push(`${d.name}: day removed`)
  return out
}

/** The coach's answer as shown: its words, and a proposal when it sent a plan that differs from the one in use. */
export function toCoachReply(json: unknown, current: Plan | null, now: Date, id: string): { text: string; proposal: Proposal | null } | null {
  const r = json as { reply?: unknown; plan?: unknown }
  if (!r || typeof r !== 'object' || typeof r.reply !== 'string' || !r.reply.trim()) return null
  const plan = r.plan && typeof r.plan === 'object' ? toPlan(r.plan, 'coach', now, id) : null
  const changes = plan ? planDiff(current, plan) : []
  return { text: r.reply.trim(), proposal: plan && changes.length ? { plan, changes } : null }
}

/**
 * An answer added to the conversation as it is when the answer arrives, not as it was when the question went: a card
 * applied meanwhile stays applied. If the conversation was started over meanwhile, the answer is dropped.
 */
export function addReply(now: CoachTurn[], asked: CoachTurn[], reply: CoachTurn): CoachTurn[] {
  const q = asked.length - 1
  const same = now.length === asked.length && q >= 0 && now[q].role === 'user' && now[q].text === asked[q].text
  return same ? [...now, reply] : now
}

/** The four weeks the coach is told about: counts only, as the planner gets them. */
function weeks(d: Digest): string[] {
  const ago = (n: number | null) => (n === null ? 'never' : `${n} days ago`)
  const lines = (['strength', 'cardio', 'sport', 'mobility'] as const).filter((l) => d.lines[l].since !== null)
  return [
    `Active ${d.activeDays} of the last 28 days; last session ${ago(d.daysSinceAny)}.`,
    'Lines in use: ' + (lines.map((l) => `${l}: ${d.lines[l].days} days in 4 weeks, last ${ago(d.lines[l].since)}`).join('; ') || 'none yet'),
    'Strength by part of the body: ' + (['push', 'pull', 'legs', 'core'] as const).map((g) => `${g}: ${d.groups[g].sets7} sets this week, last ${ago(d.groups[g].since)}`).join('; '),
    'Lifts done: ' + (d.lifts.slice(0, 20).map((l) => `${l.name} ${l.lastReps ?? ''} reps, ${l.since} days ago`).join('; ') || 'none'),
    'Activities done: ' + (d.activities.map((a) => `${a.name} (${a.line}) ${a.times} times`).join('; ') || 'none'),
  ]
}

export const COACH_INSTRUCTIONS =
  'You are the coach inside Unhinged, a workout tracker for people who train however the day allows: lifting, runs, sport and classes, with no fixed programme. ' +
  'Talk like a knowledgeable training partner: short, plain and specific. Answer the question first, in two to four sentences, and give the reason. ' +
  'When the person asks to change their plan, or says yes to a change you suggested, put the whole revised plan in "plan", copying every day and lift that the change is not about exactly as written, names included; otherwise "plan" is null. Never change the plan unasked. Sets and reps only, never weights. ' +
  'You never diagnose, never name a medical condition and never give medical advice. If asked about pain, an injury or a condition, say that a physio or a doctor is the one to ask, and offer to plan around a limit instead.'

/** Everything the coach is told before the conversation: the instructions, the day, the plan, the weeks and the limits. */
export function coachContext({ plan, digest, limits, now, instructions = COACH_INSTRUCTIONS }: { plan: Plan | null; digest: Digest; limits: Limit[]; now: Date; instructions?: string }): string {
  const day = now.toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long' })
  return [
    instructions,
    `Today is ${day}.`,
    plan ? `Their plan, "${plan.title}" (one line a day): ${planLines(plan).join(' | ')}` : 'No plan saved yet: offer to make one when it helps.',
    ...weeks(digest),
    limits.length ? `Limits they shared, to plan around without asking about them: ${limits.map((l) => l.text).join('; ')}. A limit means: add no sets or load to lifts that work that part of the body; when asked for more, add it elsewhere or suggest a swap that spares it` : 'No limits shared.',
  ].join('\n')
}
