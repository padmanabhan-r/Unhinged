import { describe, expect, it } from 'vitest'
import type { ClassBlock, OffRail, Session, Station } from './model'
import { fallbackQuip, firstQuip, lateQuip, quipFacts, quipPrompt, revisedQuip, tidyQuip, touchy } from './quip'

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
    // A ratio said as a whole number is not made up.
    const ratio = 'Off the rails: Beer ×3. Trained: 40 reps and 15 minutes of walking. That is 13.3 reps per beer.'
    expect(tidyQuip('13 reps per beer. Bold.', ratio)).toBe('13 reps per beer. Bold.')
    expect(tidyQuip('14 reps per beer.', ratio)).toBeNull()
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

describe('a model line that arrives late', () => {
  const saved: Session = { id: 's1', at: '2026-11-25T04:00:00.000Z', words: '3 beers', line: 'mobility', stations: [], classes: [], readBy: 'cloud', offRails: [beers], quip: 'code line' }

  it('lands on the session as it is now, keeping any change made meanwhile', () => {
    expect(lateQuip({ ...saved, words: '3 beers, changed' }, 'code line', 'model line')).toEqual({ ...saved, words: '3 beers, changed', quip: 'model line' })
  })

  it('is dropped when the session was deleted or its line changed', () => {
    expect(lateQuip(undefined, 'code line', 'model line')).toBeNull()
    expect(lateQuip({ ...saved, quip: 'another line' }, 'code line', 'model line')).toBeNull()
  })
})

describe('more days that are not a joke', () => {
  it('covers illness, hospitals, loss and medicine in everyday words', () => {
    for (const line of ['had the flu, 2 teas', 'visited mum in the ICU, 2 coffees', 'physiotherapy then 2 beers', 'migraine all day, pizza', 'took 2 ibuprofen', 'grandad passed away, 3 whiskies', 'covid, netflix', 'fever, 2 soups', 'headache, chips', 'A&E at midnight', 'paracetamol and tea', 'antibiotics, wine'])
      expect(touchy(line)).toBe(true)
  })
})

describe('the line written in code reads naturally', () => {
  const run: ClassBlock = { source: 'run 20 min', name: 'Run', minutes: 20, line: 'cardio' }
  const seeds = ['a', 'b', 'c', 'd', 'e', 'f']

  it('says a run as running', () => {
    for (const seed of seeds) expect(fallbackQuip([], [run], [beers], seed)).toMatch(/20 minutes of running/)
  })

  it('makes plurals the usual way', () => {
    const say = (r: OffRail) => seeds.map((seed) => fallbackQuip([], [], [r], seed)).join(' ')
    expect(say({ name: 'Glass', count: 5 })).toMatch(/5 glasses/)
    expect(say({ name: 'Whisky', count: 3 })).toMatch(/3 whiskies/)
    expect(say({ name: 'Glass of wine', count: 2 })).toMatch(/2 glasses of wine/)
    expect(say({ name: 'Beers', count: 3 })).toMatch(/3 beers/)
    expect(say({ name: 'Sandwich', count: 2 })).toMatch(/2 sandwiches/)
  })
})

describe('the line of a session that was changed', () => {
  const was: Session = { id: 's1', at: '2026-11-25T04:00:00.000Z', words: '3 beers', line: 'mobility', stations: [], classes: [], readBy: 'cloud', offRails: [beers], quip: 'the old line' }

  it('is kept when the same things are still off the rails', () => {
    expect(revisedQuip(was, [], [], [beers], '3 beers, then 10 push-ups', false)).toBe('the old line')
  })

  it('is written again when the things changed, and dropped when the day turned touchy', () => {
    expect(revisedQuip(was, [], [], [pizza], 'pizza', false)).toBe(firstQuip([], [], [pizza], 'pizza', 's1'))
    expect(revisedQuip(was, [], [], [beers], '3 beers, then the hospital', false)).toBeNull()
  })
})

describe('a lift whose amount was not said, in the line', () => {
  const bridges: Station = { source: 'glute bridges', name: 'Glute bridge', group: 'legs', sets: 0, reps: null, seconds: null, kg: null, guess: [] }
  it('is named in the facts with no number', () => {
    expect(quipFacts([bridges], [], [beers])).toBe('Off the rails: Beer ×3. Trained: Glute bridge.')
  })
  it('counts as training in the line written in code', () => {
    for (const seed of ['a', 'b', 'c']) expect(fallbackQuip([bridges], [], [beers], seed)).toMatch(/glute bridge/i)
  })
})
