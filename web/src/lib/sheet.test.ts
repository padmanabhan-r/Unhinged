import { describe, expect, it } from 'vitest'
import { readShorthand } from './parse'
import { applyClassEdit, applyEdit, blankClass, blankStation, changedByHand, classChangedByHand, openQuestion } from './sheet'

const read = (text: string, last: Record<string, number> = {}) => readShorthand(text, (n) => last[n] ?? null)[0]

describe('applyEdit', () => {
  it('returns the reading untouched when nothing was changed', () => {
    const s = read('bench 4x8 @60')
    expect(applyEdit(s, undefined)).toBe(s)
  })

  it('changes sets, reps and weight', () => {
    expect(applyEdit(read('bench 4x8 @60'), { sets: 5, reps: 6, kg: 62.5 })).toMatchObject({ sets: 5, reps: 6, kg: 62.5 })
  })

  it('renames to a known lift and moves it to that lift\'s line', () => {
    const s = applyEdit(read('zercher carry 3x20 @40'), { name: 'squats' })
    expect(s).toMatchObject({ name: 'Squat', line: 'legs', guess: [] })
  })

  it('keeps an unknown name flagged until a line is chosen', () => {
    const unknown = applyEdit(read('bench 4x8 @60'), { name: 'sled push' })
    expect(unknown).toMatchObject({ name: 'Sled push', guess: ['lift'] })
    expect(applyEdit(read('bench 4x8 @60'), { name: 'sled push', line: 'legs' })).toMatchObject({ line: 'legs', guess: [] })
  })

  it('clears a guessed weight when it is confirmed or replaced', () => {
    const s = read('laterals 3x15', { 'Lateral raise': 8 })
    expect(s.guess).toEqual(['kg'])
    expect(applyEdit(s, { kgChecked: true })).toMatchObject({ kg: 8, guess: [] })
    expect(applyEdit(s, { kg: 10 })).toMatchObject({ kg: 10, guess: [] })
  })

  it('turns a station into a timed hold, and back', () => {
    const hold = applyEdit(read('plank 3x45'), { seconds: 45 })
    expect(hold).toMatchObject({ reps: null, seconds: 45 })
    expect(applyEdit(read('plank 3x45'), { seconds: null, reps: 12 })).toMatchObject({ reps: 12, seconds: null })
  })
})

describe('openQuestion', () => {
  it('asks about a guessed weight, a missing weight and an unknown lift', () => {
    const guessed = read('laterals 3x15', { 'Lateral raise': 8 })
    expect(openQuestion(guessed, undefined)).toBe('kg-guess')
    expect(openQuestion(read('squat 5x5'), undefined)).toBe('kg-missing')
    expect(openQuestion(read('zercher carry 3x20 @40'), undefined)).toBe('lift')
  })

  it('does not ask for a weight on a bodyweight lift', () => {
    expect(openQuestion(read('pull ups 4x8'), undefined)).toBeNull()
  })

  it('is settled once the user answers', () => {
    const s = read('squat 5x5')
    expect(openQuestion(applyEdit(s, { kgChecked: true }), { kgChecked: true })).toBeNull()
    expect(openQuestion(applyEdit(s, { kg: 80 }), { kg: 80 })).toBeNull()
    const lift = read('zercher carry 3x20 @40')
    expect(openQuestion(applyEdit(lift, { line: 'core' }), { line: 'core' })).toBeNull()
  })
})

describe('changedByHand', () => {
  it('is true for a change and false for a confirmation', () => {
    expect(changedByHand({ kgChecked: true })).toBe(false)
    expect(changedByHand({ sets: 5 })).toBe(true)
    expect(changedByHand({ kg: null })).toBe(true)
    expect(changedByHand(undefined)).toBe(false)
  })
})

describe('blankStation', () => {
  it('starts a lift added by hand with no source words', () => {
    expect(blankStation()).toMatchObject({ source: '', sets: 3, reps: 10, kg: null })
  })
})

describe('class edits', () => {
  const block = { source: 'pilates 50 min', name: 'Pilates', minutes: 50, line: 'core' as const }
  it('changes the minutes and leaves the rest', () => {
    expect(applyClassEdit(block, { minutes: 60 })).toEqual({ ...block, minutes: 60 })
    expect(applyClassEdit(block, undefined)).toBe(block)
  })
  it('renaming to a known class moves it to that class\'s line, unless a line was picked', () => {
    expect(applyClassEdit(block, { name: 'spin' })).toMatchObject({ name: 'Spin', line: 'legs' })
    expect(applyClassEdit(block, { name: 'spin', line: 'push' })).toMatchObject({ name: 'Spin', line: 'push' })
  })
  it('tells a change from no change, and starts a blank class at 45 minutes', () => {
    expect(classChangedByHand({ minutes: 60 })).toBe(true)
    expect(classChangedByHand(undefined)).toBe(false)
    expect(blankClass()).toMatchObject({ source: '', name: '', minutes: 45 })
  })
})
