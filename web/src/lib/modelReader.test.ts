import { describe, expect, it } from 'vitest'
import { fromModel, modelInput, parseModelText, readingPrompt, type ModelItem } from './modelReader'
import { scrubForCloud, splitNote } from './notes'

const lift = (name: string, sets: number | null, reps: number | null, weight: number | null, unit: ModelItem['unit'] = weight === null ? null : 'kg', seconds: number | null = null): ModelItem => ({
  kind: 'lift', name, sets, reps, seconds, weight, unit, minutes: null,
})

describe('fromModel', () => {
  it('turns a lift into a station under the app\'s own name and part of the body', () => {
    const r = fromModel({ items: [lift('bench', 4, 8, 60)] }, 'four sets of eight on bench at sixty')
    expect(r).toEqual([{ kind: 'lift', station: { source: 'four sets of eight on bench at sixty', name: 'Bench press', group: 'push', sets: 4, reps: 8, seconds: null, kg: 60, guess: [] } }])
  })
  it('converts pounds to kilograms, to the nearest half', () => {
    const [r] = fromModel({ items: [lift('Bench press', 4, 8, 135, 'lb')] }, 'x')!
    expect(r.kind === 'lift' && r.station.kg).toBe(61)
  })
  it('keeps bodyweight and timed holds without a weight', () => {
    const r = fromModel({ items: [lift('push ups', 3, 20, null, 'none'), lift('plank', 3, null, null, null, 45)] }, 'x')!
    expect(r.map((x) => x.kind === 'lift' && [x.station.name, x.station.reps, x.station.seconds, x.station.kg])).toEqual([
      ['Push-ups', 20, null, null],
      ['Plank', null, 45, null],
    ])
  })
  it('merges identical sets in a row and keeps the ones that differ', () => {
    const r = fromModel({ items: [lift('Squat', 1, 5, 100), lift('Squat', 1, 5, 100), lift('Squat', 1, 4, 100)] }, 'x')!
    expect(r.map((x) => x.kind === 'lift' && [x.station.sets, x.station.reps])).toEqual([[2, 5], [1, 4]])
  })
  it('reads an activity onto its line', () => {
    const r = fromModel({ items: [{ kind: 'activity', name: 'badminton', sets: null, reps: null, seconds: null, weight: null, unit: null, minutes: 60 }] }, 'x')
    expect(r).toEqual([{ kind: 'class', block: { source: 'x', name: 'Badminton', minutes: 60, line: 'sport' } }])
  })
  it('drops what does not fit, and gives nothing rather than a bad reading', () => {
    expect(fromModel({ items: [lift('Bench press', 4, 0, 60), lift('Squat', 99, 5, 80), lift('', 3, 10, 20)] }, 'x')).toBeNull()
    expect(fromModel({ items: [lift('Deadlift', 3, 5, 900)] }, 'x')).toBeNull()
    expect(fromModel('nonsense', 'x')).toBeNull()
    expect(fromModel({}, 'x')).toBeNull()
  })
})

describe('parseModelText', () => {
  it('reads JSON with or without a code fence', () => {
    expect(parseModelText('{"items":[]}')).toEqual({ items: [] })
    expect(parseModelText('```json\n{"items":[]}\n```')).toEqual({ items: [] })
    expect(parseModelText('not json')).toBeNull()
  })
})

describe('body notes never reach the model', () => {
  it('splits a note off the workout', () => {
    expect(splitNote('bench 4x8 @60 felt heavy')).toEqual({ workout: 'bench 4x8 @60', note: 'felt heavy' })
    expect(splitNote('shoulder twingy')).toEqual({ workout: '', note: 'shoulder twingy' })
    expect(splitNote('left knee a bit sore')).toEqual({ workout: '', note: 'left knee a bit sore' })
    expect(splitNote('squat 5x5 @80 knee felt tight')).toEqual({ workout: 'squat 5x5 @80', note: 'knee felt tight' })
    expect(splitNote('shoulder press 3x10 @30')).toEqual({ workout: 'shoulder press 3x10 @30', note: '' })
  })
  it('scrubs a whole line before it may go to the cloud', () => {
    expect(scrubForCloud('bench 4x8 @60 felt heavy, shoulder twingy')).toBe('bench 4x8 @60')
    expect(modelInput('deadlift 3x5 @120 back was sore after')).toBe('deadlift 3x5 @120')
  })
  it('puts the entry last in the prompt, after the instructions', () => {
    expect(readingPrompt('dedlift 3x5 @110').endsWith('Entry: dedlift 3x5 @110')).toBe(true)
  })
})

describe('the whole-line reader', () => {
  it('says what the line is for', async () => {
    const { intentOf } = await import('./modelReader')
    expect(intentOf({ intent: 'log', items: [] })).toBe('log')
    expect(intentOf({ intent: 'Question', items: [] })).toBe('question')
    expect(intentOf({ items: [] })).toBeNull()
    expect(readingPrompt('x')).toContain('"intent"')
  })
  it('puts an activity the app does not know on the line the model gave it', () => {
    const act = { kind: 'activity' as const, name: 'chest workout', sets: null, reps: null, seconds: null, weight: null, unit: null, minutes: 60 }
    expect(fromModel({ items: [{ ...act, line: 'strength' }] }, 'x')).toEqual([{ kind: 'class', block: { source: 'x', name: 'Chest workout', minutes: 60, line: 'strength' } }])
    // Without a line from the model, the app asks.
    const [asked] = fromModel({ items: [act] }, 'x')!
    expect(asked.kind === 'class' && asked.block.unsure).toBe(true)
  })
  it('takes a body part on its own for a workout, not a note', () => {
    expect(splitNote('chest day felt great')).toEqual({ workout: 'chest day', note: 'felt great' })
    expect(splitNote('back and biceps 45 min')).toEqual({ workout: 'back and biceps 45 min', note: '' })
    expect(splitNote('weighted pull ups 3x8 @10')).toEqual({ workout: 'weighted pull ups 3x8 @10', note: '' })
    expect(splitNote('left knee')).toEqual({ workout: '', note: 'left knee' })
    expect(splitNote('my lower back was sore')).toEqual({ workout: '', note: 'my lower back was sore' })
    expect(splitNote('squats hurt my knee')).toEqual({ workout: 'squats', note: 'hurt my knee' })
    expect(splitNote('shoulder twingy')).toEqual({ workout: '', note: 'shoulder twingy' })
  })
  it('fills a lift with no weight said from last time, as a guess to confirm', () => {
    const r = fromModel({ items: [lift('laterals', 3, 15, null), lift('push ups', 3, 20, null, 'none')] }, 'x', {}, (n) => (n === 'Lateral raise' ? 8 : null))!
    expect(r.map((x) => x.kind === 'lift' && [x.station.kg, x.station.guess])).toEqual([[8, ['kg']], [null, []]])
  })
  it('takes a number for a weight whatever unit came with it, and asks about an activity with no time', async () => {
    const { untimed } = await import('./modelReader')
    const [r] = fromModel({ items: [lift('Squat', 5, 5, 80, 'none')] }, 'x')!
    expect(r.kind === 'lift' && r.station.kg).toBe(80)
    const json = { intent: 'log', items: [{ kind: 'activity', name: '5k run', sets: null, reps: null, seconds: null, weight: null, unit: null, minutes: null, line: 'cardio' }] }
    expect(untimed(json)).toEqual(['5k run'])
    expect(fromModel(json, 'x')).toBeNull()
  })
})
