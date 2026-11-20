import { LINE_NAME, LINES } from '../lib/format'
import { lineDials, weekRange, weekTotals } from '../lib/insights'
import type { Line } from '../lib/lifts'
import type { Session } from '../lib/model'
import { useWidth } from '../lib/useWidth'

const R = 31
const C = 2 * Math.PI * R

/**
 * The week at a glance: one dial for each of the four lines, in the line's own colour. Strength shows
 * sets; Cardio, Sport and Mobility show minutes. The ring fills by how many of the seven days that line
 * was active. When a line is active now, today's route drops out from under its dial onto the rail below.
 */
export function Dials({
  sessions,
  active,
  offset = 0,
  drop = true,
}: {
  sessions: Session[]
  active: Line | null
  /** 0 is this week, -1 the week before. */
  offset?: number
  /** Whether the active line's route runs down from its dial. */
  drop?: boolean
}) {
  const [ref, w] = useWidth<HTMLDivElement>(412)
  const { start, end } = weekRange(new Date(), offset)
  const dials = lineDials(weekTotals(sessions, start, end))

  // Where each dial sits, so the route can start under the right one. Matches the CSS: the first dial
  // is centred on the rail, the rest are spread to the right edge.
  const size = w <= 340 ? 64 : 74
  const railX = 52
  const left = railX - size / 2
  const right = w <= 340 ? 12 : 22
  const gap = (w - left - right - size * 4) / 3
  const cx = (i: number) => left + size / 2 + i * (size + gap)
  const i = active ? LINES.indexOf(active) : -1

  return (
    <div className="dials" ref={ref} style={{ ['--dial' as string]: `${size}px` }}>
      <ul>
        {LINES.map((line) => {
          const d = dials[line]
          const unit = d.unit === 'min' ? 'min' : d.value === 1 ? 'set' : 'sets'
          return (
            <li
              key={line}
              className={line === active ? 'on' : undefined}
              style={{ ['--ink' as string]: `var(--${line})` }}
              aria-label={`${LINE_NAME[line]}: ${d.value} ${d.unit === 'min' ? 'minutes' : unit}, on ${d.days} of 7 days`}
            >
              <div className="ring" aria-hidden="true">
                <svg viewBox="0 0 74 74">
                  <circle cx="37" cy="37" r={R} className="groove" />
                  {d.filled > 0 && (
                    <circle cx="37" cy="37" r={R} className="arc" strokeDasharray={`${d.filled * C} ${C}`} transform="rotate(-90 37 37)" />
                  )}
                </svg>
                <div className="in">
                  <b>{d.value}</b>
                  <small>{unit}</small>
                </div>
              </div>
              <span className="dname" aria-hidden="true">
                {LINE_NAME[line]}
              </span>
            </li>
          )
        })}
      </ul>
      {drop && (
        <svg className="droproute" width={w} height="34" aria-hidden="true">
          {i >= 0 && (
            <path
              key={active}
              d={i === 0 ? `M${railX} 0V34` : `M${cx(i)} 0V4L${cx(i) - 10} 14H${railX + 10}L${railX} 24V34`}
              stroke={`var(--${active})`}
              strokeWidth="10"
              strokeLinejoin="round"
              fill="none"
              pathLength="1"
            />
          )}
        </svg>
      )}
    </div>
  )
}
