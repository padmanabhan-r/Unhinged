import { describe, expect, it } from 'vitest'
import type { ClassBlock, OffRail, Station } from './model'
import { fallbackQuip, firstQuip, quipFacts, quipPrompt, tidyQuip, touchy } from './quip'

const pushups: Station = { source: '10 push-ups', name: 'Push-ups', group: 'push', sets: 1, reps: 10, seconds: null, kg: null, guess: [] }
const ride: ClassBlock = { source: 'bike 20 min', name: 'Cycling', minutes: 20, line: 'cardio' }
const beers: OffRail = { name: 'Beer', count: 3 }
const pizza: OffRail = { name: 'Pizza', count: null }

describe('the facts the line is written from', () => {
  it('names each thing and what was trained, with one ratio worked out in code', () => {
    expect(quipFacts([pushups], [], [beers])).toBe('Off the rails: Beer ×3. Trained: Push-ups 10 reps. That is 3.3 reps per beer.')
  })

  it('says when nothing was trained', () => {
    expect(quipFacts([], [], [beers])).toBe('Off the rails: Beer ×3. Trained: nothing.')
  })

  it('gives no ratio without one counted thing and some reps', () => {
    expect(quipFacts([], [ride], [pizza])).toBe('Off the rails: Pizza. Trained: Cycling 20 min.')
  })
})

describe('what the line never jokes about', () => {
  it('turns it off for illness, injury, grief, diets and the like', () => {
    for (const w of ['hospital', 'Funeral', 'sick', 'DIET', 'weight', 'pain', 'injury', 'medicine', 'therapy', 'rehab'])
      expect(touchy(`went to the ${w} then 2 coffees`)).toBe(true)
  })

  it('leaves ordinary days alone', () => {
    for (const w of ['3 beers', 'pizza', 'a late night', 'weightlifting', 'grilled cheese']) expect(touchy(w)).toBe(false)
  })
})

describe('the line written in code', () => {
  it('is the same for the same session, never empty, and names the thing', () => {
    const a = fallbackQuip([pushups], [], [beers], 'id-1')
    expect(a).toBe(fallbackQuip([pushups], [], [beers], 'id-1'))
    expect(a.length).toBeGreaterThan(10)
    expect(a).toMatch(/beers/i)
  })

  it('has a line for a day with no training too', () => {
    for (const seed of ['a', 'b', 'c', 'd']) expect(fallbackQuip([], [], [pizza], seed)).toMatch(/pizza/i)
  })
})

describe('the model’s line, tidied', () => {
  it('drops quotes and keeps two sentences at most', () => {
    expect(tidyQuip('"Three beers. Ten push-ups. The beers win. Cheers."')).toBe('Three beers. Ten push-ups.')
  })

  it('is refused when it brings in a number the facts do not have', () => {
    const facts = 'Off the rails: Donuts ×2. Trained: Bench press 24 reps. That is 12 reps per donut.'
    expect(tidyQuip('Trained: Lifts 50kg. Rest: Naps 10 hours.', facts)).toBeNull()
    expect(tidyQuip('24 reps against 2 donuts. The donuts are ahead.', facts)).toBe('24 reps against 2 donuts. The donuts are ahead.')
    expect(tidyQuip('Twelve reps a donut. Bold.', facts)).toBe('Twelve reps a donut. Bold.')
  })

  it('is refused when too long, empty or touchy', () => {
    expect(tidyQuip('x'.repeat(161))).toBeNull()
    expect(tidyQuip('   ')).toBeNull()
    expect(tidyQuip('Beer is basically medicine.')).toBeNull()
  })
})

describe('the prompt', () => {
  it('carries the facts and the rules about the person', () => {
    const p = quipPrompt('Off the rails: Beer ×3. Trained: nothing.')
    expect(p).toContain('Off the rails: Beer ×3. Trained: nothing.')
    expect(p).toMatch(/never about the person/)
    expect(p).toMatch(/15 words at most/)
  })
})

describe('whether a day gets a line', () => {
  it('gets the line written in code at once when something went off the rails', () => {
    expect(firstQuip([pushups], [], [beers], '3 beers then 10 push-ups', 's1')).toBe(fallbackQuip([pushups], [], [beers], 's1'))
  })

  it('gets none with nothing off the rails, or when the words or a thing are touchy', () => {
    expect(firstQuip([pushups], [], [], '10 push-ups', 's1')).toBeNull()
    expect(firstQuip([], [], [{ name: 'Coffee', count: 2 }], 'visited dad in hospital, 2 coffees', 's1')).toBeNull()
    expect(firstQuip([], [], [{ name: 'Painkillers', count: 2 }], 'took 2', 's1')).toBeNull()
  })

  it('gets none when a note about the body came with it', () => {
    expect(firstQuip([], [], [beers], '3 beers', 's1', true)).toBeNull()
  })
})
