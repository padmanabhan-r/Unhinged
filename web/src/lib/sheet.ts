import { findClass } from './classes'
import { findLift, isBodyweight, type Line } from './lifts'
import type { ClassBlock, Station } from './model'

/**
 * What the user changed or confirmed on one station of the confirm sheet.
 * Kept apart from the reading, so the reading can keep updating as they type.
 */
export interface Edit {
  name?: string
  /** A line chosen by hand for a lift the table does not know. */
  line?: Line
  sets?: number
  reps?: number | null
  seconds?: number | null
  /** Present (even as null) once the user has set the weight themselves. */
  kg?: number | null
  /** The user accepted the weight as shown, including "no weight". */
  kgChecked?: boolean
  removed?: boolean
}

/** A station as read, with the user's changes laid over it. */
export function applyEdit(read: Station, e: Edit | undefined): Station {
  if (!e) return read
  let { name, line } = read
  let guess = [...read.guess]

  if (e.name !== undefined && e.name.trim()) {
    const { info, known } = findLift(e.name)
    name = info.name
    guess = guess.filter((g) => g !== 'lift')
    if (known) line = info.line
    else guess.push('lift')
  }
  if (e.line) {
    line = e.line
    guess = guess.filter((g) => g !== 'lift')
  }

  const kg = 'kg' in e ? (e.kg ?? null) : read.kg
  if ('kg' in e || e.kgChecked) guess = guess.filter((g) => g !== 'kg')

  const seconds = e.seconds !== undefined ? e.seconds : read.seconds
  const reps = e.reps !== undefined ? e.reps : read.reps

  return {
    ...read,
    name,
    line,
    sets: e.sets ?? read.sets,
    // A station counts reps or holds for seconds, never both.
    reps: seconds !== null ? null : (reps ?? 1),
    seconds,
    kg,
    guess,
  }
}

/** Why a station still needs a glance, or null when it does not. */
export function openQuestion(shown: Station, e: Edit | undefined): 'kg-guess' | 'kg-missing' | 'lift' | null {
  if (shown.guess.includes('kg')) return 'kg-guess'
  if (shown.kg === null && !e?.kgChecked && !(e && 'kg' in e) && !isBodyweight(shown.name)) return 'kg-missing'
  if (shown.guess.includes('lift')) return 'lift'
  return null
}

/** True when the user changed what was read, as opposed to only confirming it. */
export function changedByHand(e: Edit | undefined): boolean {
  if (!e) return false
  return (
    e.name !== undefined || e.line !== undefined || e.sets !== undefined ||
    e.reps !== undefined || e.seconds !== undefined || 'kg' in e
  )
}

/** A blank station for a lift added by hand. */
export function blankStation(): Station {
  return { source: '', name: '', line: 'core', sets: 3, reps: 10, seconds: null, kg: null, guess: [] }
}

/** What the user changed on a class block of the confirm sheet. */
export interface ClassEdit {
  name?: string
  minutes?: number
  line?: Line
  removed?: boolean
}

/** A class as read, with the user's changes laid over it. A known class name brings its own line. */
export function applyClassEdit(read: ClassBlock, e: ClassEdit | undefined): ClassBlock {
  if (!e) return read
  let { name, line } = read
  if (e.name !== undefined && e.name.trim()) {
    const { info, known } = findClass(e.name)
    name = info.name
    if (known) line = info.line
  }
  return { ...read, name, line: e.line ?? line, minutes: e.minutes ?? read.minutes }
}

export function classChangedByHand(e: ClassEdit | undefined): boolean {
  return !!e && (e.name !== undefined || e.minutes !== undefined || e.line !== undefined)
}

/** A blank class for one added by hand. */
export function blankClass(): ClassBlock {
  return { source: '', name: '', minutes: 45, line: 'core' }
}

export const LIMITS = {
  sets: { min: 1, max: 20, step: 1 },
  reps: { min: 1, max: 200, step: 1 },
  seconds: { min: 5, max: 3600, step: 5 },
  kg: { min: 0, max: 500, step: 2.5 },
  minutes: { min: 5, max: 600, step: 5 },
} as const

export function clamp(n: number, { min, max }: { min: number; max: number }): number {
  return Math.min(max, Math.max(min, n))
}
