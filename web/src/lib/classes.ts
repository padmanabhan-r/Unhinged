import type { Line } from './lifts'

export interface ClassInfo {
  name: string
  /** The line a class mostly works, so it has a place on the week's network. */
  line: Line
}

// Classes and other timed sessions with no sets: what people call them, and the line they ride on.
const TABLE: Array<[string[], ClassInfo]> = [
  [['pilates', 'reformer', 'reformer pilates'], { name: 'Pilates', line: 'core' }],
  [['yoga', 'vinyasa', 'hot yoga'], { name: 'Yoga', line: 'core' }],
  [['kettlebell', 'kettlebells', 'kb', 'kbs'], { name: 'Kettlebells', line: 'legs' }],
  [['spin', 'spinning'], { name: 'Spin', line: 'legs' }],
  [['hiit', 'circuit', 'circuits', 'bootcamp', 'boot camp'], { name: 'HIIT', line: 'legs' }],
  [['run', 'ran', 'running', 'jog', 'jogged', 'jogging', 'treadmill'], { name: 'Run', line: 'legs' }],
  [['walk', 'walked', 'walking', 'hike', 'hiked'], { name: 'Walk', line: 'legs' }],
  [['cycle', 'cycled', 'cycling', 'bike', 'biked', 'ride'], { name: 'Cycling', line: 'legs' }],
  [['swim', 'swam', 'swimming'], { name: 'Swim', line: 'pull' }],
  [['rowing', 'rowed', 'erg', 'rower'], { name: 'Rowing', line: 'pull' }],
  [['climbing', 'climbed', 'bouldering'], { name: 'Climbing', line: 'pull' }],
  [['boxing', 'boxed', 'kickboxing', 'pads'], { name: 'Boxing', line: 'push' }],
  [['barre'], { name: 'Barre', line: 'legs' }],
  [['dance', 'danced', 'dancing', 'zumba'], { name: 'Dance', line: 'legs' }],
  [['stretching', 'stretch', 'stretched', 'mobility'], { name: 'Stretching', line: 'core' }],
]

const INDEX = new Map<string, ClassInfo>()
for (const [aliases, info] of TABLE) for (const a of aliases) INDEX.set(a, info)

export function findClass(raw: string): { info: ClassInfo; known: boolean } {
  const key = raw.trim().toLowerCase().replace(/\s+/g, ' ')
  const hit = INDEX.get(key)
  if (hit) return { info: hit, known: true }
  const name = key.replace(/^\w/, (c) => c.toUpperCase())
  return { info: { name, line: 'core' }, known: false }
}
