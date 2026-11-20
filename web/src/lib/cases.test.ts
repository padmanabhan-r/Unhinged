import { describe, expect, it } from 'vitest'
import baseline from '../../../shared/rules-passing.json'
import doc from '../../../shared/shorthand-cases.json'
import { readLine } from './parse'
import { matches, score, type Case, type Reading } from './score'

const cases = doc.cases as Case[]

/** The rule-based reader's output in the shape the test set uses. */
function rules(c: Case): Reading {
  const last = c.lastWeights ?? {}
  const read = readLine(c.text, (name) => last[name] ?? null)
  return {
    lifts: read.flatMap((r) =>
      r.kind === 'lift'
        ? [{
            lift: r.station.name,
            sets: r.station.sets,
            reps: r.station.reps ?? undefined,
            seconds: r.station.seconds ?? undefined,
            kg: r.station.kg,
          }]
        : [],
    ),
    classes: read.flatMap((r) => (r.kind === 'class' ? [{ name: r.block.name, minutes: r.block.minutes }] : [])),
  }
}

describe('shorthand test set', () => {
  it('has unique ids and a category for every case', () => {
    expect(new Set(cases.map((c) => c.id)).size).toBe(cases.length)
    expect(cases.every((c) => c.category && c.text)).toBe(true)
  })

  it('the rule-based reader reads every clean line', () => {
    for (const c of cases.filter((c) => c.category === 'clean')) {
      expect(matches(c.expect, rules(c)), c.id + ': ' + c.text).toBe(true)
    }
  })

  it('reads exactly the lines in the shared baseline, the same ones the Android reader must read', () => {
    const passing = cases.filter((c) => matches(c.expect, rules(c))).map((c) => c.id)
    expect(passing).toEqual(baseline.ids)
  })

  it('reports the rule-based reader score across the whole set', async () => {
    const s = await score(cases, rules)
    const rows = Object.entries(s.byCategory).map(([k, v]) => `${k} ${v.passed}/${v.total}`)
    console.log(`rule-based reader: ${s.passed}/${s.total} | ${rows.join(' | ')}`)
    // A floor, so a change to the reader cannot quietly make it worse.
    expect(s.passed).toBeGreaterThanOrEqual(FLOOR)
  })
})

const FLOOR = 21
