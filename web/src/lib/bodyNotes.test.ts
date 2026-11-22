import { describe, expect, it } from 'vitest'
import { activeNiggles, adjust, feelIn, loads, marksFor, nigglesIn, noteFromRules, notePrompt, swapFor, weightIn, withModelReading } from './bodyNotes'
import type { BodyNote, Session, Suggestion } from './model'
import { readParts } from './parse'
import { digest, planPrompt } from './tomorrow'

const now = new Date(2026, 10, 22, 19, 0)
const daysAgo = (n: number) => new Date(2026, 10, 22 - n, 18, 0)

const note = (words: string, ago = 0, extra: Partial<BodyNote> = {}): BodyNote => ({ ...noteFromRules(words, daysAgo(ago), `n${ago}${words.length}`), ...extra })

const session = (ago: number, lifts: Array<[string, Session['stations'][number]['group'], number]>): Session => ({
  id: `s${ago}`,
  at: daysAgo(ago).toISOString(),
  words: '',
  line: 'strength',
  stations: lifts.map(([name, group, kg]) => ({ source: '', name, group, sets: 3, reps: 8, seconds: null, kg, guess: [] })),
  classes: [],
  readBy: 'rules',
})

const suggestion: Suggestion = {
  id: 'sg',
  forDay: '2026-11-23',
  at: now.toISOString(),
  servedBy: 'cloud',
  line: 'strength',
  lifts: [
    { name: 'Squat', group: 'legs', sets: 4, reps: 6, seconds: null, kg: 80 },
    { name: 'Bench press', group: 'push', sets: 3, reps: 8, seconds: null, kg: 60 },
    { name: 'Lunges', group: 'legs', sets: 3, reps: 10, seconds: null, kg: 20 },
  ],
  activities: [{ name: 'Run', minutes: 20, line: 'cardio' }],
  why: 'Legs have rested longest.',
}

describe('reading a note with plain code', () => {
  it('finds each part of the body, its side and the words about it', () => {
    expect(nigglesIn('left knee a bit sore, shoulder twingy')).toEqual([
      { area: 'knee', side: 'left', note: 'left knee a bit sore' },
      { area: 'shoulder', note: 'shoulder twingy' },
    ])
    expect(nigglesIn('lower back was tight')).toEqual([{ area: 'lower back', note: 'lower back was tight' }])
    expect(nigglesIn('felt heavy')).toEqual([])
  })

  it('reads body weight in kilograms or pounds, and how it felt', () => {
    expect(weightIn('weighed 72.4')).toBe(72.4)
    expect(weightIn('bodyweight is 160 lb')).toBe(72.6)
    expect(weightIn('felt heavy')).toBeNull()
    expect(feelIn('felt heavy, left knee sore')).toBe('felt heavy')
    expect(feelIn('left knee sore')).toBeNull()
  })

  it('keeps the words as typed', () => {
    const n = noteFromRules('felt heavy, left knee twingy', now, 'a', 's1')
    expect(n).toMatchObject({ words: 'felt heavy, left knee twingy', sessionId: 's1', feel: 'felt heavy', readBy: 'rules', weightKg: null })
    expect(n.niggles).toEqual([{ area: 'knee', side: 'left', note: 'left knee twingy' }])
  })
})

describe('the on-device model adds to a note', () => {
  const base = noteFromRules('tweaked my hammy on the last set and felt wiped', now, 'a')

  it('takes a part of the body the rules missed, in the person’s own words', () => {
    const n = withModelReading(noteFromRules('pulled something behind my thigh on the last set', now, 'b'), { niggles: [{ area: 'hamstring', side: null, note: 'pulled something behind my thigh' }], feel: null })
    expect(n.niggles).toEqual([{ area: 'hamstring', note: 'pulled something behind my thigh' }])
    expect(n.readBy).toBe('on-device')
  })

  it('never stores words the person did not write', () => {
    const n = withModelReading(noteFromRules('pulled something behind my thigh', now, 'c'), { niggles: [{ area: 'hamstring', side: null, note: 'Probable hamstring strain. Rest and see a doctor.' }], feel: 'You should stop training' })
    expect(n.niggles).toEqual([{ area: 'hamstring', note: 'pulled something behind my thigh' }])
    expect(n.feel).toBeNull()
  })

  it('ignores an area it does not know and an answer that is not in shape', () => {
    expect(withModelReading(base, { niggles: [{ area: 'spleen', side: null, note: 'x' }], feel: null }).niggles).toEqual(base.niggles)
    expect(withModelReading(base, 'nonsense')).toEqual(base)
    expect(withModelReading(base, null)).toEqual(base)
  })

  it('does not repeat what the rules already found', () => {
    const n = withModelReading(base, { niggles: [{ area: 'hamstring', side: null, note: 'tweaked my hammy' }], feel: 'felt wiped' })
    expect(n.niggles).toHaveLength(1)
  })

  it('tells the model to copy and not to advise', () => {
    expect(notePrompt('left knee sore')).toMatch(/give no advice/)
    expect(notePrompt('left knee sore').endsWith('Note: left knee sore')).toBe(true)
  })
})

describe('what is remembered', () => {
  it('keeps the newest note for each part of the body for a week', () => {
    const notes = [note('left knee sore', 9), note('left knee twingy', 2), note('shoulder tight', 1), note('felt great', 0)]
    expect(activeNiggles(notes, now).map((n) => `${n.side ?? ''} ${n.area}: ${n.note}`.trim())).toEqual(['shoulder: shoulder tight', 'left knee: left knee twingy'])
  })

  it('stops remembering a note that has eased', () => {
    expect(activeNiggles([note('left knee sore', 1, { easedAt: now.toISOString() })], now)).toEqual([])
  })
})

describe('marking tomorrow’s session on the device', () => {
  const knee = activeNiggles([note('left knee twingy', 1)], now)

  it('marks the lifts and activities a remembered note touches', () => {
    const m = marksFor(suggestion, knee)
    expect(m.lifts.map((x) => x?.area ?? null)).toEqual(['knee', null, 'knee'])
    expect(m.activities.map((x) => x?.area ?? null)).toEqual(['knee'])
    expect(marksFor(suggestion, []).lifts).toEqual([null, null, null])
  })

  it('knows which lifts load which part of the body', () => {
    expect(loads('shoulder', { name: 'Overhead press', group: 'push' })).toBe(true)
    expect(loads('shoulder', { name: 'Pull-ups', group: 'pull' })).toBe(true)
    expect(loads('shoulder', { name: 'Squat', group: 'legs' })).toBe(false)
    expect(loads('lower back', { name: 'Deadlift', group: 'pull' })).toBe(true)
    expect(loads('wrist', { name: 'Biceps curl', group: 'pull' })).toBe(true)
    expect(loads('knee', { name: 'Biceps curl', group: 'pull' })).toBe(false)
  })

  it('offers a swap from the person’s own history that the note does not touch', () => {
    const history = [session(3, [['Barbell row', 'pull', 50], ['Leg press', 'legs', 120]]), session(5, [['Biceps curl', 'pull', 12]]), session(40, [['Dips', 'push', 0]])]
    const swap = swapFor(suggestion.lifts[0], suggestion, history, knee, now)
    // Every legs lift is marked for a knee, so the swap comes from another part of the body they have trained.
    // Of those, the one that has rested longest.
    expect(swap).toEqual({ name: 'Biceps curl', group: 'pull', sets: 4, reps: 8, seconds: null, kg: 12 })
    expect(swapFor(suggestion.lifts[0], suggestion, [], knee, now)).toBeNull()
  })

  it('prefers the same part of the body when one is free', () => {
    const shoulder = activeNiggles([note('right shoulder sore', 0)], now)
    const s2: Suggestion = { ...suggestion, lifts: [{ name: 'Pull-ups', group: 'pull', sets: 3, reps: 8, seconds: null, kg: null }] }
    const history = [session(2, [['Squat', 'legs', 80], ['Biceps curl', 'pull', 12]])]
    expect(swapFor(s2.lifts[0], s2, history, shoulder, now)?.name).toBe('Biceps curl')
  })

  it('swaps or leaves out a lift and records the change', () => {
    const swapped = adjust(suggestion, 0, { name: 'Barbell row', group: 'pull', sets: 4, reps: 8, seconds: null, kg: 50 })
    expect(swapped.lifts.map((l) => l.name)).toEqual(['Barbell row', 'Bench press', 'Lunges'])
    expect(swapped.adjusted).toEqual([{ from: 'Squat', to: 'Barbell row' }])
    const left = adjust(swapped, 2, null)
    expect(left.lifts.map((l) => l.name)).toEqual(['Barbell row', 'Bench press'])
    expect(left.adjusted).toEqual([{ from: 'Squat', to: 'Barbell row' }, { from: 'Lunges', to: null }])
  })
})

describe('a note never reaches a cloud prompt', () => {
  it('is split off the line before the workout is read, and is not in the planner’s facts', () => {
    const parts = readParts('squat 5x5 @80 knee felt tight, weighed 72.4, bench 4x8 @60')
    expect(parts.map((p) => p.workout)).toEqual(['squat 5x5 @80', '', 'bench 4x8 @60'])
    expect(parts.map((p) => p.note).filter(Boolean)).toEqual(['knee felt tight', 'weighed 72.4'])
    const s: Session = { ...session(0, [['Squat', 'legs', 80]]), words: 'squat 5x5 @80 knee felt tight, weighed 72.4' }
    const prompt = planPrompt(digest([s], now))
    expect(prompt).not.toMatch(/knee|tight|72\.4|weighed/i)
  })
})
