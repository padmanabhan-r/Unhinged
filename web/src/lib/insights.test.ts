import { describe, expect, it } from 'vitest'
import { MUSCLES, muscleOf } from './lifts'
import { bestLifts, classesInRange, daysSince, lineDials, setsInRange, weekRange } from './insights'
import type { Session, Station } from './model'
import { readShorthand } from './parse'

// Friday 20 Nov 2026, midday. The week runs Mon 16 to Sun 22.
const NOW = new Date(2026, 10, 20, 12)
const on = (day: number, hour = 10) => new Date(2026, 10, day, hour).toISOString()

let n = 0
const session = (at: string, words: string, extra: Partial<Session> = {}): Session => ({
  id: String(n++),
  at,
  words,
  line: 'push',
  stations: readShorthand(words),
  classes: [],
  readBy: 'rules',
  ...extra,
})

const hold = (name: string, sets: number, seconds: number): Station => ({
  source: '', name, line: 'core', sets, reps: null, seconds, kg: null, guess: [],
})

describe('the lift table', () => {
  it('puts every muscle on the same line as the lifts that train it', () => {
    for (const text of ['bench 1x1', 'ohp 1x1', 'dips 1x1', 'rows 1x1', 'curls 1x1', 'squat 1x1', 'rdl 1x1', 'hip thrust 1x1', 'calves 1x1', 'plank 1x1']) {
      const [s] = readShorthand(text)
      expect(MUSCLES[s.line], s.name).toContain(muscleOf(s.name))
    }
  })
  it('has no muscle for a lift it does not know', () => {
    expect(muscleOf('Zercher carry')).toBeNull()
  })
})

describe('weekRange', () => {
  it('runs Monday to Monday, and steps back a week at a time', () => {
    expect(weekRange(NOW).start).toEqual(new Date(2026, 10, 16))
    expect(weekRange(NOW).end).toEqual(new Date(2026, 10, 23))
    expect(weekRange(NOW, -1).start).toEqual(new Date(2026, 10, 9))
  })
})

describe('setsInRange', () => {
  const sessions = [
    session(on(16), 'bench 4x8 @60, ohp 3x10 @30, laterals 3x15 @8'),
    session(on(18), 'squat 5x5 @80, rdl 3x10 @70, zercher carry 2x20 @40'),
    session(on(20, 7), 'bench 3x8 @62.5, pull ups 4x8'),
    session(on(12), 'bench 5x5 @65'), // last week
    session(on(22, 23), 'curls 3x12 @12'), // Sunday night, still this week
  ]
  const { start, end } = weekRange(NOW)
  const w = setsInRange(sessions, start, end)

  it('adds up sets per muscle for the week only', () => {
    expect(w.muscles).toMatchObject({ chest: 7, shoulders: 6, triceps: 0, back: 4, biceps: 3, quads: 5, hamstrings: 3, glutes: 0 })
  })
  it('adds up sets per line, and keeps unknown lifts on their line as other', () => {
    expect(w.lines).toEqual({ push: 13, pull: 7, legs: 8, core: 2 })
    expect(w.other).toEqual({ push: 0, pull: 0, legs: 0, core: 2 })
  })
  it('counts every set and session once', () => {
    expect(w.sets).toBe(30)
    expect(w.sessions).toBe(4)
    expect(Object.values(w.lines).reduce((a, b) => a + b)).toBe(w.sets)
  })
  it('reads the week before on its own', () => {
    const last = weekRange(NOW, -1)
    expect(setsInRange(sessions, last.start, last.end)).toMatchObject({ sets: 5, sessions: 1, muscles: { chest: 5 } })
  })
  it('fills each line\'s dial by the share of its muscles trained', () => {
    const d = lineDials(w)
    expect(d.push).toEqual({ sets: 13, covered: 2 / 3 }) // chest and shoulders, not triceps
    expect(d.pull).toEqual({ sets: 7, covered: 1 }) // back and biceps
    expect(d.legs).toEqual({ sets: 8, covered: 2 / 4 }) // quads and hamstrings
    expect(d.core).toEqual({ sets: 2, covered: 0 }) // only a lift the table does not know
  })
  it('is all zeros with nothing logged', () => {
    expect(setsInRange([], start, end)).toMatchObject({ sets: 0, sessions: 0, lines: { push: 0, pull: 0, legs: 0, core: 0 } })
  })
})

describe('daysSince', () => {
  const sessions = [
    session(on(20, 7), 'bench 3x8 @62.5'),
    session(on(19, 23), 'squat 5x5 @80'),
    session(on(10), 'curls 3x12 @12, squat 3x5 @70'),
  ]
  const d = daysSince(sessions, NOW)
  it('counts calendar days, not 24-hour periods', () => {
    expect(d.chest).toBe(0)
    expect(d.quads).toBe(1) // 23:00 yesterday is yesterday, though 13 hours ago
    expect(d.biceps).toBe(10)
  })
  it('uses the most recent session for a muscle', () => {
    expect(d.quads).toBe(1)
  })
  it('is null for a muscle never trained', () => {
    expect(d.calves).toBeNull()
    expect(daysSince([], NOW).chest).toBeNull()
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

describe('classesInRange', () => {
  const cls = (name: string, minutes: number) => ({ source: '', name, minutes, line: 'core' as const })
  it('totals classes for the week by name', () => {
    const { start, end } = weekRange(NOW)
    const t = classesInRange(
      [
        session(on(16), '', { stations: [], classes: [cls('Pilates', 50)] }),
        session(on(18), '', { stations: [], classes: [cls('Pilates', 50), cls('Run', 28)] }),
        session(on(10), '', { stations: [], classes: [cls('Yoga', 60)] }),
      ],
      start,
      end,
    )
    expect(t).toMatchObject({ count: 3, minutes: 128 })
    expect(t.byName.map((r) => [r.name, r.count, r.minutes])).toEqual([['Pilates', 2, 100], ['Run', 1, 28]])
  })
})
