export type Line = 'push' | 'pull' | 'legs' | 'core'

export interface LiftInfo {
  name: string
  line: Line
  /** Usually done with no added weight, so a missing weight is not a question. */
  bodyweight?: boolean
}

// Spoken and typed gym shorthand mapped to a canonical lift and the line it rides on.
const TABLE: Array<[string[], LiftInfo]> = [
  [['bench', 'bench press', 'bp', 'flat bench'], { name: 'Bench press', line: 'push' }],
  [['incline', 'incline bench', 'incline press'], { name: 'Incline press', line: 'push' }],
  [['ohp', 'overhead press', 'shoulder press', 'military press', 'press'], { name: 'Overhead press', line: 'push' }],
  [['laterals', 'lateral', 'lateral raise', 'lateral raises', 'side raise', 'side raises'], { name: 'Lateral raise', line: 'push' }],
  [['dips', 'dip'], { name: 'Dips', line: 'push', bodyweight: true }],
  [['pushups', 'push ups', 'push-ups', 'pushup', 'press ups'], { name: 'Push-ups', line: 'push', bodyweight: true }],
  [['triceps', 'tricep pushdown', 'pushdowns', 'pushdown', 'tricep extension'], { name: 'Triceps pushdown', line: 'push' }],
  [['flyes', 'flies', 'fly', 'chest fly', 'pec deck'], { name: 'Chest fly', line: 'push' }],
  [['pullups', 'pull ups', 'pull-ups', 'pullup', 'chins', 'chin ups', 'chin-ups'], { name: 'Pull-ups', line: 'pull', bodyweight: true }],
  [['rows', 'row', 'barbell row', 'bent over row', 'bb row'], { name: 'Barbell row', line: 'pull' }],
  [['db row', 'dumbbell row', 'one arm row'], { name: 'Dumbbell row', line: 'pull' }],
  [['lat pulldown', 'pulldown', 'pulldowns', 'lats'], { name: 'Lat pulldown', line: 'pull' }],
  [['curls', 'curl', 'bicep curl', 'biceps', 'db curl'], { name: 'Biceps curl', line: 'pull' }],
  [['face pulls', 'face pull', 'facepulls'], { name: 'Face pull', line: 'pull' }],
  [['deadlift', 'deadlifts', 'dl', 'deads'], { name: 'Deadlift', line: 'pull' }],
  [['squat', 'squats', 'back squat', 'sq'], { name: 'Squat', line: 'legs' }],
  [['front squat', 'front squats'], { name: 'Front squat', line: 'legs' }],
  [['rdl', 'rdls', 'romanian deadlift'], { name: 'Romanian deadlift', line: 'legs' }],
  [['leg press'], { name: 'Leg press', line: 'legs' }],
  [['lunges', 'lunge', 'walking lunges'], { name: 'Lunges', line: 'legs' }],
  [['leg curl', 'leg curls', 'hamstring curl'], { name: 'Leg curl', line: 'legs' }],
  [['leg extension', 'leg extensions'], { name: 'Leg extension', line: 'legs' }],
  [['calf raise', 'calf raises', 'calves'], { name: 'Calf raise', line: 'legs' }],
  [['hip thrust', 'hip thrusts'], { name: 'Hip thrust', line: 'legs' }],
  [['plank', 'planks'], { name: 'Plank', line: 'core', bodyweight: true }],
  [['crunches', 'crunch', 'situps', 'sit ups', 'sit-ups'], { name: 'Crunches', line: 'core', bodyweight: true }],
  [['leg raises', 'leg raise', 'hanging leg raise'], { name: 'Leg raise', line: 'core', bodyweight: true }],
  [['ab wheel', 'rollouts', 'rollout'], { name: 'Ab wheel', line: 'core', bodyweight: true }],
  [['russian twist', 'russian twists', 'twists'], { name: 'Russian twist', line: 'core', bodyweight: true }],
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
