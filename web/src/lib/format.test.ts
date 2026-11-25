import { describe, expect, it } from 'vitest'
import { fmtClassTime, fmtMinutes, fmtWork } from './format'

describe('an amount that was not said', () => {
  it('says so instead of showing a number', () => {
    expect(fmtWork({ sets: 0, reps: null, seconds: null })).toBe('Amount not known')
    expect(fmtWork({ sets: 3, reps: null, seconds: null })).toBe('3 sets')
    expect(fmtWork({ sets: 4, reps: 8, seconds: null })).toBe('4 × 8')
    expect(fmtClassTime(0)).toBe('Time not known')
    expect(fmtClassTime(45)).toBe('45 min')
  })

  it('leaves a total of no minutes as 0 min, as in the week', () => {
    expect(fmtMinutes(0)).toBe('0 min')
  })
})
