import { describe, expect, it } from 'vitest'
import type { Session } from './model'
import { readLine, sessionLine } from './parse'
import { factsKey, progress, progressFacts, progressLine, tidySummary } from './progress'

// Friday 20 Nov 2026, midday. This week runs Mon 16 to Sun 22; last week Mon 9 to Sun 15.
const NOW = new Date(2026, 10, 20, 12)
const on = (day: number, hour = 10) => new Date(2026, 10, day, hour).toISOString()

let n = 0
/** A session as the app would save it from these words. */
const session = (at: string, words: string): Session => {
  const read = readLine(words)
  const stations = read.flatMap((r) => (r.kind === 'lift' ? [r.station] : []))
  const classes = read.flatMap((r) => (r.kind === 'class' ? [r.block] : []))
  return { id: String(n++), at, words, line: sessionLine(stations, classes), stations, classes, readBy: 'rules' }
}
const kinds = (s: Session[]) => progress(s, NOW).attention.map((a) => a.kind)
const texts = (s: Session[]) => progress(s, NOW).attention.map((a) => a.text)

describe('progress', () => {
  it('is empty with nothing logged, and has no sentence', () => {
    const p = progress([], NOW)
    expect(p.empty).toBe(true)
    expect(p.attention).toEqual([])
    expect(progressLine(p)).toBeNull()
  })

  it('counts this week and last week', () => {
    const p = progress([session(on(16), 'bench 4x8 @60'), session(on(18), 'run 30 min'), session(on(10), 'squat 5x5 @80')], NOW)
    expect(p.week).toEqual({ activeDays: 2, sets: 4, minutes: 30 })
    expect(p.lastWeek).toEqual({ activeDays: 1, sets: 5, minutes: 0 })
  })

  it('has no usual week until two full weeks have passed since the first session', () => {
    expect(progress([session(on(10), 'bench 4x8'), session(on(17), 'bench 4x8')], NOW).usual).toBeNull()
    const u = progress([session(on(3), 'bench 6x5'), session(on(10), 'bench 4x8'), session(on(17), 'bench 4x8')], NOW).usual
    expect(u).toEqual({ sets: 5, minutes: 0 })
  })

  it('averages at most four weeks, counting empty weeks after the first session', () => {
    // First session Mon 19 Oct: weeks of 9, 2 Nov, 26 Oct and 19 Oct count; nothing older.
    const u = progress([session(on(-12), 'bench 8x5'), session(on(10), 'bench 4x8')], NOW).usual
    expect(u?.sets).toBe(3)
  })
})

describe('needs attention', () => {
  const usualTwelve = [session(on(2), 'bench 6x5, rows 6x5'), session(on(9), 'bench 6x5, rows 6x5')]

  it('flags far more sets than a usual week, and not 1.5 times exactly', () => {
    expect(texts([...usualTwelve, session(on(17), 'bench 10x5, rows 9x5')])).toContain('19 sets so far this week, against about 12 in a usual week')
    expect(kinds([...usualTwelve, session(on(17), 'bench 9x5, rows 9x5')])).not.toContain('much')
  })

  it('does not compare sets against a usual week under 10', () => {
    const small = [session(on(2), 'bench 4x5'), session(on(9), 'bench 4x5')]
    expect(kinds([...small, session(on(17), 'bench 8x5, rows 8x5')])).not.toContain('much')
  })

  it('flags far more minutes than a usual week', () => {
    const usual = [session(on(2), 'run 60 min'), session(on(9), 'run 60 min')]
    const over = progress([...usual, session(on(17), 'run 95 min')], NOW).attention
    expect(over).toContainEqual({ kind: 'much', line: 'cardio', text: '95 min so far this week, against about 60 min in a usual week' })
    expect(kinds([...usual, session(on(17), 'run 90 min')])).not.toContain('much')
  })

  it('flags seven days in a row with no rest day, and not six', () => {
    const week = [14, 15, 16, 17, 18, 19, 20].map((d) => session(on(d), d % 2 ? 'run 20 min' : 'bench 3x5'))
    expect(progress(week, NOW).attention).toContainEqual({ kind: 'rest', line: 'strength', text: 'Something logged on each of the last 7 days, with no rest day' })
    expect(kinds(week.slice(1))).not.toContain('rest')
  })

  it('flags push far ahead of pull, or the other way', () => {
    expect(texts([session(on(17), 'bench 8x5')])).toContain('Push 8 sets, pull 0 this week: lopsided')
    expect(texts([session(on(17), 'bench 4x5, rows 10x5')])).toContain('Push 4 sets, pull 10 this week: lopsided')
    expect(kinds([session(on(17), 'bench 7x5')])).not.toContain('lopsided')
    expect(kinds([session(on(17), 'bench 8x5, rows 5x5')])).not.toContain('lopsided')
  })

  it('flags two weeks on one line only, from four active days', () => {
    const lifts = [8, 11, 14, 17].map((d) => session(on(d), 'bench 3x5, rows 3x5, squat 3x5, plank 3x30s'))
    expect(progress(lifts, NOW).attention).toContainEqual({ kind: 'oneLine', line: 'strength', text: 'Only Strength in the last two weeks' })
    expect(kinds(lifts.slice(1))).not.toContain('oneLine')
    expect(kinds([...lifts, session(on(19), 'run 20 min')])).not.toContain('oneLine')
  })

  it('flags a part of the body left more than a week, while lifting goes on', () => {
    const s = [session(on(11), 'squat 3x5, bench 3x5, rows 3x5, plank 3x30s'), session(on(19), 'bench 3x5, rows 3x5, plank 3x30s')]
    expect(texts(s)).toContain('Legs: last trained 9 days ago')
    const sevenDays = [session(on(13), 'squat 3x5'), session(on(19), 'bench 3x5, rows 3x5, plank 3x30s')]
    expect(texts(sevenDays).some((t) => t.startsWith('Legs'))).toBe(false)
  })

  it('says nothing about parts of the body once lifting itself stopped a week ago', () => {
    expect(kinds([session(on(11), 'squat 3x5'), session(on(12), 'run 30 min')])).not.toContain('neglected')
  })

  it('flags a part of the body never trained only after three days of lifting in two weeks', () => {
    const two = [session(on(17), 'bench 3x5, rows 3x5, squat 3x5'), session(on(19), 'bench 3x5, rows 3x5, squat 3x5')]
    expect(texts(two)).not.toContain('Core: none logged yet')
    expect(texts([...two, session(on(15), 'bench 3x5, rows 3x5, squat 3x5')])).toContain('Core: none logged yet')
  })

  it('keeps the four most pressing, in order', () => {
    const s = [
      ...[14, 15, 16, 17, 18, 19, 20].map((d) => session(on(d), 'bench 4x5')),
      session(on(2), 'bench 3x5, rows 3x5'),
      session(on(9), 'bench 3x5, rows 3x5'),
    ]
    const a = progress(s, NOW).attention
    expect(a.map((x) => x.kind)).toEqual(['much', 'rest', 'lopsided', 'oneLine'])
  })
})

describe('the sentence written by code', () => {
  it('compares active days with last week and names the first thing to look at', () => {
    const p = progress([session(on(16), 'bench 8x5'), session(on(18), 'run 30 min'), session(on(10), 'run 30 min')], NOW)
    expect(progressLine(p)).toBe('2 active days so far this week, against 1 last week. Push 8 sets, pull 0 this week: lopsided.')
  })
  it('says nothing looks off when nothing does', () => {
    expect(progressLine(progress([session(on(17), 'run 30 min')], NOW))).toBe('1 active day so far this week. Nothing looks off.')
  })
  it('covers a week with nothing logged yet', () => {
    expect(progressLine(progress([session(on(10), 'run 30 min'), session(on(11), 'run 30 min')], NOW))).toBe('Nothing logged yet this week. Last week: 2 active days.')
    expect(progressLine(progress([session(on(1), 'run 30 min')], NOW))).toBe('Nothing logged yet this week.')
  })
})

describe('the facts a model phrases', () => {
  it('lists the numbers and what looks off, one per line', () => {
    const facts = progressFacts(progress([session(on(17), 'bench 8x5')], NOW))
    expect(facts).toBe(
      [
        '- Today is day 5 of 7 of the week (the week starts on Monday)',
        '- Active days so far this week: 1 (last week: 0)',
        '- Sets lifted so far this week: 8 (last week: 0)',
        '- Minutes of timed activity so far this week: 0 (last week: 0)',
        '- Worth a look: Push 8 sets, pull 0 this week: lopsided',
      ].join('\n'),
    )
  })
  it('keys the same facts the same way, and different facts differently', () => {
    expect(factsKey('a\nb')).toBe(factsKey('a\nb'))
    expect(factsKey('a\nb')).not.toBe(factsKey('a\nc'))
  })
  it('takes a model sentence without its quotes, and refuses an empty or rambling one', () => {
    expect(tidySummary(' "Good week so far." ')).toBe('Good week so far.')
    expect(tidySummary('  ')).toBeNull()
    expect(tidySummary('x'.repeat(301))).toBeNull()
  })
})
