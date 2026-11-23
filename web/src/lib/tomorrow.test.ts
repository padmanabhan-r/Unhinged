import { describe, expect, it } from 'vitest'
import type { Session } from './model'
import { readLine, sessionLine } from './parse'
import { digest, planPrompt, shouldPlan, toSuggestion, tomorrowOf } from './tomorrow'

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
  it('keeps an activity, and drops what does not fit', () => {
    const s = toSuggestion({ line: 'cardio', why: 'x', lifts: [{ name: 'Squat', sets: 40, reps: 5, seconds: null }], activities: [{ name: 'run', minutes: 30 }, { name: 'yoga', minutes: 9000 }] }, history, tomorrowOf(NOW), 'cloud', NOW)!
    expect(s.lifts).toEqual([])
    expect(s.activities).toEqual([{ name: 'Run', minutes: 30, line: 'cardio' }])
    expect(toSuggestion({ lifts: [], activities: [] }, history, tomorrowOf(NOW), 'cloud', NOW)).toBeNull()
    expect(toSuggestion('nonsense', history, tomorrowOf(NOW), 'cloud', NOW)).toBeNull()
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
