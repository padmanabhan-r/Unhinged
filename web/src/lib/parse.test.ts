import { describe, expect, it } from 'vitest'
import { readLine, readShorthand, sessionLine } from './parse'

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

describe('classes', () => {
  const classes = (text: string) => readLine(text).flatMap((r) => (r.kind === 'class' ? [r.block] : []))

  it('reads a class as a name and minutes, with no sets', () => {
    expect(classes('pilates 50 min')).toMatchObject([{ name: 'Pilates', minutes: 50, line: 'core' }])
    expect(classes('kettlebell class 45 mins')).toMatchObject([{ name: 'Kettlebells', minutes: 45 }])
    expect(classes('hiit 30 minutes')).toMatchObject([{ name: 'HIIT', minutes: 30 }])
  })
  it('converts hours and ignores a distance', () => {
    expect(classes('yoga 1 hr')).toMatchObject([{ name: 'Yoga', minutes: 60 }])
    expect(classes('yoga 1.5 hours')).toMatchObject([{ minutes: 90 }])
    expect(classes('ran 5k in 28 min')).toMatchObject([{ name: 'Run', minutes: 28, line: 'legs' }])
  })
  it('keeps a class it does not know, under the name typed', () => {
    expect(classes('aerial hoop 60 min')).toMatchObject([{ name: 'Aerial hoop', minutes: 60 }])
  })
  it('keeps lifts and classes in the order they were written', () => {
    const r = readLine('spin class 45min then crunches 3x20, bench 4x8 @60')
    expect(r.map((x) => (x.kind === 'class' ? x.block.name : x.station.name))).toEqual(['Spin', 'Crunches', 'Bench press'])
  })
  it('does not turn a note or a rest into a class', () => {
    expect(readLine('felt great today')).toEqual([])
    expect(readLine('rest 2 min')).toEqual([])
    expect(readLine('remind me to buy protein')).toEqual([])
  })
  it('gives a class-only session the line of its longest class', () => {
    expect(sessionLine([], classes('yoga 30 min, ran 5k in 40 min'))).toBe('legs')
  })
})
