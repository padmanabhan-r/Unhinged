import { describe, expect, it } from 'vitest'
import doc from '../../../shared/model-misses.json'
import { readModelAnswer } from './modelReader'

// Answers the on-device model really gave (reader check, 27 Nov 2026), checked against the rules in code.
// Kept in step with android/.../core/ModelMissesTest.kt.
const fill = (i: Record<string, unknown>) => i

function shape(r: ReturnType<typeof readModelAnswer>) {
  if (r === null) return null
  return {
    lifts: r.flatMap((x) => (x.kind === 'lift' ? [{ lift: x.station.name, sets: x.station.sets, ...(x.station.reps !== null ? { reps: x.station.reps } : {}), kg: x.station.kg }] : [])),
    classes: r.flatMap((x) => (x.kind === 'class' ? [{ name: x.block.name, minutes: x.block.minutes }] : [])),
    ...(r.some((x) => x.kind === 'other') ? { other: r.flatMap((x) => (x.kind === 'other' ? [`${x.item.name} ${x.item.count}`] : [])) } : {}),
  }
}

describe('model answers checked against the rules', () => {
  for (const c of doc.cases) {
    it(`${c.id}: ${c.text.slice(0, 60)}`, () => {
      const got = shape(readModelAnswer({ intent: c.intent, items: c.items.map(fill) }, c.text))
      expect(got).toEqual(c.expect)
    })
  }
  it('never shows a number the model left out as "undefined"', () => {
    const r = readModelAnswer({ intent: 'log', items: [{ kind: 'lift', name: 'Overhead press', sets: 3, weight: 30, unit: 'kg' }] }, 'three by ten overhead press thirty kilos')
    expect(r?.[0].kind === 'lift' && r[0].station.reps).toBeNull()
  })
})
