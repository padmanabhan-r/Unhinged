import { describe, expect, it } from 'vitest'
import type { Session } from './model'
import { byDay, dayLabel, lastWeightFrom, weekStops } from './week'

const at = (y: number, m: number, d: number, h = 10) => new Date(y, m - 1, d, h).toISOString()
const session = (id: string, when: string, kg = 60): Session => ({
  id,
  at: when,
  words: '',
  line: 'push',
  stations: [{ source: '', name: 'Bench press', line: 'push', sets: 4, reps: 8, seconds: null, kg, guess: [] }],
  classes: [],
  readBy: 'rules',
})

describe('byDay', () => {
  it('groups sessions by local day, newest first, whatever order they were stored in', () => {
    const groups = byDay([session('a', at(2026, 11, 18)), session('c', at(2026, 11, 20, 18)), session('b', at(2026, 11, 20, 7))])
    expect(groups.map((g) => [g.day, g.sessions.map((s) => s.id)])).toEqual([
      ['2026-11-20', ['c', 'b']],
      ['2026-11-18', ['a']],
    ])
  })
})

describe('dayLabel', () => {
  const now = new Date(2026, 10, 20, 9)
  it('names today and yesterday, and dates the rest', () => {
    expect(dayLabel(new Date(2026, 10, 20, 23), now)).toBe('Today')
    expect(dayLabel(new Date(2026, 10, 19, 1), now)).toBe('Yesterday')
    expect(dayLabel(new Date(2026, 10, 18), now)).toBe('Wed 18 Nov')
  })
})

describe('after an edit or a delete', () => {
  const now = new Date(2026, 10, 20, 12)
  it('the last weight follows the sessions that remain', () => {
    const all = [session('a', at(2026, 11, 18), 60), session('b', at(2026, 11, 19), 65)]
    expect(lastWeightFrom(all)('Bench press')).toBe(65)
    expect(lastWeightFrom(all.filter((s) => s.id !== 'b'))('Bench press')).toBe(60)
  })
  it('the week strip loses a stop when its only session is deleted', () => {
    const all = [session('a', at(2026, 11, 18)), session('b', at(2026, 11, 19))]
    expect(weekStops(all, now).push).toEqual([2, 3])
    expect(weekStops(all.filter((s) => s.id !== 'b'), now).push).toEqual([2])
  })
})
