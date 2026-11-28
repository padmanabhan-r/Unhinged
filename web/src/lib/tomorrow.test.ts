import { describe, expect, it } from 'vitest'
import type { Session, Suggestion } from './model'
import { readLine, sessionLine } from './parse'
import { digest, fallbackSuggestion, planPrompt, shouldPlan, toSuggestion, tomorrowOf } from './tomorrow'

const NOW = new Date(2026, 10, 20, 19)
let n = 0
const on = (daysAgo: number, words: string, extra: Partial<Session> = {}): Session => {
  const read = readLine(words)
  const stations = read.flatMap((r) => (r.kind === 'lift' ? [r.station] : []))
  const classes = read.flatMap((r) => (r.kind === 'class' ? [r.block] : []))
  return { id: String(n++), at: new Date(2026, 10, 20 - daysAgo, 18).toISOString(), words, line: sessionLine(stations, classes), stations, classes, readBy: 'rules', ...extra }
}

const history = [
  on(1, 'squat 5x5 @80, rdl 3x10 @70'),
  on(2, 'badminton 1 hr'),
  on(3, 'bench 4x8 @60, ohp 3x10 @30'),
  on(6, 'pull ups 4x8, rows 4x10 @50'),
  on(9, 'pilates 50 min'),
  on(40, 'deadlift 3x5 @120'), // too old to count
]

describe('digest', () => {
  const d = digest(history, NOW)
  it('counts the last 28 days only', () => {
    expect(d.activeDays).toBe(5)
    expect(d.daysSinceAny).toBe(1)
    expect(d.lifts.map((l) => l.name)).not.toContain('Deadlift')
  })
  it('counts each line and each part of the body', () => {
    expect(d.lines.sport).toMatchObject({ days: 1, since: 2, minutes: 60 })
    expect(d.lines.mobility).toMatchObject({ days: 1, since: 9 })
    expect(d.groups.pull).toMatchObject({ sets7: 8, sets28: 8, since: 6 })
    expect(d.groups.legs.since).toBe(1)
  })
  it('keeps the most recent weight and reps of each lift', () => {
    expect(d.lifts.find((l) => l.name === 'Barbell row')).toMatchObject({ lastKg: 50, lastReps: 10, since: 6 })
  })
  it('sends counts only: no words as typed, no dates, nothing about the body', () => {
    const withNote = digest([...history, on(0, 'bench 4x8 @60 felt heavy, shoulder twingy')], NOW)
    const p = planPrompt(withNote)
    expect(p).not.toMatch(/twingy|heavy|felt|2026/)
    expect(p).toContain('pull: 8 sets this week')
    // No core work logged: core is left out, not offered as "rested longest".
    expect(p).not.toMatch(/core:/)
  })
})

describe('toSuggestion', () => {
  it('matches names to the app\'s lifts and takes each weight from history, not from the model', () => {
    const s = toSuggestion(
      { line: 'strength', why: 'Back has rested six days.', lifts: [{ name: 'rows', sets: 4, reps: 10, seconds: null, kg: 999 }, { name: 'pull ups', sets: 3, reps: 8, seconds: null }], activities: [] },
      history, tomorrowOf(NOW), 'cloud', NOW,
    )!
    expect(s).toMatchObject({ forDay: '2026-11-21', servedBy: 'cloud', line: 'strength', why: 'Back has rested six days.' })
    expect(s.lifts).toEqual([
      { name: 'Barbell row', group: 'pull', sets: 4, reps: 10, seconds: null, kg: 50 },
      { name: 'Pull-ups', group: 'pull', sets: 3, reps: 8, seconds: null, kg: null },
    ])
  })
  it('keeps an activity the person does, and drops what does not fit', () => {
    const s = toSuggestion({ line: 'sport', why: 'x', lifts: [{ name: 'Squat', sets: 40, reps: 5, seconds: null }], activities: [{ name: 'badminton', minutes: 60 }, { name: 'pilates', minutes: 9000 }] }, history, tomorrowOf(NOW), 'cloud', NOW)!
    expect(s.lifts).toEqual([])
    expect(s.activities).toEqual([{ name: 'Badminton', minutes: 60, line: 'sport' }])
    expect(toSuggestion({ lifts: [], activities: [] }, history, tomorrowOf(NOW), 'cloud', NOW)).toBeNull()
    expect(toSuggestion('nonsense', history, tomorrowOf(NOW), 'cloud', NOW)).toBeNull()
  })
  it('drops a lift the person has never logged, unless their plan has it', () => {
    const answer = { line: 'strength', why: 'x', lifts: [{ name: 'plank', sets: 3, reps: null, seconds: 45 }, { name: 'rows', sets: 4, reps: 10, seconds: null }], activities: [] }
    expect(toSuggestion(answer, history, tomorrowOf(NOW), 'cloud', NOW)!.lifts.map((l) => l.name)).toEqual(['Barbell row'])
    const plan = { id: 'p', at: NOW.toISOString(), title: 'Mine', from: 'typed' as const, days: [{ name: 'Day 1', lifts: [{ name: 'Plank', group: 'core' as const, sets: 3, reps: null, seconds: 45, kg: null }] }] }
    expect(toSuggestion(answer, history, tomorrowOf(NOW), 'cloud', NOW, plan)!.lifts.map((l) => l.name)).toEqual(['Plank', 'Barbell row'])
    expect(toSuggestion({ ...answer, lifts: [answer.lifts[0]] }, history, tomorrowOf(NOW), 'cloud', NOW)).toBeNull()
  })
})

describe('shouldPlan after something new is logged', () => {
  const at = (h: number, m = 0) => new Date(2026, 10, 28, h, m).toISOString()
  const evening = new Date(2026, 10, 28, 19, 30)
  const sess = (id: string, when: string, changedAt?: string): Session =>
    ({ id, at: when, words: 'walk 15 min', line: 'cardio', stations: [], classes: [], readBy: 'rules', sample: false, changedAt }) as unknown as Session
  const sug = (when: string, servedBy: Suggestion['servedBy']): Suggestion =>
    ({ id: 'sg', forDay: '2026-11-29', at: when, servedBy, line: 'cardio', lifts: [], why: '' }) as unknown as Suggestion

  it('writes again when a session was saved after the plan the app wrote', () => {
    expect(shouldPlan([sug(at(18, 49), 'cloud')], [sess('a', at(19, 3))], evening)).toBe(true)
  })
  it('keeps the plan when nothing was logged after it', () => {
    expect(shouldPlan([sug(at(18, 49), 'cloud')], [sess('a', at(9, 0))], evening)).toBe(false)
  })
  it('counts a later change to an earlier session', () => {
    expect(shouldPlan([sug(at(18, 49), 'on-device')], [sess('a', at(9, 0), at(19, 10))], evening)).toBe(true)
  })
  it('never replaces a session the person set', () => {
    expect(shouldPlan([sug(at(18, 49), 'you')], [sess('a', at(19, 3))], evening)).toBe(false)
  })
})

describe('shouldPlan', () => {
  it('plans once from 5 pm when there is something to go on', () => {
    expect(shouldPlan([], history, NOW)).toBe(true)
    expect(shouldPlan([], history, new Date(2026, 10, 20, 9))).toBe(false)
    expect(shouldPlan([], [], NOW)).toBe(false)
    const done = toSuggestion({ line: 'strength', why: 'x', lifts: [{ name: 'rows', sets: 4, reps: 10, seconds: null }], activities: [] }, history, tomorrowOf(NOW), 'cloud', NOW)!
    expect(shouldPlan([done], history, NOW)).toBe(false)
  })
})

describe('the planner is told the reason names no day', () => {
  it('says the session is for tomorrow and asks for a reason without today, yesterday or tomorrow', () => {
    const p = planPrompt(digest([], new Date(2026, 10, 20, 18)))
    expect(p).toContain('The session is for tomorrow')
    expect(p).toContain('without the words today, yesterday or tomorrow')
  })
})

// Seen on the live site: after one kettlebell-and-run session the planner offered "Football, 60 min", and then
// "Team sport match" under a Cardio heading. It suggests only what the person does, and code checks it.
describe('the planner suggests only what the person does', () => {
  it('lists only the lines the person uses, and says a line with nothing logged is not rested', () => {
    const p = planPrompt(digest(history, NOW))
    const lines = p.split('\n').find((l) => l.startsWith('Lines: '))!
    expect(lines).toContain('strength:')
    expect(lines).toContain('sport:')
    expect(lines).not.toContain('cardio')
    expect(p).toContain('Suggest only lifts and activities from the lists above')
  })
  it('drops an activity the person has never logged', () => {
    const never = { line: 'cardio', why: 'Something new.', lifts: [], activities: [{ name: 'Team sport match', minutes: 60 }, { name: 'football', minutes: 60 }] }
    expect(toSuggestion(never, history, tomorrowOf(NOW), 'cloud', NOW)).toBeNull()
  })
  it('takes the line from what is suggested, not from the model', () => {
    const s = toSuggestion({ line: 'cardio', why: 'x', lifts: [], activities: [{ name: 'badminton', minutes: 60 }] }, history, tomorrowOf(NOW), 'cloud', NOW)!
    expect(s.line).toBe('sport')
  })
})

describe('a session written from the person\'s own log when the cloud cannot', () => {
  it('picks the line that has rested longest among the ones they use, with their own activity and minutes', () => {
    const s = fallbackSuggestion(history, tomorrowOf(NOW), NOW)!
    expect(s).toMatchObject({ forDay: '2026-11-21', servedBy: 'on-device', line: 'mobility', lifts: [] })
    expect(s.activities).toEqual([{ name: 'Pilates', minutes: 50, line: 'mobility' }])
    expect(s.why).not.toMatch(/today|yesterday|tomorrow/i)
  })
  it('leaves out a lift or activity whose amount was not said', () => {
    const last = on(5, 'bench 4x8 @60')
    last.stations.push({ source: 'glute bridges', name: 'Glute bridge', group: 'legs', sets: 0, reps: null, seconds: null, kg: null, guess: [] })
    const s = fallbackSuggestion([on(1, 'badminton 1 hr'), last], tomorrowOf(NOW), NOW)!
    expect(s.lifts.map((l) => l.name)).toEqual(['Bench press'])
  })

  it('repeats their last strength session, with their own weights', () => {
    const s = fallbackSuggestion([on(1, 'badminton 1 hr'), on(5, 'bench 4x8 @60, ohp 3x10 @30')], tomorrowOf(NOW), NOW)!
    expect(s.line).toBe('strength')
    expect(s.lifts).toEqual([
      { name: 'Bench press', group: 'push', sets: 4, reps: 8, seconds: null, kg: 60 },
      { name: 'Overhead press', group: 'push', sets: 3, reps: 10, seconds: null, kg: 30 },
    ])
  })
  it('is nothing with nothing logged', () => {
    expect(fallbackSuggestion([], tomorrowOf(NOW), NOW)).toBeNull()
  })
  it('says plainly when only one line is in use', () => {
    expect(fallbackSuggestion([on(1, '25 min run')], tomorrowOf(NOW), NOW)!.why).toBe('From your own log: your last Cardio session again.')
  })
})
