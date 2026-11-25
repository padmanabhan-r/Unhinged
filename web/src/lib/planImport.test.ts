import { describe, expect, it } from 'vitest'
import type { Plan, Session } from './model'
import { currentPlan, IMPORT_SCHEMA, kindOf, nextPlanDay, planLines, readingNote, toPlan } from './planImport'
import { digest, planPrompt } from './tomorrow'
import ranges from '../../../shared/plan-import-ranges.json'

const now = new Date(2026, 10, 22, 12)

const answer = {
  title: '  Push Pull Legs ',
  days: [
    { name: 'Push', lifts: [{ name: 'bench', sets: 4, reps: 8, seconds: null }, { name: 'ohp', sets: 3, reps: 10, seconds: null }, { name: 'bench press', sets: 2, reps: 12, seconds: null }] },
    { name: 'Pull', lifts: [{ name: 'Pull ups', sets: 4, reps: 8, seconds: null }, { name: 'Zercher carry', sets: 3, reps: null, seconds: 30 }] },
    { name: 'Rest', lifts: [] },
    { name: '', lifts: [{ name: 'squat', sets: 5, reps: 5, seconds: null }, { name: 'plank', sets: 3, reps: null, seconds: 60 }, { name: 'nonsense', sets: 99, reps: 5, seconds: null }] },
  ],
}

describe('a plan read from a photo or a PDF', () => {
  const plan = toPlan(answer, 'photo', now, 'p1')!

  it('uses the app’s own lift names where it knows them, and keeps others as written', () => {
    expect(plan.title).toBe('Push Pull Legs')
    expect(plan.days.map((d) => d.name)).toEqual(['Push', 'Pull', 'Day 3'])
    expect(plan.days[0].lifts).toEqual([
      { name: 'Bench press', group: 'push', sets: 4, reps: 8, seconds: null, kg: null },
      { name: 'Overhead press', group: 'push', sets: 3, reps: 10, seconds: null, kg: null },
    ])
    expect(plan.days[1].lifts[1]).toEqual({ name: 'Zercher carry', group: null, sets: 3, reps: null, seconds: 30, kg: null })
  })

  it('drops a day with nothing in it and a lift that is not sensible', () => {
    expect(plan.days).toHaveLength(3)
    expect(plan.days[2].lifts.map((l) => l.name)).toEqual(['Squat', 'Plank'])
  })

  it('takes no weights from the page', () => {
    expect(plan.days.flatMap((d) => d.lifts).every((l) => l.kg === null)).toBe(true)
  })

  it('is nothing when the answer holds no plan', () => {
    expect(toPlan({ title: 'A cat', days: [] }, 'photo', now, 'x')).toBeNull()
    expect(toPlan({ title: 'x', days: [{ name: 'A', lifts: [{ name: '', sets: 3, reps: 8, seconds: null }] }] }, 'pdf', now, 'x')).toBeNull()
    expect(toPlan('no', 'photo', now, 'x')).toBeNull()
    expect(toPlan(null, 'photo', now, 'x')).toBeNull()
  })

  it('reads as one line a day', () => {
    expect(planLines(plan)).toEqual(['Push: Bench press 4x8, Overhead press 3x10', 'Pull: Pull-ups 4x8, Zercher carry 3x30s', 'Day 3: Squat 5x5, Plank 3x60s'])
  })

  it('is the newest one stored', () => {
    const older: Plan = { ...plan, id: 'old', at: new Date(2026, 9, 1).toISOString() }
    expect(currentPlan([older, plan])?.id).toBe('p1')
    expect(currentPlan([])).toBeNull()
  })
})

describe('what can be picked', () => {
  it('is a photo or a PDF of a sensible size', () => {
    expect(kindOf({ type: 'image/jpeg', name: 'plan.jpg', size: 9e6 })).toEqual({ from: 'photo' })
    expect(kindOf({ type: 'application/pdf', name: 'plan.pdf', size: 1e6 })).toEqual({ from: 'pdf' })
    expect(kindOf({ type: '', name: 'Plan.PDF', size: 1e6 })).toEqual({ from: 'pdf' })
    expect(kindOf({ type: 'application/pdf', name: 'big.pdf', size: 9e6 })).toHaveProperty('error')
    expect(kindOf({ type: 'text/plain', name: 'plan.txt', size: 10 })).toHaveProperty('error')
  })
})

describe('tomorrow’s session with a plan', () => {
  const plan = toPlan(answer, 'pdf', now, 'p1')!
  const session: Session = { id: 's', at: new Date(2026, 10, 21, 18).toISOString(), words: 'bench 4x8 @60', line: 'strength', stations: [{ source: 'bench 4x8 @60', name: 'Bench press', group: 'push', sets: 4, reps: 8, seconds: null, kg: 60, guess: [] }], classes: [], readBy: 'rules' }

  it('gives the planner the plan to follow', () => {
    const prompt = planPrompt(digest([session], now), undefined, plan)
    expect(prompt).toContain('Push: Bench press 4x8, Overhead press 3x10')
    expect(prompt).toContain('Day 3: Squat 5x5, Plank 3x60s')
    expect(prompt).toMatch(/plan/i)
  })

  it('says nothing about a plan when there is none', () => {
    expect(planPrompt(digest([session], now))).not.toMatch(/their plan/i)
  })
})

describe('rep counts the model wrote as text', () => {
  const one = (reps: unknown, sets: unknown = 3) =>
    toPlan({ title: 't', days: [{ name: 'A', lifts: [{ name: 'squat', sets, reps, seconds: null }] }] }, 'pdf', now, 'x')?.days[0].lifts[0] ?? null

  it('keeps every lift of a real answer whose reps came back as ranges, taking the top of each', () => {
    const plan = toPlan(ranges.answer, 'pdf', now, 'r1')!
    expect(plan.days.map((d) => d.lifts.length)).toEqual([8, 8, 8])
    expect(plan.days[0].lifts[0]).toMatchObject({ name: 'Flat barbell bench press', sets: 3, reps: 8 })
    expect(plan.days[1].lifts.map((l) => l.reps)).toEqual([10, 10, 12, 15, 15, 10, 12, 15])
    expect(plan.days[2].lifts[7].name).toBe('Superset: Lying dumbbell triceps extension (skull crusher)')
  })

  it('reads a number or a range however it is written', () => {
    expect(one('15')?.reps).toBe(15)
    expect(one('6–10')?.reps).toBe(10)
    expect(one('8 to 12')?.reps).toBe(12)
    expect(one('8 - 10 per leg')?.reps).toBe(10)
    expect(one(10, '3-4')?.sets).toBe(4)
  })

  it('still drops what is not a sensible number', () => {
    expect(one('lots')).toBeNull()
    expect(one('3-99')).toBeNull()
    expect(one('')).toBeNull()
  })
})

// The plan is shown a day at a time; the day tomorrow's session follows is the one shown open.
describe('the plan day tomorrow follows', () => {
  const plan = toPlan(ranges.answer, 'pdf', now, 'r1')!
  const lifts = (names: string[]) => names.map((name) => ({ name, group: null, sets: 3, reps: 10, seconds: null, kg: null }))
  it('is the day sharing the most lifts with tomorrow’s session', () => {
    expect(nextPlanDay(plan, lifts(['Face pull', 'EZ-bar curl', 'Hammer curl']))).toBe(1)
    expect(nextPlanDay(plan, lifts(['Leg press', 'Leg extension']))).toBe(2)
  })
  it('is none when nothing matches or there is no session', () => {
    expect(nextPlanDay(plan, lifts(['Run']))).toBe(-1)
    expect(nextPlanDay(plan, [])).toBe(-1)
  })
})

describe('what the wait says while a plan is read', () => {
  it('says how long it usually takes, then that it is still going, then that the cloud is slow', () => {
    expect(readingNote(0, 'pdf')).toMatch(/about ten seconds/)
    expect(readingNote(4, 'photo')).toMatch(/a few seconds/)
    expect(readingNote(15, 'pdf')).toMatch(/Still reading/)
    expect(readingNote(40, 'photo')).toMatch(/slow right now/)
  })
})

describe('the shape a plan is read into', () => {
  it('lets reps and seconds be written as text, so a range is kept rather than left empty', () => {
    const lift = IMPORT_SCHEMA.properties.days.items.properties.lifts.items.properties
    expect(lift.reps.type).toContain('string')
    expect(lift.seconds.type).toContain('string')
  })

  it('reads a range written as text as its top number', () => {
    const plan = toPlan({ title: 'PPL', days: [{ name: 'Push', lifts: [{ name: 'Bench press', sets: 3, reps: '8-10', seconds: null }] }] }, 'pdf', new Date(), 'p')
    expect(plan?.days[0].lifts[0]).toMatchObject({ sets: 3, reps: 10 })
  })
})
