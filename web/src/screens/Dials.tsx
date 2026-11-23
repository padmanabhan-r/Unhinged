import { useEffect, useState } from 'react'
import { against, GLYPH, roundUsual, type Usual } from '../lib/depth'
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
  usual,
  onOpen,
  count = false,
}: {
  sessions: Session[]
  active: Line | null
  /** 0 is this week, -1 the week before. */
  offset?: number
  /** Whether the active line's route runs down from its dial. */
  drop?: boolean
  /** The usual week, shown under each dial; null while there is not enough history yet. Left out: not shown. */
  usual?: Usual | null
  /** Makes each dial a button that opens its line. */
  onOpen?: (line: Line) => void
  /** Count the numbers up from zero as the rings sweep (the first time Home is shown each day). */
  count?: boolean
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
              <Wrap line={line} onOpen={onOpen} label={`${LINE_NAME[line]}, ${d.value} ${d.unit === 'min' ? 'minutes' : unit} this week. Open ${LINE_NAME[line]}`}>
              <div className="ring" aria-hidden="true" style={{ viewTransitionName: onOpen ? `dial-${line}` : undefined }}>
                <svg viewBox="0 0 74 74">
                  <circle cx="37" cy="37" r={R} className="groove" />
                  {d.filled > 0 && (
                    <circle cx="37" cy="37" r={R} className="arc" strokeDasharray={`${d.filled * C} ${C}`} transform="rotate(-90 37 37)" />
                  )}
                </svg>
                <div className="in">
                  <b>
                    <Count to={d.value} run={count} />
                  </b>
                  <small>{unit}</small>
                </div>
              </div>
              <span className="dname" aria-hidden="true">
                {LINE_NAME[line]}
              </span>
              {usual !== undefined && (
                <span className="dusual" aria-hidden="true">
                  {usual ? (
                    <>
                      Usual {roundUsual(usual.line[line], line)} <i>{GLYPH[against(d.value, usual.line[line])]}</i>
                    </>
                  ) : (
                    'Usual soon'
                  )}
                </span>
              )}
              </Wrap>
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

/** A dial as a button when it opens its line, otherwise as it is. */
function Wrap({ line, onOpen, label, children }: { line: Line; onOpen?: (line: Line) => void; label: string; children: React.ReactNode }) {
  if (!onOpen) return <>{children}</>
  return (
    <button className="dialbtn" aria-label={label} onClick={() => onOpen(line)}>
      {children}
    </button>
  )
}

const reduced = () => typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches

/** A number that counts up from zero on the rings' sweep curve, once, when asked to. */
export function Count({ to, run, ms = 700 }: { to: number; run: boolean; ms?: number }) {
  const [shown, setShown] = useState(() => (run && !reduced() ? 0 : to))
  useEffect(() => {
    if (!run || reduced()) return setShown(to)
    let frame = 0
    const start = performance.now()
    const tick = (t: number) => {
      const k = Math.min(1, (t - start) / ms)
      // The same ease-out as the rings: fast at first, settling at the end.
      const e = 1 - Math.pow(1 - k, 4)
      setShown(Math.round(to * e))
      if (k < 1) frame = requestAnimationFrame(tick)
    }
    frame = requestAnimationFrame(tick)
    return () => cancelAnimationFrame(frame)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [to])
  return <>{shown}</>
}
