export type Line = 'push' | 'pull' | 'legs' | 'core'

export type Muscle =
  | 'chest' | 'shoulders' | 'triceps'
  | 'back' | 'biceps'
  | 'quads' | 'hamstrings' | 'glutes' | 'calves'
  | 'core'

export interface LiftInfo {
  name: string
  line: Line
  /** The muscle a lift mainly trains. Missing for a lift the table does not know. */
  muscle?: Muscle
  /** Usually done with no added weight, so a missing weight is not a question. */
  bodyweight?: boolean
}

// Spoken and typed gym shorthand mapped to a canonical lift and the line it rides on.
const TABLE: Array<[string[], LiftInfo]> = [
  [['bench', 'bench press', 'bp', 'flat bench'], { name: 'Bench press', line: 'push', muscle: 'chest' }],
  [['incline', 'incline bench', 'incline press'], { name: 'Incline press', line: 'push', muscle: 'chest' }],
  [['ohp', 'overhead press', 'shoulder press', 'military press', 'press'], { name: 'Overhead press', line: 'push', muscle: 'shoulders' }],
  [['laterals', 'lateral', 'lateral raise', 'lateral raises', 'side raise', 'side raises'], { name: 'Lateral raise', line: 'push', muscle: 'shoulders' }],
  [['dips', 'dip'], { name: 'Dips', line: 'push', bodyweight: true, muscle: 'triceps' }],
  [['pushups', 'push ups', 'push-ups', 'pushup', 'press ups'], { name: 'Push-ups', line: 'push', bodyweight: true, muscle: 'chest' }],
  [['triceps', 'tricep pushdown', 'pushdowns', 'pushdown', 'tricep extension'], { name: 'Triceps pushdown', line: 'push', muscle: 'triceps' }],
  [['flyes', 'flies', 'fly', 'chest fly', 'pec deck'], { name: 'Chest fly', line: 'push', muscle: 'chest' }],
  [['pullups', 'pull ups', 'pull-ups', 'pullup', 'chins', 'chin ups', 'chin-ups'], { name: 'Pull-ups', line: 'pull', bodyweight: true, muscle: 'back' }],
  [['rows', 'row', 'barbell row', 'bent over row', 'bb row'], { name: 'Barbell row', line: 'pull', muscle: 'back' }],
  [['db row', 'dumbbell row', 'one arm row'], { name: 'Dumbbell row', line: 'pull', muscle: 'back' }],
  [['lat pulldown', 'pulldown', 'pulldowns', 'lats'], { name: 'Lat pulldown', line: 'pull', muscle: 'back' }],
  [['curls', 'curl', 'bicep curl', 'biceps', 'db curl'], { name: 'Biceps curl', line: 'pull', muscle: 'biceps' }],
  [['face pulls', 'face pull', 'facepulls'], { name: 'Face pull', line: 'pull', muscle: 'back' }],
  [['deadlift', 'deadlifts', 'dl', 'deads'], { name: 'Deadlift', line: 'pull', muscle: 'back' }],
  [['squat', 'squats', 'back squat', 'sq'], { name: 'Squat', line: 'legs', muscle: 'quads' }],
  [['front squat', 'front squats'], { name: 'Front squat', line: 'legs', muscle: 'quads' }],
  [['rdl', 'rdls', 'romanian deadlift'], { name: 'Romanian deadlift', line: 'legs', muscle: 'hamstrings' }],
  [['leg press'], { name: 'Leg press', line: 'legs', muscle: 'quads' }],
  [['lunges', 'lunge', 'walking lunges'], { name: 'Lunges', line: 'legs', muscle: 'quads' }],
  [['leg curl', 'leg curls', 'hamstring curl'], { name: 'Leg curl', line: 'legs', muscle: 'hamstrings' }],
  [['leg extension', 'leg extensions'], { name: 'Leg extension', line: 'legs', muscle: 'quads' }],
  [['calf raise', 'calf raises', 'calves'], { name: 'Calf raise', line: 'legs', muscle: 'calves' }],
  [['hip thrust', 'hip thrusts'], { name: 'Hip thrust', line: 'legs', muscle: 'glutes' }],
  [['plank', 'planks'], { name: 'Plank', line: 'core', bodyweight: true, muscle: 'core' }],
  [['crunches', 'crunch', 'situps', 'sit ups', 'sit-ups'], { name: 'Crunches', line: 'core', bodyweight: true, muscle: 'core' }],
  [['leg raises', 'leg raise', 'hanging leg raise'], { name: 'Leg raise', line: 'core', bodyweight: true, muscle: 'core' }],
  [['ab wheel', 'rollouts', 'rollout'], { name: 'Ab wheel', line: 'core', bodyweight: true, muscle: 'core' }],
  [['russian twist', 'russian twists', 'twists'], { name: 'Russian twist', line: 'core', bodyweight: true, muscle: 'core' }],
]

const INDEX = new Map<string, LiftInfo>()
for (const [aliases, info] of TABLE) for (const a of aliases) INDEX.set(a, info)

export function findLift(raw: string): { info: LiftInfo; known: boolean } {
  const key = raw.trim().toLowerCase().replace(/\s+/g, ' ')
  const hit = INDEX.get(key)
  if (hit) return { info: hit, known: true }
  const name = key.replace(/^\w/, (c) => c.toUpperCase())
  return { info: { name, line: 'core' }, known: false }
}

/** True for a lift that is usually done with no added weight. */
export function isBodyweight(name: string): boolean {
  for (const [, info] of TABLE) if (info.name === name) return !!info.bodyweight
  return false
}

/** The muscles on each line, in the order they are drawn. A lift's muscle is always on the lift's own line. */
export const MUSCLES: Record<Line, Muscle[]> = {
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
