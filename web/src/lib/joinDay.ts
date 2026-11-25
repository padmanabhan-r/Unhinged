import type { Session } from './model'
import { sessionLine } from './parse'
import { dayKey } from './week'

/**
 * One log per day: a second save on a day that already has a session joins it. Its lifts, activities and things off
 * the rails are added, its words appended, and the day keeps its first id and time; the line is the whole day's.
 * A rest day and the sample data are left alone. The same as android/.../core/JoinDay.kt.
 */
export function joinDay(sessions: Session[], s: Session): { session: Session; joined: boolean } {
  const day = dayKey(new Date(s.at))
  const into = sessions.find((x) => x.id !== s.id && !x.rest && !x.sample && dayKey(new Date(x.at)) === day)
  if (!into) return { session: s, joined: false }
  const stations = [...into.stations, ...s.stations]
  const classes = [...into.classes, ...s.classes]
  const offRails = [...(into.offRails ?? []), ...(s.offRails ?? [])]
  const quip = s.quip ?? into.quip
  return {
    session: {
      ...into,
      words: [into.words, s.words].filter(Boolean).join(', '),
      line: stations.length || classes.length ? sessionLine(stations, classes) : into.line,
      stations,
      classes,
      ...(offRails.length ? { offRails } : {}),
      ...(quip ? { quip } : {}),
    },
    joined: true,
  }
}

/**
 * The log made one session a day, for days saved twice before joinDay did it at the save: in time order, each later
 * session joins the first of its day, as a second save would have. `into` says which kept session each removed one
 * joined. Nothing to do when every day has one. The same as foldDays in android/.../core/JoinDay.kt.
 */
export function foldDays(sessions: Session[]): { put: Session[]; remove: string[]; into: Record<string, string> } {
  const kept: Session[] = []
  const changed = new Set<string>()
  const remove: string[] = []
  const into: Record<string, string> = {}
  for (const s of [...sessions].sort((x, y) => Date.parse(x.at) - Date.parse(y.at))) {
    const { session: j, joined } = s.rest || s.sample ? { session: s, joined: false } : joinDay(kept, s)
    if (!joined) {
      kept.push(s)
      continue
    }
    kept[kept.findIndex((k) => k.id === j.id)] = j
    changed.add(j.id)
    remove.push(s.id)
    into[s.id] = j.id
  }
  return { put: kept.filter((k) => changed.has(k.id)), remove, into }
}
