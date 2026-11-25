import { describe, expect, it } from 'vitest'
import type { Session, Suggestion } from './model'
import { draftDay, fromSheet, toClass, todayView, toStation } from './today'

const NOW = new Date(2026, 10, 20, 12)
const suggestion = (id: string, forDay: string, at = '2026-11-19T15:30:00.000Z'): Suggestion => ({
  id, forDay, at, servedBy: 'cloud', line: 'strength', why: 'Back has had six days off.',
  lifts: [{ name: 'Barbell row', group: 'pull', sets: 4, reps: 10, seconds: null, kg: 50 }],
})
const session = (day: number): Session => ({
  id: 's' + day, at: new Date(2026, 10, day, 9).toISOString(), words: '', line: 'strength', readBy: 'rules', classes: [],
  stations: [{ source: 'bench 3x8', name: 'Bench press', group: 'push', sets: 3, reps: 8, seconds: null, kg: 60, guess: [] }],
})

describe('todayView', () => {
  it('shows the session written for today until something is logged', () => {
    expect(todayView([suggestion('a', '2026-11-20')], [session(18)], NOW)).toMatchObject({ kind: 'plan', when: 'today', suggestion: { id: 'a' } })
  })
  it('moves on to tomorrow once today is logged and tomorrow is written', () => {
    const v = todayView([suggestion('a', '2026-11-20'), suggestion('b', '2026-11-21')], [session(20)], NOW)
    expect(v).toMatchObject({ kind: 'plan', when: 'tomorrow', suggestion: { id: 'b' } })
  })
  it('shows what was done when today is logged and tomorrow is not written yet', () => {
    expect(todayView([suggestion('a', '2026-11-20')], [session(20)], NOW)).toMatchObject({ kind: 'done', sessions: [{ id: 's20' }] })
  })
  it('uses the newest suggestion when a day was written twice', () => {
    const v = todayView([suggestion('old', '2026-11-20', '2026-11-19T15:00:00.000Z'), suggestion('new', '2026-11-20', '2026-11-19T18:00:00.000Z')], [], NOW)
    expect(v).toMatchObject({ suggestion: { id: 'new' } })
  })
  it('ignores a suggestion for a day that has passed', () => {
    expect(todayView([suggestion('a', '2026-11-19')], [session(18)], NOW)).toEqual({ kind: 'empty', hasHistory: true })
    expect(todayView([], [], NOW)).toEqual({ kind: 'empty', hasHistory: false })
  })
  it('does not take a rest day logged today for a workout done', () => {
    const rest = { ...session(20), id: 'r', rest: true, stations: [], classes: [] }
    expect(todayView([suggestion('a', '2026-11-20')], [rest], NOW)).toMatchObject({ kind: 'plan', when: 'today', suggestion: { id: 'a' } })
  })
  it('does not take a day with only things off the rails for a workout done', () => {
    const beers = { ...session(20), id: 'b', stations: [], classes: [], offRails: [{ name: 'Beer', count: 3 }] }
    expect(todayView([suggestion('a', '2026-11-20')], [beers], NOW)).toMatchObject({ kind: 'plan', when: 'today', suggestion: { id: 'a' } })
  })
})

describe('toStation', () => {
  it('lays a planned lift on the sheet with nothing flagged', () => {
    expect(toStation({ name: 'Plank', group: 'core', sets: 3, reps: null, seconds: 45, kg: null })).toEqual({
      source: '', name: 'Plank', group: 'core', sets: 3, reps: null, seconds: 45, kg: null, guess: [],
    })
  })
})

describe('fromSheet', () => {
  const bench = toStation({ name: 'Bench press', group: 'push', sets: 4, reps: 8, seconds: null, kg: 60 })
  const ride = toClass({ name: 'Cycling', minutes: 20, line: 'cardio' })
  const at = new Date(2026, 10, 20, 12)

  it('keeps the sheet as the session for that day, set by the person', () => {
    expect(fromSheet([bench], [ride], { from: null, forDay: draftDay(at) }, at, 'x')).toEqual({
      id: 'x',
      forDay: '2026-11-21',
      at: at.toISOString(),
      servedBy: 'you',
      line: 'strength',
      lifts: [{ name: 'Bench press', group: 'push', sets: 4, reps: 8, seconds: null, kg: 60 }],
      activities: [{ name: 'Cycling', minutes: 20, line: 'cardio' }],
      why: 'Set by you.',
      adjusted: [],
    })
  })
  it('says it was edited when it started from a written session, and keeps that session’s day', () => {
    const from = { id: 'a', forDay: '2026-11-20', at: at.toISOString(), servedBy: 'cloud' as const, line: 'cardio' as const, lifts: [], why: 'Ride.' }
    expect(fromSheet([], [ride], { from, forDay: from.forDay }, at, 'y')).toMatchObject({ forDay: '2026-11-20', line: 'cardio', why: 'Edited by you.', servedBy: 'you' })
  })
  it('keeps nothing from an empty sheet', () => {
    expect(fromSheet([], [], { from: null, forDay: '2026-11-21' }, at, 'z')).toBeNull()
  })
})
