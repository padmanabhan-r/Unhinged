import { useEffect, useMemo, useState } from 'react'
import { writeSummary, type Served } from '../lib/ai'
import { firebaseConfigured } from '../lib/firebase'
import { fmtKg, fmtWork } from '../lib/format'
import type { Session, Suggestion } from '../lib/model'
import { factsKey, progress, progressFacts, progressLine } from '../lib/progress'
import { todayView } from '../lib/today'
import { Dials } from './Dials'
import { Insights } from './Insights'
import { ArrowIcon } from './Log'
import { useShowWhere } from '../lib/showWhere'

// The last summary a model wrote, kept so it is only asked for again when the facts behind it change.
const KEY = 'unhinged.summary.v1'
interface Written {
  key: string
  text: string
  served: Served
  at: string
}

function readWritten(): Written | null {
  try {
    const raw = localStorage.getItem(KEY)
    return raw ? (JSON.parse(raw) as Written) : null
  } catch {
    return null
  }
}

function keepWritten(w: Written): void {
  try {
    localStorage.setItem(KEY, JSON.stringify(w))
  } catch {
    // Storage full or blocked: it is asked for again next time.
  }
}

/** Up to three of a planned session's lifts and activities, as short lines. */
function items(s: Suggestion): Array<[string, string]> {
  const lifts = s.lifts.map((l): [string, string] => [l.name, [fmtWork(l), l.kg !== null ? `${fmtKg(l.kg)} kg` : ''].filter(Boolean).join(' · ')])
  const acts = (s.activities ?? []).map((a): [string, string] => [a.name, `${a.minutes} min`])
  return [...lifts, ...acts]
}

/**
 * The first screen: how the person is doing. A sentence on progress (counted in code, phrased by a model where
 * one can answer), the week's dials, what looks off, the next session, then the week map and best lifts.
 */
export function Home({ sessions, suggestions, onLog, onPlan }: { sessions: Session[]; suggestions: Suggestion[]; onLog: () => void; onPlan: () => void }) {
  const p = useMemo(() => progress(sessions, new Date()), [sessions])
  const facts = progressFacts(p)
  const key = factsKey(facts)
  const [written, setWritten] = useState<Written | null>(readWritten)
  const showWhere = useShowWhere()

  // A model phrases the facts: on this device when it can, in the cloud otherwise. Until it answers, and
  // whenever it cannot, the sentence written by code stands.
  useEffect(() => {
    if (p.empty || !firebaseConfigured || written?.key === key) return
    let live = true
    void writeSummary(facts).then((r) => {
      if (!r) return
      const w: Written = { key, text: r.text, served: r.served, at: new Date().toISOString() }
      keepWritten(w)
      if (live) setWritten(w)
    })
    return () => {
      live = false
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, p.empty])

  const model = written?.key === key ? written : null
  const view = todayView(suggestions, sessions, new Date())
  const next = view.kind === 'plan' ? view : null
  const shown = next ? items(next.suggestion) : []

  return (
    <>
      <main className="page home">
        {p.empty ? (
          <section className="homeempty">
            <h2>No workouts yet</h2>
            <p>Log your first one and your progress shows up here.</p>
          </section>
        ) : (
          <>
            <section className="homesum" aria-live="polite">
              <h3>How you&rsquo;re doing</h3>
              <p key={model ? 'model' : 'code'}>{model?.text ?? progressLine(p)}</p>
              {model && showWhere && <span className={`servedtag ${model.served}`}>{model.served === 'on-device' ? 'Written on this device' : 'Written in the cloud'}</span>}
            </section>
            <Dials sessions={sessions} active={null} drop={false} />
            {p.attention.length > 0 && (
              <section className="attention" aria-label="Needs attention">
                <h3>Needs attention</h3>
                <ul>
                  {p.attention.map((a) => (
                    <li key={a.kind + a.text} style={{ ['--line' as string]: `var(--${a.line})` }}>
                      <i aria-hidden="true" />
                      <span>{a.text}</span>
                    </li>
                  ))}
                </ul>
              </section>
            )}
          </>
        )}

        <section className="nextcard" aria-label="Next session">
          <h3>Next session</h3>
          {next ? (
            <button className="card" onClick={onPlan}>
              <b>{next.when === 'today' ? 'Today' : 'Tomorrow'}</b>
              <p className="why">{next.suggestion.why}</p>
              <ul>
                {shown.slice(0, 3).map(([name, work], i) => (
                  <li key={i}>
                    <span>{name}</span>
                    <span>{work}</span>
                  </li>
                ))}
              </ul>
              {shown.length > 3 && <p className="more">+ {shown.length - 3} more</p>}
              <span className="open">Open plan</span>
            </button>
          ) : (
            <div className="card quietcard">
              <p>Nothing planned yet</p>
              <button className="change" onClick={onPlan}>
                Plan it
              </button>
            </div>
          )}
        </section>

        {!p.empty && <Insights sessions={sessions} embedded />}
      </main>
      <div className="dock">
        <button className="save" onClick={onLog}>
          <span className="roundel" aria-hidden="true" />
          <span>Log a workout</span>
          <ArrowIcon />
        </button>
      </div>
    </>
  )
}
