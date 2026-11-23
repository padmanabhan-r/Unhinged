import { describe, expect, it } from 'vitest'
import type { Session } from './model'
import { localStorageFor, privateStorageFor, type KeyValue } from './storage'

function memory(seed: Record<string, string> = {}): KeyValue & { data: Record<string, string> } {
  const data = { ...seed }
  return { data, getItem: (k) => data[k] ?? null, setItem: (k, v) => void (data[k] = v) }
}

const session = (id: string): Session => ({
  id,
  at: '2026-11-20T10:00:00.000Z',
  words: 'bench 4x8 @60',
  line: 'strength',
  stations: [{ source: 'bench 4x8 @60', name: 'Bench press', group: 'push', sets: 4, reps: 8, seconds: null, kg: 60, guess: [] }],
  classes: [],
  readBy: 'rules',
})

describe('local storage', () => {
  it('saves a session and loads it again from the same place', async () => {
    const kv = memory()
    await localStorageFor(kv).sessions.put(session('a'))
    expect(localStorageFor(kv).sessions.current()).toEqual([{ ...session('a'), changedAt: expect.any(String) }])
  })

  it('stamps each write with when it was made, and leaves records applied from the account as they came', async () => {
    const { sessions } = localStorageFor(memory())
    await sessions.put(session('a'))
    expect(Date.parse(sessions.current()[0].changedAt ?? '')).not.toBeNaN()
    const fromAccount = { ...session('b'), changedAt: '2026-11-21T10:00:00.000Z' }
    sessions.apply([fromAccount], ['a'])
    expect(sessions.current()).toEqual([fromAccount])
  })

  it('tells subscribers once for a whole apply', () => {
    const { sessions } = localStorageFor(memory())
    let calls = 0
    sessions.subscribe(() => calls++)
    sessions.apply([session('a'), session('b')], [])
    sessions.apply([], [])
    expect(calls).toBe(1)
  })

  it('replaces a session with the same id and removes one by id', async () => {
    const { sessions } = localStorageFor(memory())
    await sessions.put(session('a'))
    await sessions.put(session('b'))
    await sessions.put({ ...session('a'), words: 'edited' })
    expect(sessions.current().map((s) => [s.id, s.words])).toEqual([['a', 'edited'], ['b', 'bench 4x8 @60']])
    await sessions.remove('a')
    expect(sessions.current().map((s) => s.id)).toEqual(['b'])
  })

  it('tells subscribers about each change, and returns the same array when nothing changed', async () => {
    const { sessions } = localStorageFor(memory())
    let calls = 0
    const stop = sessions.subscribe(() => calls++)
    const before = sessions.current()
    expect(sessions.current()).toBe(before)
    await sessions.put(session('a'))
    await sessions.remove('missing')
    expect(calls).toBe(1)
    expect(sessions.current()).not.toBe(before)
    stop()
    await sessions.put(session('b'))
    expect(calls).toBe(1)
  })

  it('reads sessions saved by earlier builds, whose lines were parts of the body', () => {
    const old = [
      { id: 'x', at: '2026-11-18T10:00:00.000Z', words: 'squat 5x5 @80', line: 'legs',
        stations: [{ source: 'squat 5x5 @80', name: 'Squat', line: 'legs', sets: 5, reps: 5, kg: 80, guess: [] }] },
      { id: 'y', at: '2026-11-19T10:00:00.000Z', words: 'ran 5k in 28 min, zercher carry 2x20', line: 'legs',
        stations: [{ source: 'zercher carry 2x20', name: 'Zercher carry', line: 'core', sets: 2, reps: 20, seconds: null, kg: null, guess: ['lift'] }],
        classes: [{ source: 'ran 5k in 28 min', name: 'Run', minutes: 28, line: 'legs' }] },
    ]
    const [x, y] = localStorageFor(memory({ 'unhinged.sessions.v1': JSON.stringify(old) })).sessions.current()
    expect(x).toMatchObject({ line: 'strength', classes: [], readBy: 'rules', stations: [{ group: 'legs', reps: 5, seconds: null }] })
    expect(x.stations[0]).not.toHaveProperty('line')
    expect(y).toMatchObject({ line: 'cardio', stations: [{ group: 'core', guess: [] }], classes: [{ name: 'Run', line: 'cardio' }] })
  })

  it('survives unreadable stored data', () => {
    expect(localStorageFor(memory({ 'unhinged.sessions.v1': 'not json' })).sessions.current()).toEqual([])
  })

  it('keeps body notes under their own key, apart from everything that may sync', async () => {
    const kv = memory()
    await privateStorageFor(kv).bodyNotes.put({
      id: 'n', at: '2026-11-20T10:00:00.000Z', words: 'left knee sore', weightKg: null,
      niggles: [{ area: 'left knee', note: 'sore' }], feel: null, readBy: 'manual',
    })
    expect(Object.keys(kv.data)).toEqual(['unhinged.private.bodynotes.v1'])
    expect(localStorageFor(kv).sessions.current()).toEqual([])
  })
})
