import { describe, expect, it } from 'vitest'
import type { BodyNote, Plan, Session } from './model'
import { addReply, coachContext, limitsFrom, planDiff, toCoachReply, type CoachTurn } from './coach'
import { activeNiggles } from './bodyNotes'
import { digest } from './tomorrow'
import { readLine, sessionLine } from './parse'

const NOW = new Date(2026, 10, 25, 9)
const lift = (name: string, sets: number, reps: number) => ({ name, group: null, sets, reps, seconds: null, kg: null })
const plan = (days: Array<[string, Array<[string, number, number]>]>): Plan => ({
  id: 'p1', at: '2026-11-20T00:00:00.000Z', title: 'PPL', from: 'pdf',
  days: days.map(([name, lifts]) => ({ name, lifts: lifts.map(([n, s, r]) => lift(n, s, r)) })),
})
const legs = plan([['Saturday Legs', [['Goblet squat', 3, 15], ['Romanian deadlift', 3, 12], ['Leg curl', 3, 12]]]])

describe('what changed in the plan, worked out in code', () => {
  it('names a swap, a change in sets or reps, an addition and a removal', () => {
    const after = plan([['Saturday Legs', [['Leg press', 3, 15], ['Romanian deadlift', 4, 10]]]])
    expect(planDiff(legs, after)).toEqual([
      'Saturday Legs: Goblet squat → Leg press 3 × 15',
      'Saturday Legs: Leg curl removed',
      'Saturday Legs: Romanian deadlift 3 × 12 → 4 × 10',
    ])
  })
  it('does not count a name the model only tidied as a change', () => {
    const before = plan([['Saturday Legs', [['Superset: Skull crusher', 3, 12]]]])
    const after = plan([['Saturday Legs', [['Skull crusher', 3, 12]]]])
    expect(planDiff(before, after)).toEqual([])
  })
  it('is nothing when nothing changed, and a new plan when there was none', () => {
    expect(planDiff(legs, legs)).toEqual([])
    expect(planDiff(null, legs)).toEqual(['A new plan, PPL: 1 day'])
  })
})

describe('the coach’s answer', () => {
  it('keeps the words, and turns a revised plan into a proposal with its changes', () => {
    const r = toCoachReply(
      { reply: 'Leg press loads your quads without your spine.', plan: { title: 'PPL', days: [{ name: 'Saturday Legs', lifts: [{ name: 'leg press', sets: 3, reps: 15, seconds: null }, { name: 'Romanian deadlift', sets: 3, reps: 12, seconds: null }, { name: 'Leg curl', sets: 3, reps: 12, seconds: null }] }] } },
      legs, NOW, 'p2',
    )!
    expect(r.text).toBe('Leg press loads your quads without your spine.')
    expect(r.proposal?.changes).toEqual(['Saturday Legs: Goblet squat → Leg press 3 × 15'])
    expect(r.proposal?.plan).toMatchObject({ id: 'p2', from: 'coach' })
  })
  it('has no proposal when the plan did not change or none was sent', () => {
    expect(toCoachReply({ reply: 'Yes, keep the curls.', plan: null }, legs, NOW, 'x')?.proposal).toBeNull()
    expect(toCoachReply({ reply: 'Same plan.', plan: { title: 'PPL', days: [{ name: 'Saturday Legs', lifts: [{ name: 'Goblet squat', sets: 3, reps: 15, seconds: null }, { name: 'Romanian deadlift', sets: 3, reps: 12, seconds: null }, { name: 'Leg curl', sets: 3, reps: 12, seconds: null }] }] } }, legs, NOW, 'x')?.proposal).toBeNull()
    expect(toCoachReply({ plan: null }, legs, NOW, 'x')).toBeNull()
  })
})

describe('what the coach is told', () => {
  const note: BodyNote = { id: 'n1', at: '2026-11-24T08:00:00.000Z', words: 'lower back twingy after deadlifts, sciatica again', weightKg: null, feel: null, readBy: 'rules', niggles: [{ area: 'lower back', note: 'twingy after deadlifts, sciatica again' }, { area: 'knee', side: 'left', note: 'clicky' }] }
  const limits = limitsFrom(activeNiggles([note], NOW))
  it('offers limits made from the part of the body and the side only', () => {
    expect(limits.map((l) => l.text)).toEqual(['Lower back: go easy', 'Left knee: go easy'])
  })
  it('includes the plan, the counts and only the limits shared, never the words of a note', () => {
    const on = (d: number, w: string): Session => { const r = readLine(w); const st = r.flatMap((x) => (x.kind === 'lift' ? [x.station] : [])); const cl = r.flatMap((x) => (x.kind === 'class' ? [x.block] : [])); return { id: w, at: new Date(2026, 10, 25 - d, 18).toISOString(), words: w, line: sessionLine(st, cl), stations: st, classes: cl, readBy: 'rules' } }
    const c = coachContext({ plan: legs, digest: digest([on(1, 'squat 5x5 @80')], NOW), limits: [limits[0]], now: NOW })
    expect(c).toContain('Saturday Legs: Goblet squat 3x15')
    expect(c).toContain('Lower back: go easy')
    expect(c).not.toContain('Left knee')
    expect(c).not.toMatch(/twingy|sciatica|clicky/)
    expect(c).toContain('Wednesday 25 November')
    expect(c).toMatch(/never diagnose/i)
    expect(c).toMatch(/no sets or load to lifts that work that part of the body/)
  })
})

describe('an answer that arrives later', () => {
  const asked: CoachTurn[] = [
    { role: 'user', text: 'Harder legs' },
    { role: 'coach', text: 'Here you go', proposal: { plan: {} as Plan, changes: ['x'] } },
    { role: 'user', text: 'And my core?' },
  ]
  const reply: CoachTurn = { role: 'coach', text: 'Add a plank' }

  it('joins the conversation as it is now, keeping a card applied while it was thinking', () => {
    const now = asked.map((t, i) => (i === 1 ? { ...t, applied: true } : t))
    expect(addReply(now, asked, reply)).toEqual([...now, reply])
  })

  it('is dropped when the conversation was started over meanwhile', () => {
    expect(addReply([], asked, reply)).toEqual([])
    const fresh: CoachTurn[] = [{ role: 'user', text: 'Should I rest today?' }]
    expect(addReply(fresh, asked, reply)).toEqual(fresh)
  })
})
