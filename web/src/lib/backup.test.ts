import { describe, expect, it } from 'vitest'
import { afterSending, backupOn, changes, fingerprint, loadSent, ownSessions, ownSuggestions, reportForCloud, saveSent, sessionForCloud, setBackupOn } from './backup'
import type { Session, Suggestion } from './model'

const kv = () => {
  const data = new Map<string, string>()
  return { getItem: (k: string) => data.get(k) ?? null, setItem: (k: string, v: string) => void data.set(k, v) }
}

const session = (id: string, extra: Partial<Session> = {}): Session => ({
  id,
  at: '2026-11-22T10:00:00.000Z',
  words: 'bench 4x8 @60',
  line: 'strength',
  stations: [{ source: 'bench 4x8 @60', name: 'Bench press', group: 'push', sets: 4, reps: 8, seconds: null, kg: 60, guess: [] }],
  classes: [],
  readBy: 'rules',
  ...extra,
})

describe('the cloud copy is off until it is turned on', () => {
  it('remembers the choice', () => {
    const store = kv()
    expect(backupOn(store)).toBe(false)
    setBackupOn(store, true)
    expect(backupOn(store)).toBe(true)
    setBackupOn(store, false)
    expect(backupOn(store)).toBe(false)
  })
})

describe('what is copied', () => {
  it('never holds anything about the body, even from a session saved before notes were kept apart', () => {
    const old = session('s1', {
      words: 'squat 5x5 @80 left knee felt twingy, weighed 72.4, badminton 1 hr shoulder sore',
      stations: [{ source: 'squat 5x5 @80 left knee felt twingy', name: 'Squat', group: 'legs', sets: 5, reps: 5, seconds: null, kg: 80, guess: [] }],
      classes: [{ source: 'badminton 1 hr shoulder sore', name: 'Badminton', minutes: 60, line: 'sport' }],
    })
    const copy = sessionForCloud(old)
    expect(JSON.stringify(copy)).not.toMatch(/knee|twingy|weighed|72\.4|shoulder|sore/i)
    expect(copy.words).toBe('squat 5x5 @80, badminton 1 hr')
    expect(copy.stations[0]).toMatchObject({ source: 'squat 5x5 @80', name: 'Squat', kg: 80 })
    expect(copy.classes[0]).toMatchObject({ source: 'badminton 1 hr', minutes: 60 })
  })

  it('has no undefined values, which Firestore refuses', () => {
    const copy = sessionForCloud(session('s1', { sample: undefined }))
    expect(Object.values(copy).includes(undefined)).toBe(false)
    expect('sample' in copy).toBe(false)
  })

  it('leaves sample data out', () => {
    expect(ownSessions([session('a'), session('b', { sample: true })]).map((s) => s.id)).toEqual(['a'])
    const sg = (id: string, servedBy: Suggestion['servedBy']): Suggestion => ({ id, forDay: '2026-11-23', at: '', servedBy, line: 'strength', lifts: [], why: '' })
    expect(ownSuggestions([sg('a', 'cloud'), sg('b', 'sample')]).map((s) => s.id)).toEqual(['a'])
  })

  it('cleans what a report says the model was given', () => {
    const r = reportForCloud({ id: 'r1', at: '', kind: 'reading', reason: 'wrong', input: 'deadlift 5x5 @120 lower back was sore', output: 'Deadlift 5 × 5', served: 'cloud' })
    expect(r.input).toBe('deadlift 5x5 @120')
  })
})

describe('working out what changed since the last copy', () => {
  it('sends everything the first time, then only what is new, changed or gone', () => {
    const a = session('a')
    const b = session('b')
    let sent: Record<string, string> = {}
    const first = changes(sent, [a, b])
    expect(first.put.map((s) => s.id)).toEqual(['a', 'b'])
    expect(first.remove).toEqual([])
    sent = afterSending(sent, first)

    expect(changes(sent, [a, b])).toEqual({ put: [], remove: [] })

    const b2 = { ...b, words: 'bench 4x8 @62.5' }
    const c = session('c')
    const second = changes(sent, [b2, c])
    expect(second.put.map((s) => s.id)).toEqual(['b', 'c'])
    expect(second.remove).toEqual(['a'])
    sent = afterSending(sent, second)
    expect(Object.keys(sent).sort()).toEqual(['b', 'c'])
    expect(changes(sent, [b2, c])).toEqual({ put: [], remove: [] })
  })

  it('keeps the fingerprints between visits', () => {
    const store = kv()
    expect(loadSent(store)).toEqual({ sessions: {}, suggestions: {}, plans: {} })
    saveSent(store, { sessions: { a: fingerprint(session('a')) }, suggestions: {}, plans: {} })
    expect(loadSent(store).sessions.a).toBe(fingerprint(session('a')))
  })
})
