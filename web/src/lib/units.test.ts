import { afterEach, describe, expect, it } from 'vitest'
import { readModelAnswer } from './modelReader'
import { readLine } from './parse'
import { fmtWeight, fmtWeightWithUnit, loadWeightUnit, setWeightUnit, toKg, unitForLocale, weightValue } from './units'

const lift = (r: ReturnType<typeof readLine>[number] | undefined) => (r?.kind === 'lift' ? r.station : null)

describe('kilograms or pounds', () => {
  afterEach(() => setWeightUnit('kg'))

  it('starts in pounds in the United States and Canada, in kilograms elsewhere', () => {
    expect(unitForLocale('en-US')).toBe('lb')
    expect(unitForLocale('en-CA')).toBe('lb')
    expect(unitForLocale('fr-CA')).toBe('lb')
    expect(unitForLocale('en-IN')).toBe('kg')
    expect(unitForLocale('en-GB')).toBe('kg')
    expect(unitForLocale('en')).toBe('kg')
    expect(unitForLocale(undefined)).toBe('kg')
  })

  it('needs a time zone in the region for pounds when the time zone is known', () => {
    // A phone or browser in India with English (US) as its language: kilograms.
    expect(unitForLocale('en-US', 'Asia/Kolkata')).toBe('kg')
    expect(unitForLocale('en-US', 'Europe/London')).toBe('kg')
    expect(unitForLocale('en-US', 'America/New_York')).toBe('lb')
    expect(unitForLocale('en-US', 'Pacific/Honolulu')).toBe('lb')
    expect(unitForLocale('en-CA', 'America/Toronto')).toBe('lb')
    expect(unitForLocale('en-IN', 'America/New_York')).toBe('kg')
    expect(unitForLocale('my-MM', 'Asia/Yangon')).toBe('lb')
  })

  it('keeps the unit chosen before, over the region', () => {
    expect(loadWeightUnit({ getItem: () => 'kg' }, 'en-US')).toBe('kg')
    expect(loadWeightUnit({ getItem: () => null }, 'en-US')).toBe('lb')
  })

  it('shows 135 lb as 135 lb again, and kilograms to a decimal place', () => {
    expect(fmtWeightWithUnit(toKg(135, 'lb'), 'lb')).toBe('135 lb')
    expect(fmtWeight(toKg(137.5, 'lb'), 'lb')).toBe('137.5')
    expect(fmtWeight(60, 'lb')).toBe('132.5')
    expect(fmtWeight(toKg(135, 'lb'), 'kg')).toBe('61.2')
    expect(weightValue(62.5, 'kg')).toBe(62.5)
  })

  it('reads a number with no unit in the unit in use', () => {
    setWeightUnit('lb')
    expect(lift(readLine('bench 4x8 @135')[0])?.kg).toBe(61.235)
    expect(lift(readLine('bench 135 4x8')[0])?.kg).toBe(61.235)
    setWeightUnit('kg')
    expect(lift(readLine('bench 4x8 @60')[0])?.kg).toBe(60)
  })

  it('takes a unit written with the number over the unit in use', () => {
    setWeightUnit('lb')
    expect(lift(readLine('bench 4x8 @60kg')[0])?.kg).toBe(60)
    setWeightUnit('kg')
    expect(lift(readLine('bench 4x8 @135 lbs')[0])?.kg).toBe(61.235)
    expect(lift(readLine('bench 4x8 @135 pounds')[0])?.kg).toBe(61.235)
  })

  it('reads weights per set and "for" in the unit in use', () => {
    setWeightUnit('lb')
    const per = readLine('bench 135x8, 155x6').map(lift)
    expect(per.map((s) => s && fmtWeight(s.kg!, 'lb'))).toEqual(['135', '155'])
    expect(lift(readLine('squat 225 for 5, 5, 4')[0])?.kg).toBe(toKg(225, 'lb'))
  })

  it('does not trust a small model\'s "kg" for a number written with no unit', () => {
    setWeightUnit('lb')
    const r = readModelAnswer({ intent: 'log', items: [{ kind: 'lift', name: 'Bench press', sets: 4, reps: 8, weight: 135, unit: 'kg' }] }, 'benched 135 for 4 sets of 8')
    expect(lift(r?.[0])?.kg).toBe(61.235)
  })

  it('keeps the model\'s unit for each weight when a line has both', () => {
    setWeightUnit('lb')
    const r = readModelAnswer(
      { intent: 'log', items: [{ kind: 'lift', name: 'Bench press', sets: 4, reps: 8, weight: 60, unit: 'kg' }, { kind: 'lift', name: 'Biceps curl', sets: 3, reps: 10, weight: 25, unit: 'lb' }] },
      'bench 60kg 4x8 and curls 25 lbs 3x10',
    )
    expect(r?.map((x) => lift(x)?.kg)).toEqual([60, toKg(25, 'lb')])
  })
})
