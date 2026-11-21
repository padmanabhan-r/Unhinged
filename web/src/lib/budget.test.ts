import { describe, expect, it } from 'vitest'
import { CACHE_SIZE, CLOUD_CALLS_PER_DAY, cacheReading, cachedReading, cloudCallsLeft, spendCloudCall, type KV } from './budget'

const memory = (): KV => {
  const m = new Map<string, string>()
  return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v) }
}

describe('daily cloud share', () => {
  it('counts down through the day and starts again the next', () => {
    const kv = memory()
    const day = new Date(2026, 10, 21, 9)
    expect(cloudCallsLeft(kv, day)).toBe(CLOUD_CALLS_PER_DAY)
    for (let i = 0; i < CLOUD_CALLS_PER_DAY + 3; i++) spendCloudCall(kv, day)
    expect(cloudCallsLeft(kv, day)).toBe(0)
    expect(cloudCallsLeft(kv, new Date(2026, 10, 22, 0, 1))).toBe(CLOUD_CALLS_PER_DAY)
  })

  it('survives storage that throws', () => {
    const kv: KV = { getItem: () => { throw new Error('blocked') }, setItem: () => { throw new Error('blocked') } }
    expect(cloudCallsLeft(kv)).toBe(CLOUD_CALLS_PER_DAY)
    expect(() => spendCloudCall(kv)).not.toThrow()
  })
})

describe('reading cache', () => {
  it('reuses a reading for the same line, however it is spaced or capitalised', () => {
    const kv = memory()
    cacheReading(kv, 'Three by ten  overhead press', { json: { items: [1] }, served: 'cloud' })
    expect(cachedReading(kv, 'three by ten overhead press ')).toEqual({ json: { items: [1] }, served: 'cloud' })
    expect(cachedReading(kv, 'three by ten bench')).toBeNull()
  })

  it('keeps only the newest readings', () => {
    const kv = memory()
    for (let i = 0; i <= CACHE_SIZE; i++) cacheReading(kv, `line ${i}`, { json: i, served: 'on-device' })
    expect(cachedReading(kv, 'line 0')).toBeNull()
    expect(cachedReading(kv, `line ${CACHE_SIZE}`)?.json).toBe(CACHE_SIZE)
  })
})
