import { describe, expect, it } from 'vitest'
import doc from '../../../shared/shorthand-cases.json'
import { readShorthand } from './parse'
import { matches, score, type Case, type Reading } from './score'

const cases = doc.cases as Case[]

/** The rule-based reader's output in the shape the test set uses. */
function rules(c: Case): Reading {
  const last = c.lastWeights ?? {}
  const stations = readShorthand(c.text, (name) => last[name] ?? null)
  return {
    lifts: stations.map((s) => ({
      lift: s.name,
      sets: s.sets,
      reps: s.reps ?? undefined,
      seconds: s.seconds ?? undefined,
      kg: s.kg,
    })),
    classes: [],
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

  it('reports the rule-based reader score across the whole set', async () => {
    const s = await score(cases, rules)
    const rows = Object.entries(s.byCategory).map(([k, v]) => `${k} ${v.passed}/${v.total}`)
    console.log(`rule-based reader: ${s.passed}/${s.total} | ${rows.join(' | ')}`)
    // A floor, so a change to the reader cannot quietly make it worse.
    expect(s.passed).toBeGreaterThanOrEqual(FLOOR)
  })
})

const FLOOR = 16
