import { describe, expect, it } from 'vitest'
import { isSampleSession, isSampleSuggestion, sampleSessions, sampleSuggestion } from './sample'
import { todayView } from './today'
import { dayKey } from './week'

const NOW = new Date(2026, 10, 20, 12)

describe('sample data', () => {
  const sessions = sampleSessions(NOW)
  const suggestion = sampleSuggestion(NOW)

  it('marks every record as sample', () => {
    expect(sessions.every(isSampleSession)).toBe(true)
    expect(isSampleSuggestion(suggestion)).toBe(true)
  })
  it('is all in the past, with nothing logged today', () => {
    for (const s of sessions) {
      expect(new Date(s.at).getTime()).toBeLessThan(NOW.getTime())
      expect(dayKey(new Date(s.at))).not.toBe(dayKey(NOW))
    }
  })
  it('reads every line fully, with no guesses left open', () => {
    for (const s of sessions) {
      expect(s.stations.length + s.classes.length, s.words).toBeGreaterThan(0)
      expect(s.stations.flatMap((st) => st.guess), s.words).toEqual([])
    }
  })
  it('gives Today a session to show', () => {
    expect(todayView([suggestion], sessions, NOW)).toMatchObject({ kind: 'plan', when: 'today' })
  })
  it('has unique ids, so it can be added twice without doubling', () => {
    expect(new Set(sessions.map((s) => s.id)).size).toBe(sessions.length)
  })
})
