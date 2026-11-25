import { describe, expect, it } from 'vitest'
import type { ClassBlock, Session, Station } from './model'
import { casesFromLog, checkReader, summarise, type CheckRow } from './readerCheck'

const lift = (name: string, sets: number, reps: number, kg: number | null, source = name): Station => ({
  source, name, group: 'push', sets, reps, seconds: null, kg, guess: [],
})
const run = (minutes: number, source = 'run'): ClassBlock => ({ source, name: 'Run', minutes, line: 'cardio' })
const at = (day: number) => new Date(2026, 10, day, 18).toISOString()
const session = (id: string, day: number, extra: Partial<Session> = {}): Session => ({
  id, at: at(day), words: id, line: 'strength', stations: [], classes: [], readBy: 'cloud', ...extra,
})

describe('test lines from the log', () => {
  it('turns each saved session into its words and what was saved, oldest first', () => {
    const log = [
      session('bench 4x8 @60', 20, { stations: [lift('Bench press', 4, 8, 60, 'bench 4x8 @60')] }),
      session('ran 30 min', 18, { line: 'cardio', classes: [run(30, 'ran 30 min')] }),
    ]
    const { cases, skipped } = casesFromLog(log)
    expect(skipped).toBe(0)
    expect(cases.map((c) => c.text)).toEqual(['ran 30 min', 'bench 4x8 @60'])
    expect(cases[1].expect).toEqual({ lifts: [{ lift: 'Bench press', sets: 4, reps: 8, seconds: undefined, kg: 60 }], classes: [] })
    expect(cases[0].expect).toEqual({ lifts: [], classes: [{ name: 'Run', minutes: 30 }] })
  })

  it('leaves out the sample, rest days, sessions with no words, and any with something added by hand', () => {
    const log = [
      session('sample', 10, { sample: true, stations: [lift('Squat', 5, 5, 80)] }),
      session('rest', 11, { rest: true }),
      session('', 12, { stations: [lift('Squat', 5, 5, 80)] }),
      session('squat 5x5', 13, { stations: [lift('Squat', 5, 5, 80), lift('Dips', 3, 10, null, '')] }),
      session('typed by hand', 14, { readBy: 'manual', stations: [lift('Squat', 5, 5, 80)] }),
      session('squat 5x5 @80', 15, { stations: [lift('Squat', 5, 5, 80)] }),
    ]
    const { cases, skipped } = casesFromLog(log)
    expect(cases.map((c) => c.text)).toEqual(['squat 5x5 @80'])
    // The sample is not the person's; the others are theirs but cannot be checked.
    expect(skipped).toBe(4)
  })

  it('gives each line the weights known before it, as the app had them when it was typed', () => {
    const log = [
      session('squat 5x5 @80', 10, { stations: [lift('Squat', 5, 5, 80)] }),
      session('squat 5x5', 12, { stations: [lift('Squat', 5, 5, 80)] }),
      session('squat 5x5 @90', 14, { stations: [lift('Squat', 5, 5, 90)] }),
    ]
    const { cases } = casesFromLog(log)
    expect(cases[0].lastWeights).toEqual({})
    expect(cases[1].lastWeights).toEqual({ Squat: 80 })
    expect(cases[2].lastWeights).toEqual({ Squat: 80 })
  })
})

describe('checking the reader', () => {
  const cases = casesFromLog([
    session('bench 4x8 @60', 20, { stations: [lift('Bench press', 4, 8, 60)] }),
    session('ran 30 min', 21, { line: 'cardio', classes: [run(30)] }),
  ]).cases

  it('reads every line on the path asked for and marks each against what was saved', async () => {
    const asked: string[] = []
    const rows = await checkReader(cases, async (c) => {
      asked.push(c.text)
      return c.text.startsWith('bench')
        ? { reading: { lifts: [{ lift: 'bench press', sets: 4, reps: 8, kg: 60.2 }], classes: [] }, served: 'on-device', ms: 900 }
        : { reading: { lifts: [], classes: [{ name: 'Run', minutes: 25 }] }, served: 'on-device', ms: 1100 }
    })
    expect(asked).toEqual(['bench 4x8 @60', 'ran 30 min'])
    expect(rows.map((r) => r.ok)).toEqual([true, false])
  })

  it('counts a line that failed to read as a miss and goes on', async () => {
    const rows = await checkReader(cases, async (c) => {
      if (c.text.startsWith('ran')) throw new Error('network')
      return { reading: c.expect, served: 'cloud', ms: 2000 }
    })
    expect(rows.map((r) => [r.ok, r.served])).toEqual([[true, 'cloud'], [false, 'error: network']])
  })

  it('reports each line as it goes and stops when asked', async () => {
    const seen: number[] = []
    let stop = false
    const rows = await checkReader(
      cases,
      async (c) => {
        stop = true
        return { reading: c.expect, served: 'cloud', ms: 10 }
      },
      { onRow: (_r, done) => seen.push(done), stopped: () => stop },
    )
    expect(seen).toEqual([1])
    expect(rows).toHaveLength(1)
  })
})

describe('the summary', () => {
  const row = (ok: boolean, served: string, ms: number): CheckRow => ({
    id: 'x', text: 'x', ok, served, ms, expect: { lifts: [], classes: [] }, got: { lifts: [], classes: [] },
  })

  it('counts exact matches, the median time, and how many were answered where asked', () => {
    const s = summarise([row(true, 'on-device', 900), row(true, 'on-device', 1500), row(false, 'cloud', 4000), row(false, 'error: x', 0)], 'device')
    expect(s).toMatchObject({ passed: 2, total: 4, medianMs: 1500, onPath: 2, errors: 1 })
  })

  it('reports no median when nothing was timed', () => {
    expect(summarise([], 'cloud')).toMatchObject({ passed: 0, total: 0, medianMs: null, onPath: 0 })
  })
})
