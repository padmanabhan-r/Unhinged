import { describe, expect, it } from 'vitest'
import { isBusy, onceMoreIfBusy } from './retry'

// The cloud model sometimes refuses a request because it is busy, and the same request works seconds later.
const busy = new Error('[500 ] INTERNAL This model is currently experiencing high demand. Spikes in demand are usually temporary. Please try again later.')

describe('a busy cloud', () => {
  it('is told apart from a refusal that waiting a moment will not fix', () => {
    expect(isBusy(busy)).toBe(true)
    expect(isBusy(new Error('[503 ] UNAVAILABLE The model is overloaded.'))).toBe(true)
    expect(isBusy(new Error('[429 ] RESOURCE_EXHAUSTED You exceeded your current quota. Please try again later.'))).toBe(false)
    expect(isBusy(new Error('[401 ] Firebase App Check token is invalid.'))).toBe(false)
    expect(isBusy(new Error('network: the cloud took too long'))).toBe(false)
  })

  it('is asked once more after a pause, and the second answer is used', async () => {
    let calls = 0
    const answer = await onceMoreIfBusy(async () => {
      calls++
      if (calls === 1) throw busy
      return 'plan'
    }, 0)
    expect(answer).toBe('plan')
    expect(calls).toBe(2)
  })

  it('is asked only once more, and any other failure is not repeated', async () => {
    let calls = 0
    await expect(onceMoreIfBusy(async () => { calls++; throw busy }, 0)).rejects.toBe(busy)
    expect(calls).toBe(2)
    calls = 0
    const quota = new Error('[429 ] quota')
    await expect(onceMoreIfBusy(async () => { calls++; throw quota }, 0)).rejects.toBe(quota)
    expect(calls).toBe(1)
  })
})
