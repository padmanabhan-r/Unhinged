import { describe, expect, it } from 'vitest'
import { isSampleSession, isSampleSuggestion, sampleSessions, sampleSuggestion } from './sample'
import { newBests, usual } from './depth'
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
  it('is all in the past, eight weeks of it, ending with a run this morning', () => {
    for (const s of sessions) expect(new Date(s.at).getTime()).toBeLessThan(NOW.getTime())
    const today = sessions.filter((s) => dayKey(new Date(s.at)) === dayKey(NOW))
    expect(today.map((s) => s.words)).toEqual(['ran 5k in 27 min'])
    const oldest = Math.min(...sessions.map((s) => new Date(s.at).getTime()))
    expect((NOW.getTime() - oldest) / 864e5).toBeGreaterThan(50)
    expect(sessions.length).toBeGreaterThanOrEqual(30)
  })
  it('keeps the run before now when sample data is taken before seven', () => {
    const early = new Date(2026, 10, 20, 6, 0)
    for (const s of sampleSessions(early)) expect(new Date(s.at).getTime()).toBeLessThan(early.getTime())
  })
  it('has a usual week and new bests in the last fortnight', () => {
    expect(usual(sessions, NOW)).not.toBeNull()
    const recent = sessions.filter((s) => NOW.getTime() - new Date(s.at).getTime() < 14 * 864e5)
    expect(recent.flatMap((s) => newBests(s, sessions))).toEqual(expect.arrayContaining(['Bench press', 'Squat']))
  })
  it('reads every line fully, with no guesses left open', () => {
    for (const s of sessions) {
      expect(s.stations.length + s.classes.length, s.words).toBeGreaterThan(0)
      expect(s.stations.flatMap((st) => st.guess), s.words).toEqual([])
    }
  })
  it('gives Plan a session to show for tomorrow', () => {
    expect(todayView([suggestion], sessions, NOW)).toMatchObject({ kind: 'plan', when: 'tomorrow' })
  })
  it('has unique ids, so it can be added twice without doubling', () => {
    expect(new Set(sessions.map((s) => s.id)).size).toBe(sessions.length)
  })
})
