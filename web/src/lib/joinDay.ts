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
