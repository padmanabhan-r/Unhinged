import type { Line } from './lifts'
import type { Session } from './model'

const LINES: Line[] = ['strength', 'cardio', 'sport', 'mobility']
const NAME: Record<Line, string> = { strength: 'Strength', cardio: 'Cardio', sport: 'Sport', mobility: 'Mobility' }

/**
 * What a saved session holds, line by line: "2 lifts on the Strength line", or "1 lift on Strength and 1 activity on
 * Cardio" when it spans several. The same as savedSummary in android/.../ui/LogState.kt.
 */
export function savedLine(s: Session): string {
  const parts = LINES.flatMap((line) => {
    const n = line === 'strength' ? s.stations.length : s.classes.filter((c) => c.line === line).length
    if (!n) return []
    const noun = line === 'strength' ? (n === 1 ? 'lift' : 'lifts') : n === 1 ? 'activity' : 'activities'
    return [{ text: `${n} ${noun}`, line }]
  })
  if (parts.length === 1) return `${parts[0].text} on the ${NAME[parts[0].line]} line`
  const each = parts.map((p) => `${p.text} on ${NAME[p.line]}`)
  return each.length > 1 ? `${each.slice(0, -1).join(', ')} and ${each[each.length - 1]}` : ''
}
