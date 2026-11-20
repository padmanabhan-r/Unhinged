import { describe, expect, it } from 'vitest'
import { MUSCLES, muscleOf } from './lifts'
import { bestLifts, daysSince, lineDials, weekRange, weekTotals } from './insights'
import type { ClassBlock, Session, Station } from './model'
import { readLine, sessionLine } from './parse'

// Friday 20 Nov 2026, midday. The week runs Mon 16 to Sun 22.
const NOW = new Date(2026, 10, 20, 12)
const on = (day: number, hour = 10) => new Date(2026, 10, day, hour).toISOString()

let n = 0
/** A session as the app would save it from these words. */
const session = (at: string, words: string, extra: Partial<Session> = {}): Session => {
  const read = readLine(words)
  const stations = read.flatMap((r) => (r.kind === 'lift' ? [r.station] : []))
  const classes = read.flatMap((r) => (r.kind === 'class' ? [r.block] : []))
  return { id: String(n++), at, words, line: sessionLine(stations, classes), stations, classes, readBy: 'rules', ...extra }
}

const hold = (name: string, sets: number, seconds: number): Station => ({
  source: '', name, group: 'core', sets, reps: null, seconds, kg: null, guess: [],
})

describe('the lift table', () => {
  it('puts every muscle in the same part of the body as the lifts that train it', () => {
    for (const text of ['bench 1x1', 'ohp 1x1', 'dips 1x1', 'rows 1x1', 'curls 1x1', 'squat 1x1', 'rdl 1x1', 'hip thrust 1x1', 'calves 1x1', 'plank 1x1']) {
      const r = readLine(text)[0]
      if (r.kind !== 'lift') throw new Error(text)
      expect(MUSCLES[r.station.group!], r.station.name).toContain(muscleOf(r.station.name))
    }
  })
  it('has no muscle or group for a lift it does not know', () => {
    expect(muscleOf('Zercher carry')).toBeNull()
    const r = readLine('zercher carry 2x20 @40')[0]
    expect(r.kind === 'lift' && r.station.group).toBeNull()
  })
})

describe('weekRange', () => {
  it('runs Monday to Monday, and steps back a week at a time', () => {
    expect(weekRange(NOW).start).toEqual(new Date(2026, 10, 16))
    expect(weekRange(NOW).end).toEqual(new Date(2026, 10, 23))
    expect(weekRange(NOW, -1).start).toEqual(new Date(2026, 10, 9))
  })
})

// A mixed, unplanned week: two lifting days, a game, a run, a class, and one day with two things.
const mixed = [
  session(on(16), 'bench 4x8 @60, ohp 3x10 @30, laterals 3x15 @8'),
  session(on(17, 19), 'badminton 1 hr'),
  session(on(18), 'squat 5x5 @80, rdl 3x10 @70, zercher carry 2x20 @40'),
  session(on(19, 7), 'ran 5k in 28 min'),
  session(on(19, 18), 'pilates 50 min'),
  session(on(20, 7), 'bench 3x8 @62.5, pull ups 4x8, then a 20 min run'),
  session(on(12), 'bench 5x5 @65, badminton 45 min'), // last week
  session(on(22, 23), 'curls 3x12 @12'), // Sunday night, still this week
]

describe('weekTotals', () => {
  const { start, end } = weekRange(NOW)
  const w = weekTotals(mixed, start, end)

  it('adds up sets per muscle and per part of the body for the week only', () => {
    expect(w.muscles).toMatchObject({ chest: 7, shoulders: 6, triceps: 0, back: 4, biceps: 3, quads: 5, hamstrings: 3, glutes: 0 })
    expect(w.groups).toEqual({ push: 13, pull: 7, legs: 8, core: 0 })
  })
  it('keeps lifts it does not know as other sets, and still counts them', () => {
    expect(w.otherSets).toBe(2)
    expect(w.sets).toBe(30)
    expect(Object.values(w.groups).reduce((a, b) => a + b) + w.otherSets).toBe(w.sets)
  })
  it('adds up minutes on each line: a run and a game are counted, not only lifting', () => {
    expect(w.minutes).toEqual({ strength: 0, cardio: 48, sport: 60, mobility: 50 })
    expect(w.activities.cardio).toEqual([{ name: 'Run', count: 2, minutes: 48 }])
    expect(w.activities.sport).toEqual([{ name: 'Badminton', count: 1, minutes: 60 }])
    expect(w.activities.mobility).toEqual([{ name: 'Pilates', count: 1, minutes: 50 }])
  })
  it('counts the days each line was active, and a day with two things once', () => {
    expect(w.days).toEqual({ strength: 4, cardio: 2, sport: 1, mobility: 1 })
    expect(w.activeDays).toBe(6) // Mon, Tue, Wed, Thu (run and Pilates), Fri, Sun
    expect(w.sessions).toBe(7)
  })
  it('reads the week before on its own', () => {
    const last = weekRange(NOW, -1)
    expect(weekTotals(mixed, last.start, last.end)).toMatchObject({ sets: 5, sessions: 1, minutes: { sport: 45 }, activeDays: 1 })
  })
  it('is all zeros with nothing logged', () => {
    expect(weekTotals([], start, end)).toMatchObject({ sets: 0, sessions: 0, activeDays: 0, minutes: { strength: 0, cardio: 0, sport: 0, mobility: 0 } })
  })
})

describe('lineDials', () => {
  const { start, end } = weekRange(NOW)
  it('shows sets for Strength and minutes for the rest, with the ring as days out of seven', () => {
    const d = lineDials(weekTotals(mixed, start, end))
    expect(d.strength).toEqual({ value: 30, unit: 'sets', days: 4, filled: 4 / 7 })
    expect(d.cardio).toEqual({ value: 48, unit: 'min', days: 2, filled: 2 / 7 })
    expect(d.sport).toEqual({ value: 60, unit: 'min', days: 1, filled: 1 / 7 })
    expect(d.mobility).toEqual({ value: 50, unit: 'min', days: 1, filled: 1 / 7 })
  })
  it('a week with no lifting at all still fills its dials', () => {
    const d = lineDials(weekTotals([session(on(17), 'badminton 1 hr'), session(on(18), 'yoga 45 min'), session(on(19), 'football 90 min')], start, end))
    expect(d.strength).toMatchObject({ value: 0, days: 0 })
    expect(d.sport).toMatchObject({ value: 150, unit: 'min', days: 2 })
    expect(d.mobility).toMatchObject({ value: 45, unit: 'min', days: 1 })
  })
  it('shows Strength in minutes when it was only logged as time', () => {
    const d = lineDials(weekTotals([session(on(17), 'gym 1 hr'), session(on(18), 'kettlebell class 45 mins')], start, end))
    expect(d.strength).toEqual({ value: 105, unit: 'min', days: 2, filled: 2 / 7 })
  })
})

describe('daysSince', () => {
  const sessions = [
    session(on(20, 7), 'bench 3x8 @62.5'),
    session(on(19, 23), 'squat 5x5 @80, then a 20 min run'),
    session(on(10), 'curls 3x12 @12, squat 3x5 @70, badminton 1 hr'),
  ]
  const d = daysSince(sessions, NOW)
  it('counts calendar days for each muscle, not 24-hour periods', () => {
    expect(d.muscles.chest).toBe(0)
    expect(d.muscles.quads).toBe(1) // 23:00 yesterday is yesterday, though 13 hours ago
    expect(d.muscles.biceps).toBe(10)
    expect(d.muscles.calves).toBeNull()
  })
  it('counts the same for each line, whatever was done on it', () => {
    expect(d.lines).toEqual({ strength: 0, cardio: 1, sport: 10, mobility: null })
    expect(daysSince([], NOW).lines.strength).toBeNull()
  })
})

describe('bestLifts', () => {
  it('keeps the heaviest weight for each lift, with when it was set', () => {
    const b = bestLifts([session(on(12), 'bench 5x5 @65'), session(on(16), 'bench 4x8 @60'), session(on(18), 'squat 5x5 @80')])
    expect(b).toMatchObject([
      { name: 'Squat', by: 'kg', kg: 80, reps: 5, at: on(18) },
      { name: 'Bench press', by: 'kg', kg: 65, reps: 5, at: on(12) },
    ])
  })
  it('breaks a tie on weight with more reps', () => {
    const [b] = bestLifts([session(on(12), 'bench 4x8 @60'), session(on(16), 'bench 3x10 @60'), session(on(18), 'bench 3x6 @60')])
    expect(b).toMatchObject({ kg: 60, reps: 10, at: on(16) })
  })
  it('uses most reps for a lift with no weight, and the longest hold for a timed one', () => {
    const b = bestLifts([
      session(on(12), 'pull ups 3x8'),
      session(on(16), 'pull ups 4x6'),
      session(on(17), '', { stations: [hold('Plank', 3, 45)] }),
      session(on(18), '', { stations: [hold('Plank', 2, 60)] }),
    ])
    expect(b.find((x) => x.name === 'Pull-ups')).toMatchObject({ by: 'reps', reps: 8, at: on(12) })
    expect(b.find((x) => x.name === 'Plank')).toMatchObject({ by: 'seconds', seconds: 60, at: on(18) })
  })
  it('ranks any weighted effort above an unweighted one of the same lift', () => {
    const [b] = bestLifts([session(on(12), 'dips 3x15'), session(on(16), 'dips 3x8 @10')])
    expect(b).toMatchObject({ by: 'kg', kg: 10, reps: 8 })
  })
  it('does not depend on the order sessions are stored in', () => {
    const a = [session(on(16), 'bench 4x8 @60'), session(on(12), 'bench 5x5 @65')]
    expect(bestLifts(a)).toEqual(bestLifts([...a].reverse()))
  })
})

describe('sessionLine', () => {
  const lifts = (t: string) => readLine(t).flatMap((r) => (r.kind === 'lift' ? [r.station] : []))
  const blocks = (t: string) => readLine(t).flatMap((r) => (r.kind === 'class' ? [r.block] : [])) as ClassBlock[]
  it('a session with lifts is a Strength session, even with a short run after it', () => {
    expect(sessionLine(lifts('bench 4x8 @60, squat 5x5 @80'), blocks('ran 15 min'))).toBe('strength')
  })
  it('a long game with a few sets after it is a Sport session', () => {
    expect(sessionLine(lifts('curls 3x12 @12'), blocks('football 90 min'))).toBe('sport')
  })
  it('with no lifts it is the line with the most minutes', () => {
    expect(sessionLine([], blocks('yoga 30 min, ran 5k in 40 min'))).toBe('cardio')
    expect(sessionLine([], blocks('badminton 1 hr'))).toBe('sport')
  })
})
