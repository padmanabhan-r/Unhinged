import { describe, expect, it } from 'vitest'
import type { Session } from './model'
import { readLine, sessionLine } from './parse'
import { savedLine } from './saved'

const session = (words: string): Session => {
  const read = readLine(words)
  const stations = read.flatMap((r) => (r.kind === 'lift' ? [r.station] : []))
  const classes = read.flatMap((r) => (r.kind === 'class' ? [r.block] : []))
  return { id: 'x', at: '', words, line: sessionLine(stations, classes), stations, classes, readBy: 'rules' }
}

// Seen in a fresh-browser test: "Saved. 1 lift and 1 activity on the Cardio line." put the lift on Cardio too.
describe('the line shown after saving', () => {
  it('names the one line when everything is on it', () => {
    expect(savedLine(session('bench 4x8 @60, ohp 3x10 @30'))).toBe('2 lifts on the Strength line')
    expect(savedLine(session('pilates 50 min'))).toBe('1 activity on the Mobility line')
  })
  it('names each line when a session spans several', () => {
    expect(savedLine(session('bench 4x8 @60, 25 min run'))).toBe('1 lift on Strength and 1 activity on Cardio')
    expect(savedLine(session('squat 5x5 @80, badminton 1 hr, 20 min run'))).toBe('1 lift on Strength, 1 activity on Cardio and 1 activity on Sport')
  })
})
