import { fmtKg, fmtMinutes, fmtWork, LINE_NAME } from '../lib/format'
import { activeNiggles, adjust, marksFor, niggleName, niggleTitle, swapFor, type ActiveNiggle } from '../lib/bodyNotes'
import { isBodyweight } from '../lib/lifts'
import type { BodyNote, Plan, Report, Session, Suggestion } from '../lib/model'
import { PlanImport } from './PlanImport'
import { setFromDay } from '../lib/planImport'
import { ReportButton } from './ReportButton'
import { linesOf } from '../lib/parse'
import { draftDay, todayView, toStation } from '../lib/today'
import { dayKey, dayLabel } from '../lib/week'
import { Dials } from './Dials'
import { ArrowIcon, LockIcon, Rail } from './Log'
import { useShowWhere } from '../lib/showWhere'
import { unitLabel } from '../lib/units'

const fmtWhen = (d: Date) =>
  `${d.toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short' })}, ${d.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })}`

/** A session written in plain code from the person's own log (no model could be asked): its reason says so. */
const byCode = (s: Suggestion) => s.servedBy === 'on-device' && s.why.startsWith('From your own log')

const SERVED: Record<Suggestion['servedBy'], string> = {
  cloud: 'Written in the cloud',
  'on-device': 'Written on this device',
  sample: 'Sample session',
  you: 'Set by you',
}

/**
 * The next session: today's until something is logged today, then tomorrow's. Stored, so it reads with no
 * signal. Written once a day by a model, or edited, typed or imported by the person.
 */
export function PlanScreen({
  suggestions,
  sessions,
  onStart,
  onLog,
  onEdit,
  onType,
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
  onCoach,
  onPlanDay,
}: {
  suggestions: Suggestion[]
  sessions: Session[]
  onStart: (s: Suggestion) => void
  onLog: () => void
  /** Opens a session on the sheet to change it. */
  onEdit: (s: Suggestion) => void
  /** Opens an empty sheet to type a session for this day (the day of the session shown, else tomorrow). */
  onType: (forDay: string) => void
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
  /** Opens the coach, to talk the plan through. Missing when there is no cloud model. */
  onCoach?: () => void
  /** Sets a day of the imported plan as the session for a day, as the plan writes it. */
  onPlanDay?: (day: number, forDay: string) => void
}) {
  const now = new Date()
  const showWhere = useShowWhere()
  const view = todayView(suggestions, sessions, now)
  const niggles = activeNiggles(notes, now)
  // A plan day picked here is for the day of the session shown, else for tomorrow.
  const pickDay = view.kind === 'plan' ? view.suggestion.forDay : draftDay(now)
  const when = pickDay === dayKey(now) ? 'today' : 'tomorrow'
  const pick =
    onPlanDay && plan
      ? { label: `Do this ${when}`, setLabel: `Set for ${when}`, set: view.kind === 'plan' ? setFromDay(plan, view.suggestion) : -1, onPick: (day: number) => onPlanDay(day, pickDay) }
      : undefined
  const importer =
    onPlanSave && onPlanRemove ? (
      <PlanImport plan={plan} onSave={onPlanSave} onRemove={onPlanRemove} onReport={onReport} next={view.kind === 'plan' ? view.suggestion.lifts : undefined} pick={pick} />
    ) : null
  const change = (s?: Suggestion) => (
    <ChangePlan
      onCoach={onCoach}
      onEdit={s ? () => onEdit(s) : undefined}
      onType={() => onType(s?.forDay ?? draftDay(now))}
      importer={importer}
      onPlan={sessions.some((x) => !x.sample) ? onPlan : undefined}
      planning={planning}
      error={planError}
    />
  )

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
                    <span>{doneLines(s)}</span>
                    <span>{doneSummary(s)}</span>
                  </li>
                ))}
              </ul>
              <p>Tomorrow&rsquo;s session is written later today, while you are online. Or set it yourself.</p>
              <Remembered niggles={niggles} now={now} onEased={onEased} />
              {change()}
            </div>
          ) : (
            <div className="quiet">
              <h2>Nothing planned yet</h2>
              <p>
                {view.hasHistory
                  ? 'Once a day, a session for the next day is written from what you have logged. Or set one yourself.'
                  : 'Log a few workouts and a session for the next day is written from them. Or set one yourself.'}
              </p>
              <Remembered niggles={niggles} now={now} onEased={onEased} />
              {change()}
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
            {s.servedBy === 'you' ? <PencilIcon /> : s.servedBy === 'sample' ? <TagIcon /> : showWhere ? s.servedBy === 'cloud' ? <CloudIcon /> : <PhoneIcon /> : <SparkIcon />}
            <span>
              {showWhere || s.servedBy === 'you' || s.servedBy === 'sample' ? (byCode(s) ? 'Written from your log' : SERVED[s.servedBy]) : 'Suggested'}
              {s.servedBy !== 'sample' && `, ${fmtWhen(new Date(s.at))}`}
            </span>
            {onReport && (s.servedBy === 'cloud' || s.servedBy === 'on-device') && (
              <ReportButton
                onReport={(reason) =>
                  onReport({
                    kind: 'suggestion',
                    reason,
                    input: 'Counts from the last 28 days',
                    output: [s.why, ...s.lifts.map((l) => `${l.name} ${fmtWork(l)}`), ...(s.activities ?? []).map((a) => `${a.name} ${a.minutes} min`)].join('; '),
                    served: s.servedBy === 'cloud' ? 'cloud' : 'on-device',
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
                    <span>{unitLabel()}</span>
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
        <div className="row tight">
          <Rail kind="pass" />
          <p className="tally">
            {[s.lifts.length ? `${s.lifts.length} ${s.lifts.length === 1 ? 'lift' : 'lifts'}, ${sets} sets` : '', (s.activities ?? []).length ? `${(s.activities ?? []).map((a) => a.name).join(', ')}` : ''].filter(Boolean).join(' and ')}
          </p>
        </div>
        <div className="row tail">
          <Rail kind="pass" />
          {change(s)}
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

/** The lines a session is on, from what is in it: a session with lifts and a run is on Strength and Cardio. */
function doneLines(s: Session): string {
  const lines = linesOf(s.stations, s.classes)
  const names = (lines.length ? lines : [s.line]).map((l) => LINE_NAME[l])
  return names.length === 1 ? `${names[0]} line` : `${names.slice(0, -1).join(', ')} and ${names[names.length - 1]}`
}

function doneSummary(s: Session): string {
  const parts: string[] = []
  if (s.stations.length) parts.push(`${s.stations.length} ${s.stations.length === 1 ? 'lift' : 'lifts'}`)
  const minutes = s.classes.reduce((n, c) => n + c.minutes, 0)
  // The same activity twice in a day is said once with a count: "Run ×2", not "Run, Run".
  const counts = new Map<string, number>()
  for (const c of s.classes) counts.set(c.name, (counts.get(c.name) ?? 0) + 1)
  const named = [...counts].map(([name, n]) => (n > 1 ? `${name} ×${n}` : name))
  if (s.classes.length) parts.push(`${named.join(', ')}, ${fmtMinutes(minutes)}`)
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

const SparkIcon = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinejoin="round" aria-hidden="true">
    <path d="M12 3.500 13.900 10.100 20.500 12 13.900 13.900 12 20.500 10.100 13.900 3.500 12 10.100 10.100Z" />
  </svg>
)

const PencilIcon = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <path d="M4 20h4L19 9l-4-4L4 16Z" />
    <path d="M13.500 6.500l4 4" />
  </svg>
)

/**
 * The ways to set the next session: change the one shown, type one, import a plan from a photo or a PDF, or
 * have it written now. "Write it for me" needs a model and something logged.
 */
function ChangePlan({
  onCoach,
  onEdit,
  onType,
  importer,
  onPlan,
  planning,
  error,
}: {
  onCoach?: () => void
  onEdit?: () => void
  onType: () => void
  importer: React.ReactNode
  onPlan?: () => void
  planning?: boolean
  error?: string | null
}) {
  return (
    <section className="changeplan" aria-label="Change the plan">
      <h3>Change the plan</h3>
      {onCoach && (
        <button className="btn wide yes" onClick={onCoach}>
          Talk it through with the coach
        </button>
      )}
      {onEdit && (
        <button className="btn wide" onClick={onEdit}>
          Edit this session
        </button>
      )}
      <button className="btn wide" onClick={onType}>
        Type your own
      </button>
      {importer}
      {onPlan && (
        <button className="btn wide" disabled={planning} onClick={onPlan}>
          {planning ? 'Writing it…' : 'Write it for me'}
        </button>
      )}
      {error && (
        <p className="acerror" role="alert">
          {error}
        </p>
      )}
    </section>
  )
}

