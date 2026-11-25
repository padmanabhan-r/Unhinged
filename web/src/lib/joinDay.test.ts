import { describe, expect, it } from 'vitest'
import type { Session, Station } from './model'
import { foldDays, joinDay } from './joinDay'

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

describe('days saved twice before this', () => {
  it('are folded into one: the first kept, the later ones removed, in time order', () => {
    const a = session('a', 9)
    const b = session('b', 13, { stations: [lift('Dips', 3, 12)] })
    const c = session('c', 18, { stations: [lift('Rows', 3, 10)] })
    const other = { ...session('other', 9), at: at(9, 24) }
    const rest = session('rest', 7, { rest: true, stations: [] })
    const f = foldDays([c, other, a, rest, b])
    expect(f.remove).toEqual(['b', 'c'])
    expect(f.into).toEqual({ b: 'a', c: 'a' })
    expect(f.put).toHaveLength(1)
    expect(f.put[0]).toMatchObject({ id: 'a', words: 'a, b, c' })
    expect(f.put[0].stations.map((x) => x.name)).toEqual(['Bench press', 'Dips', 'Rows'])
  })

  it('leave nothing to do when each day has one session', () => {
    expect(foldDays([session('a', 9), { ...session('y', 9), at: at(9, 24) }])).toEqual({ put: [], remove: [], into: {} })
  })
})
