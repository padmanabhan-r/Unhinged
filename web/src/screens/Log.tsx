import { useEffect, useMemo, useRef, useState } from 'react'
import { fmtDate, fmtKg, fmtWork, LINE_NAME, LINES } from '../lib/format'
import type { Line } from '../lib/lifts'
import type { ClassBlock, Session, Station, Suggestion } from '../lib/model'
import { readLine, sessionLine } from '../lib/parse'
import {
  applyClassEdit,
  applyEdit,
  blankClass,
  blankStation,
  changedByHand,
  clamp,
  classChangedByHand,
  LIMITS,
  openQuestion,
  type ClassEdit,
  type Edit,
} from '../lib/sheet'
import { toStation } from '../lib/today'
import { useWidth } from '../lib/useWidth'
import { lastWeightFrom, weekStops } from '../lib/week'

const DAYS = ['M', 'T', 'W', 'T', 'F', 'S', 'S']

type Field = 'name' | 'sets' | 'work' | 'kg'

type ByHand = 'added' | 'changed' | null

/** One row of the confirm sheet: a lift or a class as shown, and where it came from. */
interface LiftItem {
  kind: 'lift'
  key: string
  shown: Station
  edit: Edit | undefined
  byHand: ByHand
}

interface ClassItem {
  kind: 'class'
  key: string
  shown: ClassBlock
  edit: ClassEdit | undefined
  byHand: ByHand
}

type Item = LiftItem | ClassItem

export function Log({
  sessions,
  onSave,
  revise,
  plan,
  onCancel,
}: {
  sessions: Session[]
  onSave: (s: Session) => void
  /** A saved session being changed. Its lifts and classes start on the sheet; new words add to it. */
  revise?: Session
  /** A suggested session being started. Its lifts start on the sheet, to be checked and saved as done. */
  plan?: Suggestion
  onCancel?: () => void
}) {
  const [words, setWords] = useState('')
  const [edits, setEdits] = useState<Record<string, Edit>>({})
  const [classEdits, setClassEdits] = useState<Record<string, ClassEdit>>({})
  const [added, setAdded] = useState<Array<{ key: string; kind: Item['kind'] }>>([])
  const [editing, setEditing] = useState<{ key: string; field: Field } | null>(null)
  const [saved, setSaved] = useState<Session | null>(null)
  const field = useRef<HTMLTextAreaElement>(null)
  const nextId = useRef(0)

  const lastWeight = useMemo(() => lastWeightFrom(sessions), [sessions])
  const read = useMemo(() => readLine(words, lastWeight), [words, lastWeight])

  // The sheet: what was read from the words, then anything added by hand, minus anything removed.
  const items: Item[] = []
  const pushLift = (key: string, from: Station, hand: boolean) => {
    const edit = edits[key]
    if (edit?.removed) return
    items.push({ kind: 'lift', key, shown: applyEdit(from, edit), edit, byHand: hand ? 'added' : changedByHand(edit) ? 'changed' : null })
  }
  const pushClass = (key: string, from: ClassBlock, hand: boolean) => {
    const edit = classEdits[key]
    if (edit?.removed) return
    items.push({ kind: 'class', key, shown: applyClassEdit(from, edit), edit, byHand: hand ? 'added' : classChangedByHand(edit) ? 'changed' : null })
  }
  plan?.lifts.forEach((l, i) => pushLift(`plan#${i}`, toStation(l), false))
  revise?.stations.forEach((st, i) => pushLift(`saved-lift#${i}`, st, false))
  revise?.classes.forEach((c, i) => pushClass(`saved-class#${i}`, c, false))
  read.forEach((r, i) => {
    if (r.kind === 'lift') pushLift(`${r.station.source}#${i}`, r.station, false)
    else pushClass(`${r.block.source}#${i}`, r.block, false)
  })
  for (const a of added) {
    if (a.kind === 'lift') pushLift(a.key, blankStation(), true)
    else pushClass(a.key, blankClass(), true)
  }

  // Something added by hand has no name until the user gives it one; it is not part of the session yet.
  const stations = items.flatMap((it) => (it.kind === 'lift' && it.shown.name ? [it.shown] : []))
  const classes = items.flatMap((it) => (it.kind === 'class' && it.shown.name ? [it.shown] : []))
  const questions = items.map((it) => (it.kind === 'lift' && it.shown.name ? openQuestion(it.shown, it.edit) : null))
  const open = questions.filter(Boolean).length
  const firstOpen = questions.findIndex(Boolean)
  const count = stations.length + classes.length

  const line = count ? sessionLine(stations, classes) : null
  const now = new Date()
  const stops = weekStops(sessions, now)

  const patch = (key: string, e: Edit) => setEdits((all) => ({ ...all, [key]: { ...all[key], ...e } }))
  const patchClass = (key: string, e: ClassEdit) =>
    setClassEdits((all) => ({ ...all, [key]: { ...all[key], ...e } }))

  const addByHand = (kind: Item['kind']) => {
    const key = `hand#${nextId.current++}`
    setAdded((all) => [...all, { key, kind }])
    setEditing({ key, field: 'name' })
    setSaved(null)
  }

  const closeEditor = (it: LiftItem, typedName: string) => {
    // An added lift that was never named is dropped rather than left as an empty station.
    if (!it.shown.name && !typedName) patch(it.key, { removed: true })
    else if (it.shown.kg !== null || it.edit?.kgChecked === undefined) patch(it.key, { kgChecked: true })
    setEditing(null)
  }

  const save = () => {
    if (!line || !count) return
    const s: Session = revise
      ? { ...revise, words: [revise.words, words.trim()].filter(Boolean).join(', '), line, stations, classes }
      : {
          id: crypto.randomUUID(),
          at: new Date().toISOString(),
          words: words.trim(),
          line,
          stations,
          classes,
          readBy: read.length ? 'rules' : 'manual',
        }
    onSave(s)
    setSaved(s)
    setWords('')
    setEdits({})
    setClassEdits({})
    setAdded([])
    setEditing(null)
    field.current?.focus()
  }

  return (
    <>
      <main className="page log" style={{ ['--line' as string]: line ? `var(--${line})` : 'var(--porcelain-3)' }}>
        <Network stops={stops} active={line} today={(now.getDay() + 6) % 7} />

        {items.length === 0 && !revise && !plan && (
          <div className="row start">
            <Rail kind="origin" />
            <div className="hint">
              {saved ? (
                <p className="savedmsg" role="status">
                  Saved. {savedSummary(saved)} on the {LINE_NAME[saved.line]} line.
                </p>
              ) : null}
              <p>
                Type what you did, the way you would text it.
                <br />
                <i>bench 4x8 @60, ohp 3x10 @30</i>
                <br />
                <i>pilates 50 min</i>
              </p>
            </div>
          </div>
        )}

        {read.length > 0 && (
          <>
            <div className="row">
              <Rail kind={revise || plan ? 'pass' : 'origin'} />
              <div className="words">
                <small>{revise || plan ? 'You added' : 'You typed'}</small>
                <p>{words.trim()}</p>
              </div>
            </div>
            <div className="row tight">
              <Rail kind="pass" />
              <p className="source">
                <PhoneIcon /> Read on this phone
              </p>
            </div>
          </>
        )}

        {revise && (
          <div className="row">
            <Rail kind="origin" />
            <div className="words revising">
              <small>Changing {fmtDate(new Date(revise.at))}</small>
              {revise.words && <p>{revise.words}</p>}
              <button className="change" onClick={onCancel}>
                Cancel
              </button>
            </div>
          </div>
        )}

        {plan && (
          <div className="row">
            <Rail kind="origin" />
            <div className="words revising">
              <small>Suggested session</small>
              <p className="plain">Change anything that went differently, then save.</p>
              <button className="change" onClick={onCancel}>
                Cancel
              </button>
            </div>
          </div>
        )}

        {!revise && !plan && read.length === 0 && items.length > 0 && (
          <div className="row tight">
            <Rail kind="origin" />
            <p className="source byhand">Entered by hand</p>
          </div>
        )}

        {items.map((it, i) => {
          const q = questions[i]
          const dashed = firstOpen !== -1 && i >= firstOpen
          const isEditing = editing?.key === it.key
          if (it.kind === 'class')
            return (
              <ClassRow
                key={it.key}
                item={it}
                dashed={dashed}
                editing={isEditing}
                onEdit={() => setEditing({ key: it.key, field: 'name' })}
                onPatch={(e) => patchClass(it.key, e)}
                onDone={(typedName) => {
                  if (!it.shown.name && !typedName) patchClass(it.key, { removed: true })
                  setEditing(null)
                }}
                onRemove={() => {
                  patchClass(it.key, { removed: true })
                  setEditing(null)
                }}
              />
            )
          return (
            <StationRow
              key={it.key}
              item={it}
              question={isEditing ? null : q}
              dashed={dashed}
              editing={isEditing ? editing.field : null}
              onEdit={(f) => setEditing({ key: it.key, field: f })}
              onPatch={(e) => patch(it.key, e)}
              onDone={(typedName) => closeEditor(it, typedName)}
              onRemove={() => {
                patch(it.key, { removed: true })
                setEditing(null)
              }}
            />
          )
        })}

        <div className={`row tail${firstOpen !== -1 ? ' dashed' : ''}${items.length ? '' : ' bare'}`}>
          <Rail kind={items.length ? 'pass' : 'none'} />
          <div className="adds">
            <button className="addlift" onClick={() => addByHand('lift')}>
              <PlusIcon /> Add a lift
            </button>
            <button className="addlift" onClick={() => addByHand('class')}>
              <PlusIcon /> Add a class
            </button>
          </div>
        </div>
      </main>

      <div className="dock">
        <div className="entry">
          <textarea
            ref={field}
            className="field"
            rows={1}
            value={words}
            placeholder={revise || plan ? 'Add to this session' : 'Say what you did'}
            aria-label="Say what you did"
            autoFocus
            onChange={(e) => {
              setWords(e.target.value)
              setSaved(null)
            }}
            onKeyDown={(e) => {
              if (e.key === 'Enter' && (e.metaKey || e.ctrlKey)) save()
            }}
          />
          <p className="keys" aria-hidden="true">
            <kbd>{/Mac|iPhone|iPad/.test(navigator.platform) ? 'Cmd' : 'Ctrl'}</kbd> <kbd>Enter</kbd> saves
          </p>
        </div>
        <button className="save" disabled={!count} onClick={save}>
          <span className="roundel" aria-hidden="true" />
          <span>
            {revise ? 'Save changes' : 'Save session'}
            {open > 0 ? `, ${open} to check` : ''}
          </span>
          <ArrowIcon />
        </button>
      </div>
    </>
  )
}

function savedSummary(s: Session): string {
  const parts: string[] = []
  if (s.stations.length) parts.push(`${s.stations.length} ${s.stations.length === 1 ? 'lift' : 'lifts'}`)
  if (s.classes.length) parts.push(`${s.classes.length} ${s.classes.length === 1 ? 'class' : 'classes'}`)
  return parts.join(' and ')
}

/* ------------------------------------------------------- one station */

function StationRow({
  item,
  question,
  dashed,
  editing,
  onEdit,
  onPatch,
  onDone,
  onRemove,
}: {
  item: LiftItem
  question: ReturnType<typeof openQuestion>
  dashed: boolean
  editing: Field | null
  onEdit: (f: Field) => void
  onPatch: (e: Edit) => void
  onDone: (typedName: string) => void
  onRemove: () => void
}) {
  const s = item.shown
  const kgOpen = question === 'kg-guess' || question === 'kg-missing'
  return (
    <div className={`row stn${dashed ? ' dashed' : ''}`}>
      <Rail kind={question || !s.name ? 'open' : 'station'} ticks={s.name ? s.sets : 0} />
      {editing ? (
        <Editor station={s} edit={item.edit} focus={editing} onPatch={onPatch} onDone={onDone} onRemove={onRemove} />
      ) : (
        <div className="stnbody">
          <div className="r1">
            <h2>
              <button className="tap" onClick={() => onEdit('name')} aria-label={`${s.name}, change the lift`}>
                {s.name}
              </button>
            </h2>
            <button
              className={`tap${kgOpen || s.kg === null ? ' guess' : ''}`}
              onClick={() => onEdit('kg')}
              aria-label={s.kg === null ? 'No weight, set one' : `${fmtKg(s.kg)} kilos, change the weight`}
            >
              {question === 'kg-guess' && <em>Guess</em>}
              {s.kg === null ? (
                <em>{kgOpen ? 'No weight' : 'Bodyweight'}</em>
              ) : (
                <span className="kg">
                  {fmtKg(s.kg)}
                  <span>kg</span>
                </span>
              )}
            </button>
          </div>
          <div className="r2">
            <button className="tap sr" onClick={() => onEdit('sets')} aria-label={`${fmtWork(s)}, change sets and reps`}>
              {fmtWork(s)}
            </button>
            {item.byHand ? (
              <span className="hand">{item.byHand === 'added' ? 'Added by hand' : 'Changed by hand'}</span>
            ) : (
              <span className="unit">{s.seconds !== null ? 'sets × hold' : 'sets × reps'}</span>
            )}
            <button className="change" onClick={() => onEdit('name')}>
              Change
            </button>
          </div>
          {kgOpen && (
            <WeightNotice
              kg={s.kg}
              onYes={() => onPatch({ kgChecked: true })}
              onChange={() => onEdit('kg')}
              onNone={() => onPatch({ kg: null, kgChecked: true })}
            />
          )}
          {question === 'lift' && <LineNotice name={s.name} onPick={(line) => onPatch({ line })} />}
        </div>
      )}
    </div>
  )
}

/* --------------------------------------------------------- one class */

/** A class on the route: a long station, because it is a stretch of time and not a count of sets. */
function ClassRow({
  item,
  dashed,
  editing,
  onEdit,
  onPatch,
  onDone,
  onRemove,
}: {
  item: ClassItem
  dashed: boolean
  editing: boolean
  onEdit: () => void
  onPatch: (e: ClassEdit) => void
  onDone: (typedName: string) => void
  onRemove: () => void
}) {
  const c = item.shown
  return (
    <div className={`row stn klass${dashed ? ' dashed' : ''}`}>
      <Rail kind={c.name ? 'class' : 'open'} />
      {editing ? (
        <ClassEditor block={c} onPatch={onPatch} onDone={onDone} onRemove={onRemove} />
      ) : (
        <div className="stnbody">
          <div className="r1">
            <h2>
              <button className="tap" onClick={onEdit} aria-label={`${c.name}, change the class`}>
                {c.name}
              </button>
            </h2>
            <button className="tap" onClick={onEdit} aria-label={`${c.minutes} minutes, change the time`}>
              <span className="kg">
                {c.minutes}
                <span>min</span>
              </span>
            </button>
          </div>
          <div className="r2">
            <span className="unit">Class on the {LINE_NAME[c.line]} line</span>
            {item.byHand && <span className="hand">{item.byHand === 'added' ? 'Added by hand' : 'Changed by hand'}</span>}
            <button className="change" onClick={onEdit}>
              Change
            </button>
          </div>
        </div>
      )}
    </div>
  )
}

function ClassEditor({
  block: c,
  onPatch,
  onDone,
  onRemove,
}: {
  block: ClassBlock
  onPatch: (e: ClassEdit) => void
  onDone: (typedName: string) => void
  onRemove: () => void
}) {
  const [name, setName] = useState(c.name)
  const box = useRef<HTMLFormElement>(null)

  useEffect(() => {
    box.current?.scrollIntoView({ block: 'nearest', behavior: 'smooth' })
  }, [])

  const commitName = () => {
    if (name.trim() && name.trim().toLowerCase() !== c.name.toLowerCase()) onPatch({ name: name.trim() })
  }

  return (
    <form
      ref={box}
      className="edit"
      onSubmit={(e) => {
        e.preventDefault()
        commitName()
        onDone(name.trim())
      }}
    >
      <label className="namefield">
        <span>Class</span>
        <input
          value={name}
          placeholder="Which class?"
          autoFocus={!c.name}
          autoCapitalize="words"
          autoComplete="off"
          enterKeyHint="done"
          onChange={(e) => setName(e.target.value)}
          onBlur={commitName}
        />
      </label>

      <div className="erow">
        <span>Minutes</span>
        <Stepper label="minutes" value={c.minutes} limits={LIMITS.minutes} onSet={(n) => onPatch({ minutes: n ?? 45 })} />
      </div>

      <div className="erow lineask">
        <span>Line</span>
        <LinePicker value={c.line} onPick={(line) => onPatch({ line })} />
      </div>

      <div className="efoot">
        <button type="button" className="btn" onClick={onRemove}>
          Remove
        </button>
        <button className="btn yes">Done</button>
      </div>
    </form>
  )
}

/** The left gutter of a row: this row's piece of the route, and what sits on it. */
export function Rail({
  kind,
  ticks = 0,
}: {
  kind: 'origin' | 'pass' | 'station' | 'open' | 'class' | 'planned' | 'none'
  ticks?: number
}) {
  return (
    <div className="rail" aria-hidden="true">
      {kind !== 'none' && <span className="track" />}
      {kind === 'origin' && <span className="origin" />}
      {kind === 'station' && <span className="dot" />}
      {kind === 'open' && <span className="dot open" />}
      {kind === 'class' && <span className="dot long" />}
      {kind === 'planned' && <span className="dot planned" />}
      {ticks > 0 && (
        <span className="ticks">
          {Array.from({ length: Math.min(ticks, 8) }, (_, i) => (
            <i key={i} style={{ animationDelay: `${120 + i * 45}ms` }} />
          ))}
        </span>
      )}
    </div>
  )
}

/* ---------------------------------------------------------- notices */

function WeightNotice({
  kg,
  onYes,
  onChange,
  onNone,
}: {
  kg: number | null
  onYes: () => void
  onChange: () => void
  onNone: () => void
}) {
  if (kg === null)
    return (
      <div className="ask">
        <p>No weight typed.</p>
        <div className="btns">
          <button className="btn" onClick={onNone}>
            None
          </button>
          <button className="btn yes" onClick={onChange}>
            Set
          </button>
        </div>
      </div>
    )
  return (
    <div className="ask">
      <p>
        <b>
          {fmtKg(kg)}
          <span>kg,</span>
        </b>
        like last time?
      </p>
      <div className="btns">
        <button className="btn yes" onClick={onYes}>
          Yes
        </button>
        <button className="btn" onClick={onChange}>
          Change
        </button>
      </div>
    </div>
  )
}

function LineNotice({ name, onPick }: { name: string; onPick: (l: Line) => void }) {
  return (
    <div className="ask stack">
      <p>
        <b>{name}</b> is new. Which line?
      </p>
      <LinePicker value={null} onPick={onPick} />
    </div>
  )
}

function LinePicker({ value, onPick }: { value: Line | null; onPick: (l: Line) => void }) {
  return (
    <div className="lines" role="group" aria-label="Line">
      {LINES.map((l) => (
        <button
          type="button"
          key={l}
          className={l === value ? 'on' : undefined}
          aria-pressed={l === value}
          style={{ ['--ink' as string]: `var(--${l})` }}
          onClick={() => onPick(l)}
        >
          <i />
          {LINE_NAME[l]}
        </button>
      ))}
    </div>
  )
}

/* ----------------------------------------------------------- editor */

function Editor({
  station: s,
  edit,
  focus,
  onPatch,
  onDone,
  onRemove,
}: {
  station: Station
  edit: Edit | undefined
  focus: Field
  onPatch: (e: Edit) => void
  /** Called with the name as typed, which may not have reached the station yet. */
  onDone: (typedName: string) => void
  onRemove: () => void
}) {
  const [name, setName] = useState(s.name)
  const box = useRef<HTMLFormElement>(null)
  const timed = s.seconds !== null
  const unknown = s.guess.includes('lift') || (!!s.name && edit?.line !== undefined)

  useEffect(() => {
    box.current?.scrollIntoView({ block: 'nearest', behavior: 'smooth' })
  }, [])

  const commitName = () => {
    if (name.trim() && name.trim().toLowerCase() !== s.name.toLowerCase()) onPatch({ name: name.trim(), line: undefined })
  }

  return (
    <form
      ref={box}
      className="edit"
      onSubmit={(e) => {
        e.preventDefault()
        commitName()
        onDone(name.trim())
      }}
    >
      <label className="namefield">
        <span>Lift</span>
        <input
          value={name}
          placeholder="Which lift?"
          autoFocus={focus === 'name'}
          autoCapitalize="words"
          autoComplete="off"
          enterKeyHint="done"
          onChange={(e) => setName(e.target.value)}
          onBlur={commitName}
        />
      </label>

      {unknown && s.name && (
        <div className="erow lineask">
          <span>Line</span>
          <LinePicker value={edit?.line ?? null} onPick={(line) => onPatch({ line })} />
        </div>
      )}

      <div className="erow">
        <span>Sets</span>
        <Stepper
          label="sets"
          value={s.sets}
          limits={LIMITS.sets}
          autoFocus={focus === 'sets'}
          onSet={(n) => onPatch({ sets: n ?? 1 })}
        />
      </div>

      <div className="erow">
        <span className="unitpick" role="group" aria-label="Count reps or time">
          <button type="button" className={timed ? undefined : 'on'} aria-pressed={!timed} onClick={() => onPatch({ seconds: null, reps: s.reps ?? 10 })}>
            Reps
          </button>
          <button type="button" className={timed ? 'on' : undefined} aria-pressed={timed} onClick={() => onPatch({ seconds: s.seconds ?? 30 })}>
            Time
          </button>
        </span>
        {timed ? (
          <Stepper label="seconds" value={s.seconds} limits={LIMITS.seconds} onSet={(n) => onPatch({ seconds: n ?? 30 })} />
        ) : (
          <Stepper
            label="reps"
            value={s.reps}
            limits={LIMITS.reps}
            autoFocus={focus === 'work'}
            onSet={(n) => onPatch({ reps: n ?? 1, seconds: null })}
          />
        )}
      </div>

      <div className="erow">
        <span>
          Weight <small>kg</small>
        </span>
        <Stepper
          label="weight in kilos"
          value={s.kg}
          limits={LIMITS.kg}
          empty="none"
          decimal
          autoFocus={focus === 'kg'}
          onSet={(n) => onPatch({ kg: n })}
        />
      </div>

      <div className="efoot">
        <button type="button" className="btn" onClick={onRemove}>
          Remove
        </button>
        <button className="btn yes">Done</button>
      </div>
    </form>
  )
}

function Stepper({
  label,
  value,
  limits,
  empty,
  decimal,
  autoFocus,
  onSet,
}: {
  label: string
  value: number | null
  limits: { min: number; max: number; step: number }
  /** Placeholder when there is no value. Only the weight may be empty. */
  empty?: string
  decimal?: boolean
  autoFocus?: boolean
  onSet: (n: number | null) => void
}) {
  const [text, setText] = useState<string | null>(null)
  const shown = text ?? (value === null ? '' : fmtKg(value))
  const nudge = (dir: 1 | -1) => {
    setText(null)
    onSet(clamp((value ?? 0) + dir * limits.step, limits))
  }
  return (
    <span className="step">
      <button type="button" aria-label={`Less ${label}`} disabled={value === null || value <= limits.min} onClick={() => nudge(-1)}>
        <MinusIcon />
      </button>
      <input
        inputMode={decimal ? 'decimal' : 'numeric'}
        aria-label={label}
        value={shown}
        placeholder={empty}
        autoFocus={autoFocus}
        onFocus={(e) => e.target.select()}
        onChange={(e) => {
          const t = e.target.value.replace(',', '.')
          setText(t)
          if (t.trim() === '') {
            if (empty) onSet(null)
            return
          }
          const n = Number(t)
          if (Number.isFinite(n)) onSet(clamp(decimal ? n : Math.round(n), limits))
        }}
        onBlur={() => setText(null)}
      />
      <button type="button" aria-label={`More ${label}`} disabled={value !== null && value >= limits.max} onClick={() => nudge(1)}>
        <PlusIcon />
      </button>
    </span>
  )
}

/* ---------------------------------------------------------- network */

/**
 * The week as four lines. Dots are days with a saved session on that line.
 * Drawn in real pixels, not a scaled picture, so the route always drops onto the rail below at any width.
 */
export function Network({ stops, active, today }: { stops: Record<Line, number[]>; active: Line | null; today: number }) {
  const [ref, w] = useWidth<HTMLDivElement>(412)
  const y = (l: Line) => 14 + LINES.indexOf(l) * 12
  const first = 150
  const step = Math.max(24, (w - first - 22) / 6)
  const x = (day: number) => first + day * step
  const ay = active ? y(active) : 0
  return (
    <div className="network" ref={ref}>
      <div className="legend">
        <span>This week</span>
        <ul>
          {LINES.map((l) => (
            <li key={l} className={l === active ? 'on' : undefined}>
              <i style={{ background: `var(--${l})` }} />
              {LINE_NAME[l]}
            </li>
          ))}
        </ul>
      </div>
      <svg width={w} height="92" role="img" aria-label="Sessions this week by line">
        <rect x={x(today) - 14} y="2" width="28" height="72" rx="6" className="todaycol" />
        {LINES.map((l) => (
          <path key={l} d={`M${w} ${y(l)}H120`} stroke={`var(--${l})`} strokeWidth="3.5" />
        ))}
        {active && (
          <>
            <path d={`M120 ${ay}H96`} stroke={`var(--${active})`} strokeWidth="3.5" />
            <path
              className="drop"
              d={`M96 ${ay}L52 ${ay + 44}V92`}
              stroke={`var(--${active})`}
              strokeWidth="10"
              strokeLinejoin="round"
              fill="none"
            />
            <circle cx="96" cy={ay} r="7.5" className="interchange" />
          </>
        )}
        {LINES.map((l) =>
          stops[l].map((d) => <circle key={l + d} cx={x(d)} cy={y(l)} r="4.5" className="stop" />),
        )}
        {DAYS.map((d, i) => (
          <text key={i} x={x(i)} y="70" className={i === today ? 'day on' : 'day'}>
            {d}
          </text>
        ))}
      </svg>
    </div>
  )
}

/* ------------------------------------------------------------ icons */

const PhoneIcon = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true">
    <rect x="6.5" y="2.5" width="11" height="19" rx="2.5" />
    <path d="M10.500 18h3" />
  </svg>
)

export const ArrowIcon = () => (
  <svg className="arrow" width="28" height="28" viewBox="0 0 28 28" fill="none" stroke="currentColor" strokeWidth="3.2" strokeLinecap="square" aria-hidden="true">
    <path d="M4 14h18M14 5.500l8.500 8.500-8.500 8.500" />
  </svg>
)

const PlusIcon = () => (
  <svg width="18" height="18" viewBox="0 0 18 18" fill="none" stroke="currentColor" strokeWidth="2.6" strokeLinecap="square" aria-hidden="true">
    <path d="M9 3v12M3 9h12" />
  </svg>
)

const MinusIcon = () => (
  <svg width="18" height="18" viewBox="0 0 18 18" fill="none" stroke="currentColor" strokeWidth="2.6" strokeLinecap="square" aria-hidden="true">
    <path d="M3 9h12" />
  </svg>
)
