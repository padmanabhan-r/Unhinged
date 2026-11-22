import { fmtKg, fmtMinutes, fmtWork, LINE_NAME } from '../lib/format'
import { activeNiggles, adjust, marksFor, niggleName, niggleTitle, swapFor, type ActiveNiggle } from '../lib/bodyNotes'
import { isBodyweight } from '../lib/lifts'
import type { BodyNote, Plan, Report, Session, Suggestion } from '../lib/model'
import { PlanImport } from './PlanImport'
import { ReportButton } from './ReportButton'
import { linesOf } from '../lib/parse'
import { todayView, toStation } from '../lib/today'
import { dayLabel } from '../lib/week'
import { Dials } from './Dials'
import { ArrowIcon, LockIcon, Rail } from './Log'

const fmtWhen = (d: Date) =>
  `${d.toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short' })}, ${d.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })}`

const SERVED: Record<Suggestion['servedBy'], string> = {
  cloud: 'Written in the cloud',
  'on-device': 'Written on this phone',
  sample: 'Sample session',
}

/** The session suggested for today, or for tomorrow once today is logged. Stored, so it reads with no signal. */
export function Today({
  suggestions,
  sessions,
  onStart,
  onLog,
  onPlan,
  planning,
  planError,
  onReport,
  notes = [],
  onAdjust,
  onEased,
  plan = null,
  onPlanSave,
  onPlanRemove,
}: {
  suggestions: Suggestion[]
  sessions: Session[]
  onStart: (s: Suggestion) => void
  onLog: () => void
  /** Writes tomorrow's session now, or undefined when there is no model to ask. */
  onPlan?: () => void
  planning?: boolean
  planError?: string | null
  /** Stores a flag on a suggested session. */
  onReport?: (r: Omit<Report, 'id' | 'at'>) => void
  /** Notes about the body, kept on this device. The session is marked from them here, never in the cloud. */
  notes?: BodyNote[]
  /** Stores a session changed on this device: a lift swapped or left out. */
  onAdjust?: (s: Suggestion) => void
  /** The person says a remembered note no longer bothers them. */
  onEased?: (noteId: string) => void
  /** The imported plan in use, and how to store or remove one. Missing when there is no cloud model to read a plan. */
  plan?: Plan | null
  onPlanSave?: (p: Plan) => void
  onPlanRemove?: (p: Plan) => void
}) {
  const now = new Date()
  const view = todayView(suggestions, sessions, now)
  const niggles = activeNiggles(notes, now)
  const importer = onPlanSave && onPlanRemove ? <PlanImport plan={plan} onSave={onPlanSave} onRemove={onPlanRemove} onReport={onReport} /> : null

  if (view.kind !== 'plan') {
    return (
      <>
        <main className="page log today" style={{ ['--line' as string]: 'var(--porcelain-3)' }}>
          <Dials sessions={sessions} active={null} drop={false} />
          {view.kind === 'done' ? (
            <div className="quiet">
              <h2>Logged today</h2>
              <ul className="donelist">
                {view.sessions.map((s) => (
                  <li key={s.id} style={{ ['--line' as string]: `var(--${s.line})` }}>
                    <i />
                    <span>{LINE_NAME[s.line]} line</span>
                    <span>{doneSummary(s)}</span>
                  </li>
                ))}
              </ul>
              <p>Tomorrow&rsquo;s session is written in the evening, while you are online, and kept here for the gym.</p>
              <PlanButton onPlan={onPlan} planning={planning} error={planError} has={sessions.some((x) => !x.sample)} />
              <Remembered niggles={niggles} now={now} onEased={onEased} />
              {importer}
            </div>
          ) : (
            <div className="quiet">
              <h2>{view.hasHistory ? 'Nothing written for today' : 'No session yet'}</h2>
              <p>
                {view.hasHistory
                  ? 'A session for the next day is written each evening from what you have logged, while you are online. It is kept here, so it reads in the gym with no signal.'
                  : 'Log what you do for a few days. Each evening a session for the next day is written from it and kept here, so it reads in the gym with no signal.'}
              </p>
              <PlanButton onPlan={onPlan} planning={planning} error={planError} has={sessions.some((x) => !x.sample)} />
              <Remembered niggles={niggles} now={now} onEased={onEased} />
              {importer}
            </div>
          )}
        </main>
        <div className="dock">
          <button className="save" onClick={onLog}>
            <span className="roundel" aria-hidden="true" />
            <span>Log a session</span>
            <ArrowIcon />
          </button>
        </div>
      </>
    )
  }

  const s = view.suggestion
  const sets = s.lifts.reduce((n, l) => n + l.sets, 0)
  // Each station is drawn on its own line: lifts on Strength, an activity on the line it rides.
  const acts = s.activities ?? []
  const first = s.lifts.length ? 'strength' : (acts[0]?.line ?? s.line)
  const last = acts.length ? acts[acts.length - 1].line : first
  const ink = (l: string) => ({ ['--line' as string]: `var(--${l})` })
  const marks = marksFor(s, niggles)
  return (
    <>
      <main className="page log today" style={ink(first)}>
        <Dials sessions={sessions} active={first} />

        <div className="row">
          <Rail kind="origin" />
          <div className="words plan">
            <small>
              {view.when === 'today' ? 'Today' : 'Tomorrow'} on the {linesOf(s.lifts.map(toStation), acts.map((a) => ({ ...a, source: '' }))).map((l) => LINE_NAME[l]).join(' and ')} {s.lifts.length && acts.some((a) => a.line !== 'strength') ? 'lines' : 'line'}
            </small>
            <p className="plain">{s.why}</p>
          </div>
        </div>
        <div className="row tight">
          <Rail kind="pass" />
          <p className="source">
            {s.servedBy === 'cloud' ? <CloudIcon /> : s.servedBy === 'on-device' ? <PhoneIcon /> : <TagIcon />}
            <span>
              {SERVED[s.servedBy]}
              {s.servedBy !== 'sample' && `, ${fmtWhen(new Date(s.at))}`}
            </span>
            {onReport && s.servedBy !== 'sample' && (
              <ReportButton
                onReport={(reason) =>
                  onReport({
                    kind: 'suggestion',
                    reason,
                    input: 'Counts from the last 28 days',
                    output: [s.why, ...s.lifts.map((l) => `${l.name} ${fmtWork(l)}`), ...(s.activities ?? []).map((a) => `${a.name} ${a.minutes} min`)].join('; '),
                    served: s.servedBy,
                  })
                }
              />
            )}
          </p>
        </div>

        {s.lifts.map((l, i) => (
          <div className="row stn" key={i} style={ink('strength')}>
            <Rail kind="planned" ticks={l.sets} />
            <div className="stnbody" style={{ animationDelay: `${i * 50}ms` }}>
              <div className="r1">
                <h2>{l.name}</h2>
                {l.kg === null ? (
                  <span className="guess">
                    <em>{isBodyweight(l.name) ? 'Bodyweight' : 'Your call'}</em>
                  </span>
                ) : (
                  <span className="kg">
                    {fmtKg(l.kg)}
                    <span>kg</span>
                  </span>
                )}
              </div>
              <div className="r2">
                <span className="sr">{fmtWork(l)}</span>
                <span className="unit">{l.seconds !== null ? 'sets × hold' : 'sets × reps'}</span>
              </div>
              {(s.adjusted ?? []).some((a) => a.to === l.name) && (
                <p className="noted swapped">
                  <LockIcon /> In place of {(s.adjusted ?? []).find((a) => a.to === l.name)?.from}, changed on this device
                </p>
              )}
              {marks.lifts[i] && <Marked niggle={marks.lifts[i]} now={now} swap={swapFor(l, s, sessions, niggles, now)} onSwap={onAdjust ? (to) => onAdjust(adjust(s, i, to)) : undefined} />}
            </div>
          </div>
        ))}

        {(s.activities ?? []).map((a, i) => (
          <div className="row stn klass" key={'a' + i} style={ink(a.line)}>
            <Rail kind="class" />
            <div className="stnbody" style={{ animationDelay: `${(s.lifts.length + i) * 50}ms` }}>
              <div className="r1">
                <h2>{a.name}</h2>
                <span className="kg">
                  {a.minutes}
                  <span>min</span>
                </span>
              </div>
              <div className="r2">
                <span className="unit">{LINE_NAME[a.line]} line</span>
              </div>
              {marks.activities[i] && <Marked niggle={marks.activities[i]} now={now} />}
            </div>
          </div>
        ))}

        <div style={{ display: 'contents', ...ink(last) }}>
        {(s.adjusted ?? []).some((a) => a.to === null) && (
          <div className="row tight">
            <Rail kind="pass" />
            <p className="noted swapped">
              <LockIcon /> Left out on this device: {(s.adjusted ?? []).filter((a) => a.to === null).map((a) => a.from).join(', ')}
            </p>
          </div>
        )}
        {niggles.length > 0 && (
          <div className="row tight">
            <Rail kind="pass" />
            <Remembered niggles={niggles} now={now} onEased={onEased} />
          </div>
        )}
        {importer && (
          <div className="row tight">
            <Rail kind="pass" />
            {importer}
          </div>
        )}

        <div className="row tail">
          <Rail kind="pass" />
          <p className="tally">
            {[s.lifts.length ? `${s.lifts.length} ${s.lifts.length === 1 ? 'lift' : 'lifts'}, ${sets} sets` : '', (s.activities ?? []).length ? `${(s.activities ?? []).map((a) => a.name).join(', ')}` : ''].filter(Boolean).join(' and ')}
          </p>
        </div>
        </div>
      </main>

      <div className="dock">
        <button className="save" onClick={() => onStart(s)}>
          <span className="roundel" aria-hidden="true" />
          <span>{view.when === 'today' ? 'Start this session' : 'Do it now instead'}</span>
          <ArrowIcon />
        </button>
      </div>
    </>
  )
}

const when = (at: string, now: Date) => {
  const label = dayLabel(new Date(at), now)
  return label === 'Today' || label === 'Yesterday' ? label.toLowerCase() : `on ${label}`
}

/** A line under a lift or an activity that a remembered note touches. It states what was noted and offers a choice; it does not advise. */
function Marked({ niggle, now, swap, onSwap }: { niggle: ActiveNiggle; now: Date; swap?: Suggestion['lifts'][number] | null; onSwap?: (to: Suggestion['lifts'][number] | null) => void }) {
  return (
    <div className="noted">
      <p>
        <LockIcon /> You noted your {niggleName(niggle)} {when(niggle.at, now)}.
      </p>
      {onSwap && (
        <div className="notedacts">
          {swap && (
            <button className="change" onClick={() => onSwap(swap)}>
              Swap for {swap.name}
            </button>
          )}
          <button className="change" onClick={() => onSwap(null)}>
            Leave it out
          </button>
        </div>
      )}
    </div>
  )
}

/** What the app is remembering about the body, with a way to say it has passed. Kept on this device. */
function Remembered({ niggles, now, onEased }: { niggles: ActiveNiggle[]; now: Date; onEased?: (noteId: string) => void }) {
  if (!niggles.length) return null
  return (
    <section className="remembered" aria-label="Remembered on this device">
      <h3>
        <LockIcon /> Remembered on this device
      </h3>
      <ul>
        {niggles.map((n) => (
          <li key={n.noteId + n.area + (n.side ?? '')}>
            <span>
              <b>{niggleTitle(n)}</b>, noted {when(n.at, now)}: <i>{n.note}</i>
            </span>
            {onEased && (
              <button className="change" onClick={() => onEased(n.noteId)}>
                Gone now
              </button>
            )}
          </li>
        ))}
      </ul>
    </section>
  )
}

function doneSummary(s: Session): string {
  const parts: string[] = []
  if (s.stations.length) parts.push(`${s.stations.length} ${s.stations.length === 1 ? 'lift' : 'lifts'}`)
  const minutes = s.classes.reduce((n, c) => n + c.minutes, 0)
  if (s.classes.length) parts.push(`${s.classes.map((c) => c.name).join(', ')}, ${fmtMinutes(minutes)}`)
  return parts.join(' · ')
}

const CloudIcon = () => (
  <svg width="18" height="16" viewBox="0 0 26 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinejoin="round" aria-hidden="true">
    <path d="M7.500 19a5 5 0 0 1-.6-9.960A7 7 0 0 1 20.300 10.500 4.300 4.300 0 0 1 19.500 19Z" />
  </svg>
)

const PhoneIcon = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true">
    <rect x="6.500" y="2.500" width="11" height="19" rx="2.500" />
    <path d="M10.500 18h3" />
  </svg>
)

const TagIcon = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinejoin="round" aria-hidden="true">
    <path d="M3.500 12.500V4.500h8l9 9-8 8Z" />
    <circle cx="8" cy="9" r="1.200" fill="currentColor" />
  </svg>
)

/** Writes tomorrow's session now, instead of waiting for the evening. Needs a connection and something logged. */
function PlanButton({ onPlan, planning, error, has }: { onPlan?: () => void; planning?: boolean; error?: string | null; has: boolean }) {
  if (!onPlan || !has) return null
  return (
    <div className="planbtn">
      <button className="btn wide" disabled={planning} onClick={onPlan}>
        {planning ? 'Writing tomorrow’s session' : 'Write tomorrow’s session now'}
      </button>
      {error && (
        <p className="acerror" role="alert">
          {error}
        </p>
      )}
    </div>
  )
}

