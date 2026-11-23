import type { Session, Suggestion } from './model'
import { readLine, sessionLine } from './parse'
import { dayKey } from './week'

// Sample data offered on first launch, so the app can be seen working before anything is logged.
// Every record is marked as sample, shown as sample, and removed together in one tap.

const r25 = (kg: number) => Math.round(kg / 2.5) * 2.5

/**
 * Eight weeks of training, as days ago, the hour it was logged, and the words as someone would have typed them.
 * Lifts creep up over the weeks, one week is lighter, Saturdays are badminton, and the last week leans on
 * pushing (so Home has something that needs attention). Two lifts reach a new best in the last fortnight.
 */
function sampleLines(): Array<[number, number, string]> {
  const out: Array<[number, number, string]> = []
  for (let d = 55; d >= 1; d--) {
    const p = (55 - d) / 54
    const light = d >= 28 && d < 35
    const lastWeek = d < 7
    switch (d % 7) {
      case 1:
        out.push([d, 18, lastWeek ? 'bench 5x5 @62.5, ohp 3x8 @32.5, pushdowns 3x12 @25' : `bench 4x8 @${r25(55 + 5 * p)}, ohp 3x10 @${r25(27.5 + 2.5 * p)}, laterals 3x15 @8`])
        break
      case 2:
        if (!light) out.push([d, 7, `ran 5k in ${Math.round(31 - 3 * p)} min`])
        break
      case 3:
        if (!lastWeek) out.push([d, 19, `pull ups 4x6, rows 4x10 @${r25(45 + 7.5 * p)}, curls 3x12 @12${d % 14 === 3 ? ', crunches 3x20' : ''}`])
        else out.push([d, 19, 'incline 3x10 @20, dips 3x10, pushdowns 3x12 @25'])
        break
      case 5:
        if (!light) out.push([d, 18, d < 14 ? 'squat 5x5 @85, rdl 3x10 @70, calf raise 3x15 @50' : `squat 5x5 @${r25(70 + 12.5 * p)}, rdl 3x10 @${r25(60 + 7.5 * p)}, calf raise 3x15 @50`])
        break
      case 6:
        out.push([d, 11, d === 34 ? 'football 1 hr' : `badminton ${[60, 90, 75, 60, 120, 60, 90, 75][Math.floor(d / 7)]} min`])
        break
      case 4:
        if (lastWeek) break
        if (d % 14 === 4) out.push([d, 18, 'pilates 50 min, plank 3x60s'])
        else if (!light) out.push([d, 7, `yoga ${d % 21 === 11 ? 45 : 30} min`])
        break
    }
  }
  return out
}

/** The labelled sample sessions, ending with a run this morning. */
export function sampleSessions(now: Date): Session[] {
  const lines = sampleLines()
  const morning = new Date(now.getFullYear(), now.getMonth(), now.getDate(), 7, 10)
  // This morning's run, unless it is not yet morning: then just before now.
  const today = morning.getTime() < now.getTime() - 30 * 60_000 ? morning : new Date(now.getTime() - 30 * 60_000)
  const all: Array<[Date, string]> = [
    ...lines.map(([daysAgo, hour, words]): [Date, string] => [new Date(now.getFullYear(), now.getMonth(), now.getDate() - daysAgo, hour, 10), words]),
    [today, 'ran 5k in 27 min'],
  ]
  return all.map(([at, words], i) => {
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

/** A session for tomorrow, as the evening suggestion would have written it. */
export function sampleSuggestion(now: Date): Suggestion {
  const tomorrow = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1)
  return {
    id: 'sample-suggestion',
    forDay: dayKey(tomorrow),
    at: new Date(now.getTime() - 60 * 60_000).toISOString(),
    servedBy: 'sample',
    line: 'strength',
    why: 'Back and biceps were last trained over a week ago. Chest, shoulders and legs have all had a turn since.',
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
