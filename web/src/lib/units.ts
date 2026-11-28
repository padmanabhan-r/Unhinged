import { useSyncExternalStore } from 'react'

// Kilograms or pounds. Every weight is stored in kilograms; the unit says how a number typed with no unit is read
// and how every weight is shown and edited. Kept in step with android/.../core/Units.kt.

export type WeightUnit = 'kg' | 'lb'

export const LB = 0.45359237
const KEY = 'unhinged.unit.v1'

/** Where gyms weigh in pounds: the United States, Canada, Liberia and Myanmar. */
const POUND_REGIONS = new Set(['US', 'CA', 'LR', 'MM'])

/** Time zones that agree with each pound region (a person in India with "en-US" as the browser language is not). */
const POUND_ZONES: Record<string, RegExp> = {
  US: /^(America|US|Pacific\/Honolulu)/,
  CA: /^(America|Canada)/,
  LR: /^Africa\/Monrovia$/,
  MM: /^Asia\/(Yangon|Rangoon)$/,
}

/**
 * The unit a person in this region most likely uses, from a locale such as "en-US". Many people outside the United
 * States keep "en-US" as their language, so when the time zone is known, pounds also need a time zone in that region.
 */
export function unitForLocale(locale: string | undefined, timeZone?: string): WeightUnit {
  const region = (locale ?? '').split(/[-_]/)[1]?.toUpperCase()
  if (!region || !POUND_REGIONS.has(region)) return 'kg'
  if (timeZone && !POUND_ZONES[region].test(timeZone)) return 'kg'
  return 'lb'
}

/** This browser's time zone, such as "Asia/Kolkata", when it can be read. */
function browserTimeZone(): string | undefined {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone
  } catch {
    return undefined
  }
}

let current: WeightUnit = 'kg'

/** The unit in use now. */
export const weightUnit = (): WeightUnit => current

/** Sets the unit in use (and keeps it, when given somewhere to keep it). */
export function setWeightUnit(unit: WeightUnit, kv?: Pick<Storage, 'setItem'>): void {
  current = unit
  kv?.setItem(KEY, unit)
}

/** The unit kept from before, or the one for this browser's region. */
export function loadWeightUnit(kv: Pick<Storage, 'getItem'> | null, locale?: string, timeZone?: string): WeightUnit {
  const kept = kv?.getItem(KEY)
  return kept === 'kg' || kept === 'lb' ? kept : unitForLocale(locale, timeZone)
}

/** A number in `unit` as kilograms, to the gram, so 135 lb shows as 135 lb again. */
export const toKg = (n: number, unit: WeightUnit = current): number => (unit === 'lb' ? Math.round(n * LB * 1000) / 1000 : n)

/** Kilograms in `unit`. */
export const fromKg = (kg: number, unit: WeightUnit = current): number => (unit === 'lb' ? kg / LB : kg)

/** A weight in the unit in use, for a field or a sentence: pounds to the half, kilograms to a decimal place. */
export function weightValue(kg: number, unit: WeightUnit = current): number {
  const v = fromKg(kg, unit)
  return unit === 'lb' ? Math.round(v * 2) / 2 : Math.round(v * 10) / 10
}

/** "60", "62.5", "135": a weight in the unit in use, without the unit. */
export function fmtWeight(kg: number, unit: WeightUnit = current): string {
  const v = weightValue(kg, unit)
  return Number.isInteger(v) ? String(v) : v.toFixed(1)
}

/** "kilos" or "pounds", for a screen reader. */
export const unitWord = (unit: WeightUnit = current): string => (unit === 'lb' ? 'pounds' : 'kilos')

/** "kg" or "lb". */
export const unitLabel = (unit: WeightUnit = current): string => unit

/** "60 kg", "135 lb". */
export const fmtWeightWithUnit = (kg: number, unit: WeightUnit = current): string => `${fmtWeight(kg, unit)} ${unitLabel(unit)}`

const KG_WORD = /\b\d*\s*(?:kg|kgs|kilos?|kilograms?)\b/i
const LB_WORD = /\b\d*\s*(?:lb|lbs|pounds?)\b/i

/**
 * The unit a line's weights are in: the one written in it, when only one is; else the unit in use. A model's own
 * "kg" or "lb" is not trusted on its own, since a small model says "kg" for a number with no unit.
 */
export function unitOfLine(text: string): WeightUnit {
  const kg = KG_WORD.test(text)
  const lb = LB_WORD.test(text)
  return kg && !lb ? 'kg' : lb && !kg ? 'lb' : current
}

/** Which units are written in a line. */
export const writtenUnits = (text: string) => ({ kg: KG_WORD.test(text), lb: LB_WORD.test(text) })

/** The unit named by a word written with a number ("kg", "lbs", "pounds"), or the unit in use when none is. */
export function unitOfWord(word: string | undefined): WeightUnit {
  const w = (word ?? '').toLowerCase()
  if (/^(?:lb|lbs|pounds?)$/.test(w)) return 'lb'
  if (/^(?:kg|kgs|kilos?|kilograms?)$/.test(w)) return 'kg'
  return current
}

const listeners = new Set<() => void>()

/** At start: the unit kept from before, or the one for this browser's region. */
export function startWeightUnit(): void {
  try {
    current = loadWeightUnit(localStorage, navigator.language, browserTimeZone())
  } catch {
    current = unitForLocale(typeof navigator === 'undefined' ? undefined : navigator.language, browserTimeZone())
  }
}

/** The person's choice in Settings: kept, and every screen shows weights in it. */
export function chooseWeightUnit(unit: WeightUnit): void {
  try {
    setWeightUnit(unit, localStorage)
  } catch {
    current = unit
  }
  for (const f of listeners) f()
}

/** The unit in use, re-rendering when it is changed in Settings. */
export function useWeightUnit(): WeightUnit {
  return useSyncExternalStore(
    (f) => {
      listeners.add(f)
      return () => listeners.delete(f)
    },
    weightUnit,
    weightUnit,
  )
}
