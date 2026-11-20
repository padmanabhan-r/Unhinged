import type { Session, Suggestion } from './model'
import { readLine, sessionLine } from './parse'
import { dayKey } from './week'

// Sample data offered on first launch, so the app can be seen working before anything is logged.
// Every record is marked as sample, shown as sample, and removed together in one tap.

/** Days ago, the hour it was logged, and the words as someone would have typed them. */
const LINES: Array<[number, number, string]> = [
  [12, 18, 'bench 4x8 @57.5, ohp 3x10 @27.5, laterals 3x15 @8'],
  [10, 7, 'squat 5x5 @75, rdl 3x10 @65, calf raise 3x15 @50'],
  [9, 18, 'pilates 50 min'],
  [7, 19, 'pull ups 4x6, rows 4x10 @47.5, curls 3x12 @12'],
  [5, 18, 'bench 4x8 @60, incline 3x10 @20, pushdowns 3x12 @25'],
  [6, 19, 'badminton 1 hr'],
  [4, 7, 'ran 5k in 28 min'],
  [3, 18, 'squat 5x5 @80, lunges 3x12 @16, leg raises 3x12'],
  [1, 19, 'kettlebell class 45 mins, crunches 3x20'],
]

export function sampleSessions(now: Date): Session[] {
  return LINES.map(([daysAgo, hour, words], i) => {
    const at = new Date(now.getFullYear(), now.getMonth(), now.getDate() - daysAgo, hour, 10)
    const read = readLine(words)
    const stations = read.flatMap((r) => (r.kind === 'lift' ? [r.station] : []))
    const classes = read.flatMap((r) => (r.kind === 'class' ? [r.block] : []))
    return {
      id: `sample-${i + 1}`,
      at: at.toISOString(),
      words,
      line: sessionLine(stations, classes),
      stations,
      classes,
      readBy: 'rules',
      sample: true,
    }
  })
}

/** A session for today, as the evening suggestion would have written it. */
export function sampleSuggestion(now: Date): Suggestion {
  const at = new Date(now.getFullYear(), now.getMonth(), now.getDate() - 1, 21, 0)
  return {
    id: 'sample-suggestion',
    forDay: dayKey(now),
    at: at.toISOString(),
    servedBy: 'sample',
    line: 'strength',
    why: 'Back and biceps were last trained a week ago. Chest, legs and a run have all had a turn since.',
    lifts: [
      { name: 'Barbell row', group: 'pull', sets: 4, reps: 10, seconds: null, kg: 50 },
      { name: 'Lat pulldown', group: 'pull', sets: 3, reps: 12, seconds: null, kg: 45 },
      { name: 'Pull-ups', group: 'pull', sets: 3, reps: 8, seconds: null, kg: null },
      { name: 'Face pull', group: 'pull', sets: 3, reps: 15, seconds: null, kg: 20 },
    ],
  }
}

export const isSampleSession = (s: Session) => s.sample === true
export const isSampleSuggestion = (s: Suggestion) => s.servedBy === 'sample'
