import { describe, expect, it } from 'vitest'
import { readLine, readShorthand } from './parse'

describe('readShorthand', () => {
  it('reads sets, reps and weight for known lifts', () => {
    const s = readShorthand('bench 4x8 @60, ohp 3x10 @30')
    expect(s).toMatchObject([
      { name: 'Bench press', group: 'push', sets: 4, reps: 8, kg: 60, guess: [] },
      { name: 'Overhead press', group: 'push', sets: 3, reps: 10, kg: 30, guess: [] },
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
    expect(s).toMatchObject({ name: 'Squat', group: 'legs', sets: 5, reps: 5, kg: 82.5 })
  })
  it('keeps a lift it does not know under the name typed', () => {
    const [s] = readShorthand('zercher carry 3x20 @40')
    expect(s).toMatchObject({ name: 'Zercher carry', group: null, guess: [], kg: 40 })
  })
  it('ignores fragments with no sets and reps yet', () => {
    expect(readShorthand('bench 4x8 @60, oh')).toHaveLength(1)
    expect(readShorthand('')).toEqual([])
  })
  it('keeps the words each station was read from', () => {
    expect(readShorthand('bench 4x8 @60')[0].source).toBe('bench 4x8 @60')
  })
})

describe('activities logged as time', () => {
  const classes = (text: string) => readLine(text).flatMap((r) => (r.kind === 'class' ? [r.block] : []))

  it('reads a class as a name and minutes, with no sets', () => {
    expect(classes('pilates 50 min')).toEqual([{ source: 'pilates 50 min', name: 'Pilates', minutes: 50, line: 'mobility' }])
    expect(classes('kettlebell class 45 mins')).toMatchObject([{ name: 'Kettlebells', minutes: 45 }])
    expect(classes('hiit 30 minutes')).toMatchObject([{ name: 'HIIT', minutes: 30 }])
  })
  it('converts hours and ignores a distance', () => {
    expect(classes('yoga 1 hr')).toMatchObject([{ name: 'Yoga', minutes: 60 }])
    expect(classes('yoga 1.5 hours')).toMatchObject([{ minutes: 90 }])
    expect(classes('ran 5k in 28 min')).toMatchObject([{ name: 'Run', minutes: 28, line: 'cardio' }])
  })
  // Seen in a fresh-browser test: the words around an activity made it "new to the app" ("On bike", "Easy jog").
  it('reads an activity with words around it', () => {
    expect(classes('20 min on the bike')).toMatchObject([{ name: 'Cycling', minutes: 20, line: 'cardio' }])
    expect(classes('then an easy 25 minute jog')).toMatchObject([{ name: 'Run', minutes: 25, line: 'cardio' }])
    expect(classes('45 mins of vinyasa flow')).toMatchObject([{ name: 'Yoga', minutes: 45, line: 'mobility' }])
  })
  it('reads sport, and puts it on the Sport line', () => {
    expect(classes('badminton 1 hr')).toMatchObject([{ name: 'Badminton', minutes: 60, line: 'sport' }])
    expect(classes('played football for 90 min')).toMatchObject([{ name: 'Football', minutes: 90, line: 'sport' }])
    expect(classes('tennis 45 mins')).toMatchObject([{ name: 'Tennis', line: 'sport' }])
  })
  it('reads lifting that was logged as time, and puts it on the Strength line', () => {
    expect(classes('gym 1 hr')).toMatchObject([{ name: 'Weights', minutes: 60, line: 'strength' }])
  })
  it('keeps an activity it does not know under the name typed, and is unsure of its line', () => {
    expect(classes('aerial hoop 60 min')).toEqual([{ source: 'aerial hoop 60 min', name: 'Aerial hoop', minutes: 60, line: 'cardio', unsure: true }])
  })
  it('remembers the line the user chose for it', () => {
    const r = readLine('aerial hoop 60 min', () => null, { 'aerial hoop': 'mobility' })
    expect(r).toEqual([{ kind: 'class', block: { source: 'aerial hoop 60 min', name: 'Aerial hoop', minutes: 60, line: 'mobility' } }])
  })
  it('keeps lifts and classes in the order they were written', () => {
    const r = readLine('spin class 45min then crunches 3x20, bench 4x8 @60')
    expect(r.map((x) => (x.kind === 'class' ? x.block.name : x.kind === 'lift' ? x.station.name : x.item.name))).toEqual(['Spin', 'Crunches', 'Bench press'])
  })
  it('does not turn a note or a rest into a class', () => {
    expect(readLine('felt great today')).toEqual([])
    expect(readLine('rest 2 min')).toEqual([])
    expect(readLine('remind me to buy protein')).toEqual([])
  })
})

describe('timed holds', () => {
  it('reads sets of seconds or minutes as a hold, not reps', () => {
    for (const [words, seconds] of [['plank 3x60s', 60], ['plank 3 x 45 sec', 45], ['plank 3x1 min', 60], ['side plank 2x30 seconds', 30]] as const) {
      const r = readLine(words)
      expect(r, words).toHaveLength(1)
      const st = r[0].kind === 'lift' ? r[0].station : null
      expect(st, words).toMatchObject({ sets: words.startsWith('side') ? 2 : 3, reps: null, seconds })
      expect(st?.name, words).not.toMatch(/sec|min/i)
    }
  })
  it('still reads plain sets and reps', () => {
    const r = readLine('plank 3x60')
    expect(r[0].kind === 'lift' && r[0].station).toMatchObject({ reps: 60, seconds: null })
  })
  it('keeps two different holds of the same lift apart', () => {
    const r = readLine('plank 3x30s, plank 2x60s')
    expect(r.map((x) => (x.kind === 'lift' ? [x.station.sets, x.station.seconds] : null))).toEqual([
      [3, 30],
      [2, 60],
    ])
  })
})
