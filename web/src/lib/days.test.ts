import { describe, expect, it } from 'vitest'
import { dayText, phraseFor, readingText, resolveDay, splitDays } from './days'

// Wednesday 25 November 2026, morning.
const NOW = new Date(2026, 10, 25, 9)
const key = (d: Date | null) => (d ? `${d.getMonth() + 1}-${d.getDate()}` : null)

describe('a day said in words', () => {
  it('is the most recent one, never a day still to come', () => {
    expect(key(resolveDay('yesterday', NOW))).toBe('11-24')
    expect(key(resolveDay('day before yesterday', NOW))).toBe('11-23')
    expect(key(resolveDay('Saturday', NOW))).toBe('11-21')
    expect(key(resolveDay('sun', NOW))).toBe('11-22')
    expect(key(resolveDay('friday', NOW))).toBe('11-20')
    expect(key(resolveDay('today', NOW))).toBe('11-25')
    expect(key(resolveDay('wednesday', NOW))).toBe('11-25')
    expect(key(resolveDay('last wednesday', NOW))).toBe('11-18')
    expect(resolveDay('bench', NOW)).toBeNull()
  })
})

describe('a line that covers several days', () => {
  it('finds rest days, and days named with nothing yet said about them', () => {
    const s = splitDays('I took a break on Tuesday and Monday, but I worked out on Saturday and Sunday', NOW)
    expect(s.named).toBe(true)
    expect(s.rests).toEqual(['2026-11-23', '2026-11-24'])
    expect(s.parts).toEqual([])
    expect(s.empty).toEqual(['2026-11-21', '2026-11-22'])
  })
  it('gives each day its own words, oldest first', () => {
    const s = splitDays('rested monday and tuesday, saturday bench 4x8 @60, sunday 5k in 28 min', NOW)
    expect(s.rests).toEqual(['2026-11-23', '2026-11-24'])
    expect(s.parts).toEqual([
      { day: '2026-11-21', text: 'bench 4x8 @60' },
      { day: '2026-11-22', text: '5k in 28 min' },
    ])
  })
  it('keeps the words after a day with that day until another is named', () => {
    const s = splitDays('sat: bench 4x8 @60, laterals 3x15; sun squat 5x5 @80', NOW)
    expect(s.parts).toEqual([
      { day: '2026-11-21', text: 'bench 4x8 @60, laterals 3x15' },
      { day: '2026-11-22', text: 'squat 5x5 @80' },
    ])
  })
  it('reads a single earlier day', () => {
    expect(splitDays('yesterday squats 5x5 @80 and a 20 min run', NOW).parts).toEqual([{ day: '2026-11-24', text: 'squats 5x5 @80 and a 20 min run' }])
    expect(splitDays('did a 5k on saturday', NOW).parts).toEqual([{ day: '2026-11-21', text: 'a 5k' }])
  })
  it('keeps a weight with a decimal point whole', () => {
    expect(splitDays('yesterday bench 4x8 @62.5', NOW).parts).toEqual([{ day: '2026-11-24', text: 'bench 4x8 @62.5' }])
  })

  it('reads this morning and this evening as today', () => {
    expect(splitDays('rested yesterday, this morning bench 4x8 @60', NOW)).toMatchObject({
      rests: ['2026-11-24'],
      parts: [{ day: '2026-11-25', text: 'bench 4x8 @60' }],
    })
    expect(splitDays('this evening 5k run in 28 min', NOW).parts).toEqual([{ day: '2026-11-25', text: '5k run in 28 min' }])
  })

  it('leaves a line with no day in it as today', () => {
    const s = splitDays('bench 4x8 @60, badminton 1 hr', NOW)
    expect(s.named).toBe(false)
    expect(s.parts).toEqual([{ day: '2026-11-25', text: 'bench 4x8 @60, badminton 1 hr' }])
    expect(s.rests).toEqual([])
  })
})

describe('a day put back into words', () => {
  // The splitter only ever names days up to a week back, so that is the range that must read back.
  it('reads back as the same day', () => {
    for (const day of ['2026-11-25', '2026-11-24', '2026-11-21', '2026-11-19', '2026-11-18']) {
      expect(splitDays(`${phraseFor(day, NOW)} bench 4x8 @60`, NOW).parts[0].day).toBe(day)
    }
    expect(phraseFor('2026-11-24', NOW)).toBe('yesterday')
    expect(phraseFor('2026-11-21', NOW)).toBe('Saturday')
    expect(phraseFor('2026-11-18', NOW)).toBe('last Wednesday')
  })
})

describe('the words that are read', () => {
  it('are the line as typed when it is about one day only', () => {
    const line = 'today was a pull up, kettlebells deadlift and kb shoulder press session. then glute bridges, bird dog, planks. 20x1 pullups, 20kg kbs , 8x4 and 12kg kb alternating shoulder press 4 x 8'
    expect(readingText(splitDays(line, NOW), line)).toBe(line)
    expect(readingText(splitDays('yesterday bench 4x8 @60', NOW), 'yesterday bench 4x8 @60')).toBe('yesterday bench 4x8 @60')
    expect(readingText(null, 'bench 4x8 @60')).toBe('bench 4x8 @60')
  })

  it('are the first day’s words when the line covers several days or rest days', () => {
    const line = 'rested Monday and Tuesday, Saturday bench 4x8 @60, Sunday 5k run in 28 min'
    expect(readingText(splitDays(line, NOW), line)).toBe('bench 4x8 @60')
  })
})

describe('the words the rules read at once', () => {
  it('leave out the day, so "Sunday" is not taken for part of an activity', () => {
    expect(dayText(splitDays('Sunday 5k run in 28 min', NOW), 'Sunday 5k run in 28 min')).toBe('5k run in 28 min')
    expect(dayText(null, 'bench 4x8 @60')).toBe('bench 4x8 @60')
  })
})
