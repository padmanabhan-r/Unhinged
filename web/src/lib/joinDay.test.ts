import { describe, expect, it } from 'vitest'
import type { Session, Station } from './model'
import { joinDay } from './joinDay'

const lift = (name: string, sets: number, reps: number): Station => ({ source: name, name, group: 'push', sets, reps, seconds: null, kg: null, guess: [] })
const at = (h: number, day = 25) => new Date(2026, 10, day, h).toISOString()
const session = (id: string, h: number, extra: Partial<Session> = {}): Session => ({
  id, at: at(h), words: id, line: 'strength', stations: [lift('Bench press', 4, 8)], classes: [], readBy: 'cloud', ...extra,
})

describe('a second save on the same day', () => {
  it('joins that day\'s session: its lifts and words added, its id and time kept', () => {
    const first = session('bench 4x8', 9)
    const more = session('dips 3x12', 13, { stations: [lift('Dips', 3, 12)] })
    const { session: s, joined } = joinDay([first], more)
    expect(joined).toBe(true)
    expect(s).toMatchObject({ id: 'bench 4x8', at: first.at, words: 'bench 4x8, dips 3x12', line: 'strength' })
    expect(s.stations.map((x) => x.name)).toEqual(['Bench press', 'Dips'])
  })

  it('adds an activity and what went off the rails too, and takes the line of the whole day', () => {
    const first = session('bench', 9, { offRails: [{ name: 'Beer', count: 1 }] })
    const more = session('run', 18, { line: 'cardio', stations: [], classes: [{ source: 'run', name: 'Run', minutes: 90, line: 'cardio' }], offRails: [{ name: 'Pizza', count: null }] })
    const { session: s } = joinDay([first], more)
    expect(s.classes.map((c) => c.name)).toEqual(['Run'])
    expect(s.offRails).toEqual([{ name: 'Beer', count: 1 }, { name: 'Pizza', count: null }])
    expect(s.line).toBe('cardio')
  })

  it('leaves another day, a rest day and the sample data alone', () => {
    const more = session('dips', 13, { stations: [lift('Dips', 3, 12)] })
    expect(joinDay([session('yesterday', 9, { at: at(9, 24) })], more).joined).toBe(false)
    expect(joinDay([session('rest', 9, { rest: true, stations: [] })], more).joined).toBe(false)
    expect(joinDay([session('sample', 9, { sample: true })], more).joined).toBe(false)
    expect(joinDay([], more)).toEqual({ session: more, joined: false })
  })
})
