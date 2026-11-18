import { describe, expect, it } from 'vitest'
import { readShorthand, sessionLine } from './parse'

describe('readShorthand', () => {
  it('reads sets, reps and weight for known lifts', () => {
    const s = readShorthand('bench 4x8 @60, ohp 3x10 @30')
    expect(s).toMatchObject([
      { name: 'Bench press', line: 'push', sets: 4, reps: 8, kg: 60, guess: [] },
      { name: 'Overhead press', line: 'push', sets: 3, reps: 10, kg: 30, guess: [] },
    ])
  })
  it('leaves weight empty when none was typed and none is known', () => {
    const [s] = readShorthand('laterals 3x15')
    expect(s).toMatchObject({ name: 'Lateral raise', kg: null, guess: [] })
  })
  it('fills a missing weight from the last time and flags it as a guess', () => {
    const [s] = readShorthand('laterals 3x15', (n) => (n === 'Lateral raise' ? 8 : null))
    expect(s).toMatchObject({ kg: 8, guess: ['kg'] })
  })
  it('accepts kg suffix, the × sign and decimals', () => {
    const [s] = readShorthand('squat 5×5 82.5kg')
    expect(s).toMatchObject({ name: 'Squat', line: 'legs', sets: 5, reps: 5, kg: 82.5 })
  })
  it('keeps an unknown lift and flags it', () => {
    const [s] = readShorthand('zercher carry 3x20 @40')
    expect(s).toMatchObject({ name: 'Zercher carry', guess: ['lift'], kg: 40 })
  })
  it('ignores fragments with no sets and reps yet', () => {
    expect(readShorthand('bench 4x8 @60, oh')).toHaveLength(1)
    expect(readShorthand('')).toEqual([])
  })
  it('keeps the words each station was read from', () => {
    expect(readShorthand('bench 4x8 @60')[0].source).toBe('bench 4x8 @60')
  })
})

describe('sessionLine', () => {
  it('picks the line with the most sets', () => {
    expect(sessionLine(readShorthand('bench 4x8 @60, curls 2x10 @12'))).toBe('push')
    expect(sessionLine(readShorthand('squat 5x5 @80, plank 1x60'))).toBe('legs')
  })
})
