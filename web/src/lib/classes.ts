import type { Line } from './lifts'

export interface ActivityInfo {
  name: string
  /** Which of the four lines it rides on. */
  line: Line
}

// Anything logged as a stretch of time with no sets: a run, a game, a class. What people call it,
// and which of the four lines it rides on. A name not listed here asks the user once and is remembered.
const TABLE: Array<[string[], ActivityInfo]> = [
  // Cardio
  [['run', 'ran', 'running', 'jog', 'jogged', 'jogging', 'treadmill'], { name: 'Run', line: 'cardio' }],
  [['walk', 'walked', 'walking', 'hike', 'hiked', 'hiking', 'trek', 'trekking'], { name: 'Walk', line: 'cardio' }],
  [['cycle', 'cycled', 'cycling', 'bike', 'biked', 'ride'], { name: 'Cycling', line: 'cardio' }],
  [['spin', 'spinning'], { name: 'Spin', line: 'cardio' }],
  [['swim', 'swam', 'swimming'], { name: 'Swim', line: 'cardio' }],
  [['rowing', 'rowed', 'erg', 'rower'], { name: 'Rowing', line: 'cardio' }],
  [['hiit', 'circuit', 'circuits', 'bootcamp', 'boot camp'], { name: 'HIIT', line: 'cardio' }],
  [['skipping', 'jump rope', 'skipped'], { name: 'Skipping', line: 'cardio' }],
  [['stairs', 'stair climber', 'stepper', 'elliptical', 'cross trainer'], { name: 'Stairs', line: 'cardio' }],
  [['dance', 'danced', 'dancing', 'zumba', 'aerobics'], { name: 'Dance', line: 'cardio' }],
  // Sport
  [['badminton', 'played badminton', 'shuttle'], { name: 'Badminton', line: 'sport' }],
  [['tennis', 'played tennis'], { name: 'Tennis', line: 'sport' }],
  [['table tennis', 'ping pong', 'tt'], { name: 'Table tennis', line: 'sport' }],
  [['squash', 'played squash'], { name: 'Squash', line: 'sport' }],
  [['padel', 'pickleball'], { name: 'Padel', line: 'sport' }],
  [['football', 'played football', 'soccer', 'futsal', 'five a side'], { name: 'Football', line: 'sport' }],
  [['cricket', 'played cricket', 'nets'], { name: 'Cricket', line: 'sport' }],
  [['basketball', 'played basketball', 'hoops'], { name: 'Basketball', line: 'sport' }],
  [['volleyball', 'played volleyball'], { name: 'Volleyball', line: 'sport' }],
  [['hockey', 'played hockey'], { name: 'Hockey', line: 'sport' }],
  [['golf', 'played golf'], { name: 'Golf', line: 'sport' }],
  [['boxing', 'boxed', 'kickboxing', 'pads', 'sparring'], { name: 'Boxing', line: 'sport' }],
  [['martial arts', 'bjj', 'jiu jitsu', 'judo', 'karate', 'taekwondo', 'muay thai', 'mma'], { name: 'Martial arts', line: 'sport' }],
  [['climbing', 'climbed', 'bouldering'], { name: 'Climbing', line: 'sport' }],
  // Mobility
  [['yoga', 'vinyasa', 'hot yoga'], { name: 'Yoga', line: 'mobility' }],
  [['pilates', 'reformer', 'reformer pilates'], { name: 'Pilates', line: 'mobility' }],
  [['stretching', 'stretch', 'stretched', 'mobility', 'foam rolling', 'foam rolled'], { name: 'Stretching', line: 'mobility' }],
  [['barre'], { name: 'Barre', line: 'mobility' }],
  [['tai chi'], { name: 'Tai chi', line: 'mobility' }],
  // Strength, when it is logged as time and not as sets
  [['kettlebell', 'kettlebells', 'kb', 'kbs'], { name: 'Kettlebells', line: 'strength' }],
  [['weights', 'gym', 'lifting', 'lifted', 'strength', 'strength training'], { name: 'Weights', line: 'strength' }],
  [['calisthenics', 'bodyweight'], { name: 'Calisthenics', line: 'strength' }],
]

const INDEX = new Map<string, ActivityInfo>()
for (const [aliases, info] of TABLE) for (const a of aliases) INDEX.set(a, info)

/** Lines the user has chosen for activities the table does not know, by lower-case name. */
export type Learned = Record<string, Line>

/**
 * Looks up an activity by what the user called it. A name the table does not know is kept as typed;
 * it rides on the line the user chose for it last time, or on Cardio and flagged as unsure.
 */
/** Words that describe how or where, not what: dropped when the whole phrase is not known. */
const FILLER = /\b(an?|the|some|of|on|in|at|then|after|before|easy|light|gentle|steady|slow|quick|fast|hard|long|short|flow|session|class)\b/g

export function findClass(raw: string, learned: Learned = {}): { info: ActivityInfo; known: boolean } {
  const key = raw.trim().toLowerCase().replace(/\s+/g, ' ')
  // Words around an activity ("an easy jog", "on the bike", "vinyasa flow") are dropped before giving up on it.
  const core = key.replace(FILLER, ' ').replace(/\s+/g, ' ').trim()
  const hit = INDEX.get(key) ?? INDEX.get(key.replace(/^played /, '')) ?? INDEX.get(core)
  if (hit) return { info: hit, known: true }
  const name = key.replace(/^\w/, (c) => c.toUpperCase())
  const line = learned[key]
  if (line) return { info: { name, line }, known: true }
  return { info: { name, line: 'cardio' }, known: false }
}
