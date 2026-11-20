/** One lift as the test set expects it: reps or seconds, weight in kg or null. */
export interface ReadLift {
  lift: string
  sets: number
  reps?: number
  seconds?: number
  kg: number | null
}

export interface ReadClass {
  name: string
  minutes: number
}

/** What a line of gym shorthand was read as, whoever read it: the rules or a model. */
export interface Reading {
  lifts: ReadLift[]
  classes: ReadClass[]
}

const KG_TOLERANCE = 0.5

function sameKg(a: number | null, b: number | null): boolean {
  if (a === null || b === null) return a === b
  return Math.abs(a - b) <= KG_TOLERANCE
}

function sameLift(a: ReadLift, b: ReadLift): boolean {
  return (
    a.lift.toLowerCase() === b.lift.toLowerCase() &&
    a.sets === b.sets &&
    (a.reps ?? null) === (b.reps ?? null) &&
    (a.seconds ?? null) === (b.seconds ?? null) &&
    sameKg(a.kg, b.kg)
  )
}

/** True when a reading matches the expected one exactly, in order. */
export function matches(expected: Reading, got: Reading): boolean {
  if (expected.lifts.length !== got.lifts.length || expected.classes.length !== got.classes.length) return false
  return (
    expected.lifts.every((l, i) => sameLift(l, got.lifts[i])) &&
    expected.classes.every(
      (c, i) => c.name.toLowerCase() === got.classes[i].name.toLowerCase() && c.minutes === got.classes[i].minutes,
    )
  )
}

export interface Case {
  id: string
  category: string
  text: string
  lastWeights?: Record<string, number>
  expect: Reading
}

export interface Score {
  passed: number
  total: number
  byCategory: Record<string, { passed: number; total: number }>
  failed: string[]
}

/** Runs a reader over every case and counts exact matches, overall and per category. */
export async function score(
  cases: Case[],
  read: (c: Case) => Reading | Promise<Reading>,
): Promise<Score> {
  const out: Score = { passed: 0, total: cases.length, byCategory: {}, failed: [] }
  for (const c of cases) {
    const cat = (out.byCategory[c.category] ??= { passed: 0, total: 0 })
    cat.total++
    let ok = false
    try {
      ok = matches(c.expect, await read(c))
    } catch {
      ok = false
    }
    if (ok) {
      out.passed++
      cat.passed++
    } else {
      out.failed.push(c.id)
    }
  }
  return out
}
