/** The four lines of the network: the four kinds of activity. Everything logged lands on one of them. */
export type Line = 'strength' | 'cardio' | 'sport' | 'mobility'

/** Which part of the body a lift works. Detail inside the Strength line. */
export type Group = 'push' | 'pull' | 'legs' | 'core'

export type Muscle =
  | 'chest' | 'shoulders' | 'triceps'
  | 'back' | 'biceps'
  | 'quads' | 'hamstrings' | 'glutes' | 'calves'
  | 'core'

export interface LiftInfo {
  name: string
  /** Null for a lift the table does not know. */
  group: Group | null
  /** The muscle a lift mainly trains. Missing for a lift the table does not know. */
  muscle?: Muscle
  /** Usually done with no added weight, so a missing weight is not a question. */
  bodyweight?: boolean
}

// Spoken and typed gym shorthand mapped to a canonical lift, the part of the body it works and its main muscle.
const TABLE: Array<[string[], LiftInfo]> = [
  [['bench', 'bench press', 'bp', 'flat bench'], { name: 'Bench press', group: 'push', muscle: 'chest' }],
  [['incline', 'incline bench', 'incline press'], { name: 'Incline press', group: 'push', muscle: 'chest' }],
  [['ohp', 'overhead press', 'shoulder press', 'military press', 'press', 'oh press'], { name: 'Overhead press', group: 'push', muscle: 'shoulders' }],
  [['laterals', 'lateral', 'lateral raise', 'lateral raises', 'side raise', 'side raises'], { name: 'Lateral raise', group: 'push', muscle: 'shoulders' }],
  [['dips', 'dip'], { name: 'Dips', group: 'push', bodyweight: true, muscle: 'triceps' }],
  [['pushups', 'push ups', 'push-ups', 'pushup', 'press ups'], { name: 'Push-ups', group: 'push', bodyweight: true, muscle: 'chest' }],
  [['triceps', 'tricep pushdown', 'pushdowns', 'pushdown', 'tricep extension'], { name: 'Triceps pushdown', group: 'push', muscle: 'triceps' }],
  [['flyes', 'flies', 'fly', 'chest fly', 'pec deck'], { name: 'Chest fly', group: 'push', muscle: 'chest' }],
  [['pullups', 'pull ups', 'pull-ups', 'pullup', 'chins', 'chin ups', 'chin-ups'], { name: 'Pull-ups', group: 'pull', bodyweight: true, muscle: 'back' }],
  [['rows', 'row', 'barbell row', 'bent over row', 'bb row'], { name: 'Barbell row', group: 'pull', muscle: 'back' }],
  [['db row', 'dumbbell row', 'one arm row'], { name: 'Dumbbell row', group: 'pull', muscle: 'back' }],
  [['lat pulldown', 'lat pull down', 'lat pull downs', 'pulldown', 'pull down', 'pulldowns', 'lats'], { name: 'Lat pulldown', group: 'pull', muscle: 'back' }],
  [['curls', 'curl', 'bicep curl', 'biceps', 'db curl'], { name: 'Biceps curl', group: 'pull', muscle: 'biceps' }],
  [['face pulls', 'face pull', 'facepulls'], { name: 'Face pull', group: 'pull', muscle: 'back' }],
  [['deadlift', 'deadlifts', 'dl', 'deads'], { name: 'Deadlift', group: 'pull', muscle: 'back' }],
  [['squat', 'squats', 'back squat', 'sq'], { name: 'Squat', group: 'legs', muscle: 'quads' }],
  [['front squat', 'front squats'], { name: 'Front squat', group: 'legs', muscle: 'quads' }],
  [['goblet squat', 'goblet squats'], { name: 'Goblet squat', group: 'legs', muscle: 'quads' }],
  [['rdl', 'rdls', 'romanian deadlift'], { name: 'Romanian deadlift', group: 'legs', muscle: 'hamstrings' }],
  [['leg press'], { name: 'Leg press', group: 'legs', muscle: 'quads' }],
  [['lunges', 'lunge', 'walking lunges'], { name: 'Lunges', group: 'legs', muscle: 'quads' }],
  [['leg curl', 'leg curls', 'hamstring curl'], { name: 'Leg curl', group: 'legs', muscle: 'hamstrings' }],
  [['leg extension', 'leg extensions', 'leg ext', 'leg exts'], { name: 'Leg extension', group: 'legs', muscle: 'quads' }],
  [['calf raise', 'calf raises', 'calves'], { name: 'Calf raise', group: 'legs', muscle: 'calves' }],
  [['hip thrust', 'hip thrusts'], { name: 'Hip thrust', group: 'legs', muscle: 'glutes' }],
  [['glute bridge', 'glute bridges'], { name: 'Glute bridge', group: 'legs', bodyweight: true, muscle: 'glutes' }],
  [['plank', 'planks'], { name: 'Plank', group: 'core', bodyweight: true, muscle: 'core' }],
  [['bird dog', 'bird dogs', 'birddog'], { name: 'Bird dog', group: 'core', bodyweight: true, muscle: 'core' }],
  [['crunches', 'crunch', 'situps', 'sit ups', 'sit-ups'], { name: 'Crunches', group: 'core', bodyweight: true, muscle: 'core' }],
  [['leg raises', 'leg raise', 'hanging leg raise'], { name: 'Leg raise', group: 'core', bodyweight: true, muscle: 'core' }],
  [['ab wheel', 'rollouts', 'rollout'], { name: 'Ab wheel', group: 'core', bodyweight: true, muscle: 'core' }],
  [['russian twist', 'russian twists', 'twists'], { name: 'Russian twist', group: 'core', bodyweight: true, muscle: 'core' }],
]

const INDEX = new Map<string, LiftInfo>()
for (const [aliases, info] of TABLE) for (const a of aliases) INDEX.set(a, info)

/** Whether this is a lift's own name or alias exactly, with no near-miss guessing ("chips" is not chin-ups). */
export function isLiftName(raw: string): boolean {
  const key = raw.trim().toLowerCase().replace(/\s+/g, ' ')
  return INDEX.has(key) || INDEX.has(key.replace(/s$/, ''))
}

export function findLift(raw: string): { info: LiftInfo; known: boolean } {
  const key = raw.trim().toLowerCase().replace(/\s+/g, ' ')
  const hit = INDEX.get(key) ?? INDEX.get(key.replace(/s$/, '')) ?? closest(key)
  if (hit) return { info: hit, known: true }
  const name = key.replace(/^\w/, (c) => c.toUpperCase())
  return { info: { name, group: null }, known: false }
}

/** Edits needed to turn one word into another. */
function distance(a: string, b: string): number {
  const d = Array.from({ length: b.length + 1 }, (_, i) => i)
  for (let i = 1; i <= a.length; i++) {
    let prev = d[0]
    d[0] = i
    for (let j = 1; j <= b.length; j++) {
      const cur = d[j]
      d[j] = Math.min(d[j] + 1, d[j - 1] + 1, prev + (a[i - 1] === b[j - 1] ? 0 : 1))
      prev = cur
    }
  }
  return d[b.length]
}

/**
 * A typo of a known name: "bnech", "dedlift", "shoulder pres". One slip is allowed in a short name,
 * two in a longer one, and only when a single name is that close, so a typo is never read as the wrong lift.
 */
function closest(key: string): LiftInfo | undefined {
  if (key.length < 4) return undefined
  const allowed = key.length >= 8 ? 2 : 1
  let best: LiftInfo | undefined
  let bestD = allowed + 1
  let tie = false
  for (const [alias, info] of INDEX) {
    if (Math.abs(alias.length - key.length) > allowed) continue
    const d = distance(key, alias)
    if (d < bestD) {
      bestD = d
      best = info
      tie = false
    } else if (d === bestD && best && info.name !== best.name) tie = true
  }
  return bestD <= allowed && !tie ? best : undefined
}

/** True for a lift that is usually done with no added weight. */
export function isBodyweight(name: string): boolean {
  for (const [, info] of TABLE) if (info.name === name) return !!info.bodyweight
  return false
}

/** The muscles in each part of the body, in the order they are drawn. A lift's muscle is always in the lift's own group. */
export const MUSCLES: Record<Group, Muscle[]> = {
  push: ['chest', 'shoulders', 'triceps'],
  pull: ['back', 'biceps'],
  legs: ['quads', 'hamstrings', 'glutes', 'calves'],
  core: ['core'],
}

export const MUSCLE_NAME: Record<Muscle, string> = {
  chest: 'Chest', shoulders: 'Shoulders', triceps: 'Triceps',
  back: 'Back', biceps: 'Biceps',
  quads: 'Quads', hamstrings: 'Hamstrings', glutes: 'Glutes', calves: 'Calves',
  core: 'Core',
}

const MUSCLE_OF = new Map<string, Muscle>()
for (const [, info] of TABLE) if (info.muscle) MUSCLE_OF.set(info.name, info.muscle)

/** The muscle a lift mainly trains, by its canonical name, or null for a lift the table does not know. */
export function muscleOf(name: string): Muscle | null {
  return MUSCLE_OF.get(name) ?? null
}

/** Every lift name the app knows, for the model to use when it fits. */
export const LIFT_NAMES: string[] = [...new Set(TABLE.map(([, info]) => info.name))]

