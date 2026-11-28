import { useEffect, useRef, useState } from 'react'
import { importPlan } from '../lib/ai'
import { fmtWork } from '../lib/format'
import type { Plan, PlannedLift, Report } from '../lib/model'
import { kindOf, nextPlanDay, photoToJpeg, planLines, readingNote } from '../lib/planImport'
import { toBase64 } from '../lib/voice'
import { ReportButton } from './ReportButton'
import { useShowWhere } from '../lib/showWhere'

/** Setting a plan day as the next session: what the button says, what it says on the day already set, and that day. */
export interface Pick {
  label: string
  setLabel: string
  set: number
  onPick: (day: number) => void
}

type State = { kind: 'idle' } | { kind: 'reading'; from: 'pdf' | 'photo'; name: string } | { kind: 'review'; plan: Plan } | { kind: 'error'; text: string }

/**
 * A training plan from a photo or a PDF. The picture or file goes to the cloud to be read; what comes back is
 * shown here to be checked, and is only stored when the person saves it. A saved plan is what tomorrow's
 * session then follows.
 */
export function PlanImport({
  plan,
  onSave,
  onRemove,
  onReport,
  next,
  pick,
}: {
  /** The plan in use, if there is one. */
  plan: Plan | null
  /** The lifts of the session coming up, so the plan opens on the day it follows. */
  next?: PlannedLift[]
  onSave: (p: Plan) => void
  onRemove: (p: Plan) => void
  onReport?: (r: Omit<Report, 'id' | 'at'>) => void
  /** Sets a day of the plan as the next session, and what the button says ("Do this tomorrow"). */
  pick?: Pick
}) {
  const [state, setState] = useState<State>({ kind: 'idle' })
  const showWhere = useShowWhere()
  const input = useRef<HTMLInputElement>(null)
  const result = useRef<HTMLElement>(null)
  // The plan that was read comes into view to be checked, as the wait did.
  useEffect(() => {
    if (state.kind === 'review') result.current?.scrollIntoView({ block: 'start', behavior: 'smooth' })
  }, [state.kind])

  const read = async (file: File) => {
    const kind = kindOf(file)
    if ('error' in kind) return setState({ kind: 'error', text: kind.error })
    if (!navigator.onLine) return setState({ kind: 'error', text: 'Reading a plan needs a connection. Try again when you are online.' })
    setState({ kind: 'reading', from: kind.from === 'pdf' ? 'pdf' : 'photo', name: file.name })
    try {
      const data = kind.from === 'pdf' ? toBase64(new Uint8Array(await file.arrayBuffer())) : await photoToJpeg(file)
      const { plan: found } = await importPlan(data, kind.from === 'pdf' ? 'application/pdf' : 'image/jpeg')
      setState(found ? { kind: 'review', plan: found } : { kind: 'error', text: 'Could not find a training plan in that. Try a clearer photo of the page.' })
    } catch (e) {
      setState({
        kind: 'error',
        text: /quota|429|exhausted/i.test(String(e)) ? 'The free cloud allowance is used up for now. It resets daily.' : 'Could not read that just now. Try again in a moment.',
      })
    }
  }

  const picker = (
    <input
      ref={input}
      type="file"
      accept="image/*,application/pdf"
      hidden
      onChange={(e) => {
        const file = e.target.files?.[0]
        e.target.value = ''
        if (file) void read(file)
      }}
    />
  )

  if (state.kind === 'review') {
    const p = state.plan
    return (
      <section className="planbox review" aria-label="The plan that was read" ref={result}>
        <p className="source">
          <span className={showWhere ? 'servedtag cloud' : 'servedtag plain'}>
            Read {showWhere ? 'in the cloud ' : ''}from your {p.from === 'pdf' ? 'PDF' : 'photo'}
          </span>
          {onReport && (
            <ReportButton onReport={(reason) => onReport({ kind: 'plan', reason, input: `A ${p.from === 'pdf' ? 'PDF' : 'photo'} of a plan`, output: [p.title, ...planLines(p)].join('; '), served: 'cloud' })} />
          )}
        </p>
        <h3>{p.title}</h3>
        <Days plan={p} open="all" />
        <p className="plansmall">Check it against the page. Only the lifts are brought in: runs, rides and classes on it are not, and weights are not taken from it (yours come from what you log).</p>
        <div className="planacts">
          <button
            className="btn yes"
            onClick={() => {
              onSave(p)
              setState({ kind: 'idle' })
            }}
          >
            Save this plan
          </button>
          <button className="btn" onClick={() => setState({ kind: 'idle' })}>
            Discard
          </button>
        </div>
      </section>
    )
  }

  return (
    <section className={plan ? 'planbox' : 'planbox bare'} aria-label="Your plan">
      {picker}
      {plan && (
        <>
          <h3>Your plan: {plan.title}</h3>
          <Days plan={plan} open={next ? nextPlanDay(plan, next) : -1} pick={pick} />
          <p className="plansmall">Tomorrow&rsquo;s session follows it, or pick a day yourself.</p>
        </>
      )}
      {state.kind === 'reading' ? (
        <Reading from={state.from} name={state.name} where={showWhere} />
      ) : (
        <div className="planacts">
          <button className={plan ? 'btn' : 'btn wide'} onClick={() => input.current?.click()}>
            {plan ? 'Replace it' : 'Import a plan (photo or PDF)'}
          </button>
          {plan && (
            <button className="btn" onClick={() => onRemove(plan)}>
              Remove it
            </button>
          )}
        </div>
      )}
      {state.kind === 'error' && (
        <p className="acerror" role="alert">
          {state.text}
        </p>
      )}
      <p className="plansmall">The photo or PDF is sent to the cloud to be read, and is not kept. Pick one with nothing personal on it.</p>
    </section>
  )
}

/** A plan a day at a time: each day opens to its lifts, one to a row. */
function Days({ plan, open, pick }: { plan: Plan; open: number | 'all'; pick?: Pick }) {
  return (
    <div className="plandays">
      {plan.days.map((d, i) => (
        <details key={i} className="planday" open={open === 'all' || open === i || (open === -1 && plan.days.length === 1)}>
          <summary>
            <span className="pdname">{d.name}</span>
            <span className="pdcount">
              {d.lifts.length} {d.lifts.length === 1 ? 'lift' : 'lifts'}
            </span>
          </summary>
          <ol className="pdlifts">
            {d.lifts.map((l, j) => (
              <li key={j}>
                <span className="pdlift">{l.name}</span>
                <span className="pdwork">{fmtWork(l)}</span>
              </li>
            ))}
          </ol>
          {pick &&
            (pick.set === i ? (
              <p className="pdset">{pick.setLabel}</p>
            ) : (
              <button className="change pdpick" onClick={() => pick.onPick(i)}>
                {pick.label}
              </button>
            ))}
        </details>
      ))}
    </div>
  )
}

/**
 * The wait while a plan is read: a card that comes into view the moment a file is picked, with the file's name, a
 * station moving along a line, and what the wait usually is, updated as the seconds go by.
 */
function Reading({ from, name, where }: { from: 'pdf' | 'photo'; name: string; where: boolean }) {
  const [seconds, setSeconds] = useState(0)
  const card = useRef<HTMLDivElement>(null)
  useEffect(() => {
    card.current?.scrollIntoView({ block: 'center', behavior: 'smooth' })
    const started = Date.now()
    const tick = window.setInterval(() => setSeconds(Math.floor((Date.now() - started) / 1000)), 1000)
    return () => window.clearInterval(tick)
  }, [])
  return (
    <div className="importing" ref={card} role="status" aria-live="polite">
      <div className="importtrack" aria-hidden="true">
        <span />
      </div>
      <p className="importtitle">{where ? 'Reading your plan in the cloud' : 'Reading your plan'}</p>
      <p className="importfile">{name}</p>
      <p className="importnote">{readingNote(seconds, from)}</p>
    </div>
  )
}
