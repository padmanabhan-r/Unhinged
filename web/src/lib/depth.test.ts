import { describe, expect, it } from 'vitest'
import { against, bestSets, liftHistory, liftsOn, newBests, oneRepMax, roundUsual, usual, weeksOn } from './depth'
import type { Session } from './model'
import { readLine, sessionLine } from './parse'

// Thursday 26 Nov 2026, noon. Weeks start on Monday.
const NOW = new Date(2026, 10, 26, 12)
let n = 0
function logged(daysAgo: number, words: string): Session {
  const at = new Date(NOW.getFullYear(), NOW.getMonth(), NOW.getDate() - daysAgo, 18).toISOString()
  const read = readLine(words)
  const stations = read.flatMap((r) => (r.kind === 'lift' ? [r.station] : []))
  const classes = read.flatMap((r) => (r.kind === 'class' ? [r.block] : []))
  return { id: `s${n++}`, at, words, line: sessionLine(stations, classes), stations, classes, readBy: 'rules' }
}

describe('usual', () => {
  it('is null until two complete weeks before this one hold something', () => {
    expect(usual([], NOW)).toBeNull()
    expect(usual([logged(1, 'bench 4x8 @60')], NOW)).toBeNull()
    expect(usual([logged(8, 'bench 4x8 @60'), logged(1, 'bench 4x8 @60')], NOW)).toBeNull()
  })
  it('averages the complete weeks before this one, per line and per part of the body', () => {
    const s = [logged(16, 'bench 4x8 @60, rows 4x10 @45'), logged(9, 'bench 2x8 @60, ran 5k in 30 min'), logged(1, 'squat 5x5 @80')]
    const u = usual(s, NOW)!
    expect(u.weeks).toBe(2)
    expect(u.line.strength).toBe(5) // (8 + 2) / 2
    expect(u.line.cardio).toBe(15)
    expect(u.groups.push).toBe(3)
    expect(u.groups.pull).toBe(2)
    expect(u.range.strength).toEqual([2, 8])
  })
})

describe('against', () => {
  it('counts more than ten per cent either way', () => {
    expect(against(12, 10)).toBe('above')
    expect(against(8, 10)).toBe('below')
    expect(against(10.5, 10)).toBe('about')
    expect(against(0, 0)).toBe('about')
    expect(against(3, 0)).toBe('above')
  })
  it('rounds minutes to fives and sets to whole numbers', () => {
    expect(roundUsual(12.4, 'strength')).toBe(12)
    expect(roundUsual(47, 'cardio')).toBe(45)
  })
})

describe('weeksOn', () => {
  it('gives eight weeks oldest first, this week last', () => {
    const w = weeksOn([logged(1, 'bench 4x8 @60'), logged(9, 'ran 5k in 30 min')], NOW, 'strength')
    expect(w).toHaveLength(8)
    expect(w[7].value).toBe(4)
    expect(weeksOn([logged(9, 'ran 5k in 30 min')], NOW, 'cardio')[6].value).toBe(30)
  })
})

describe('lifts', () => {
  const s = [logged(20, 'bench 4x8 @55'), logged(13, 'bench 4x8 @57.5'), logged(6, 'bench 5x8 @57.5'), logged(1, 'bench 5x5 @62.5, rows 4x10 @50')]
  it('estimates a one-rep max only from sets of ten reps or fewer', () => {
    expect(oneRepMax(60, 8)).toBe(76)
    expect(oneRepMax(60, 12)).toBeNull()
    expect(oneRepMax(null, 5)).toBeNull()
  })
  it('lists every time a lift was logged with the change since the time before', () => {
    const h = liftHistory(s, 'Bench press')
    expect(h.map((e) => e.change)).toEqual([null, '+2.5 KG', '+1 SET', '+5 KG'])
    expect(h[3].e1rm).toBe(73)
  })
  it('picks the three best sets, heaviest first', () => {
    expect(bestSets(liftHistory(s, 'Bench press')).map((e) => e.station.kg)).toEqual([62.5, 57.5, 57.5])
  })
  it('lists lifts on the line, most recently logged first', () => {
    const rows = liftsOn(s, NOW)
    expect(rows.map((r) => r.name)).toEqual(['Barbell row', 'Bench press'])
    expect(rows[1]).toMatchObject({ times: 4, top: { kg: 62.5 } })
  })
  it('finds new bests against everything before, never on a first time', () => {
    expect(newBests(s[3], s)).toEqual(['Bench press'])
    expect(newBests(s[1], s)).toEqual(['Bench press'])
    expect(newBests(s[0], s)).toEqual([])
    expect(newBests(logged(0, 'bench 3x5 @50'), s)).toEqual([])
  })
})
