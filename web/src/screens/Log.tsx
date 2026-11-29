import { useEffect, useMemo, useRef, useState } from 'react'
import { fmtDate, fmtKg, fmtWork, LINE_NAME, LINES, fmtNumber } from '../lib/format'
import { savedLine } from '../lib/saved'
import type { Learned } from '../lib/classes'
import type { Line } from '../lib/lifts'
import type { ClassBlock, OffRail, Report, Session, Station, Suggestion } from '../lib/model'
import { modelInput, type Intent } from '../lib/modelReader'
import { ReportButton } from './ReportButton'
import { readWithModel, transcribe, warmReader, writeQuip, type Served } from '../lib/ai'
import { firstQuip, quipFacts, revisedQuip } from '../lib/quip'
import { joinDay } from '../lib/joinDay'
import { agreeToMic, MAX_SECONDS, micAgreed, Recorder, toBase64, wavFrom } from '../lib/voice'
import { firebaseConfigured } from '../lib/firebase'
import { newBests } from '../lib/depth'
import { useShowWhere } from '../lib/showWhere'
import { cloudProblemOf, STATE_TEXT, useReaderStatus, type CloudProblem } from '../lib/readerStatus'
import { readParts, sessionLine, type Read } from '../lib/parse'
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
import { fromSheet, toClass, toStation, type Draft } from '../lib/today'
import { dayKey, lastWeightFrom } from '../lib/week'
import { dayText, phraseFor, readingText, splitDays } from '../lib/days'
import { Dials } from './Dials'
import { fmtWeightWithUnit, toKg, unitLabel, unitWord, weightUnit, weightValue } from '../lib/units'

type Field = 'name' | 'sets' | 'work' | 'kg'

type ByHand = 'added' | 'changed' | null

/** One row of the confirm sheet: a lift or a class as shown, and where it came from. */
interface LiftItem {
  kind: 'lift'
  key: string
  shown: Station
  edit: Edit | undefined
  byHand: ByHand
  /** Set when the model read this lift: which path answered. */
  served?: Served
}

interface ClassItem {
  kind: 'class'
  key: string
  shown: ClassBlock
  edit: ClassEdit | undefined
  byHand: ByHand
  served?: Served
}

/** What the model made of the whole line. */
type ModelState =
  | { state: 'pending' }
  | { state: 'done'; read: Read[]; served: Served; intent: Intent | null }
  | { state: 'failed'; why: CloudProblem }

/** The model's answer and the text it was given, so an answer for words since changed is not shown. */
type LineRead = { input: string; answer: ModelState }

/**
 * How long typing must pause before an unfinished line is sent to the model. Long enough that a pause mid-sentence
 * does not send half a line; a line finished with Enter, by leaving the field or by the mic goes at once.
 */
const MODEL_PAUSE_MS = 2000
/** A press on the mic shorter than this is a tap: it keeps listening until it is tapped again. */
const HOLD_MS = 400

type Item = LiftItem | ClassItem

/** Reader states that stop a line being read: said whether or not answers show where they were made. */
const LIMITED = new Set(['offline-rules', 'quota-rules', 'blocked'])

export function Log({
  sessions,
  onSave,
  onQuip,
  revise,
  plan,
  draft,
  onDraft,
  startWords,
  onCancel,
  learned = {},
  onLearn,
  onReport,
  onNote,
}: {
  sessions: Session[]
  onSave: (s: Session) => void
  /** A model's line that arrived after the save: given to the session as it is now (lib/quip.ts lateQuip). */
  onQuip?: (id: string, codeLine: string, text: string) => void
  /** A saved session being changed. Its lifts and classes start on the sheet; new words add to it. */
  revise?: Session
  /** A suggested session being started. Its lifts start on the sheet, to be checked and saved as done. */
  plan?: Suggestion
  /** A session for today or tomorrow being typed or changed by the person: saved as that day's session, not as done. */
  draft?: Draft
  /** Keeps what the sheet holds as the drafted day's session. */
  onDraft?: (s: Suggestion) => void
  /** A line to start with, already typed: it is read at once. */
  startWords?: string
  onCancel?: () => void
  /** The lines the user has chosen for activities the app did not know. */
  learned?: Learned
  /** Called when the user says which line an unknown activity rides on, so it is not asked again. */
  onLearn?: (name: string, line: Line) => void
  /** Stores a flag on something the model read. */
  onReport?: (r: Omit<Report, 'id' | 'at'>) => void
  /** Keeps what was said about the body, on this device only. The session id is missing for a note saved alone. */
  onNote?: (words: string, sessionId?: string) => void
}) {
  const [words, setWords] = useState(startWords ?? '')
  // A line can name earlier days and rest days ("rested Monday, Saturday bench 4x8 @60, Sunday 5k"): it is split
  // into days, and the sheet holds one day at a time, the oldest first. Not while changing a session or a plan.
  const dayed = !revise && !plan && !draft
  const split = useMemo(() => (dayed ? splitDays(words, new Date()) : null), [words, dayed])
  const multi = !!split?.named
  const active = multi ? (split?.parts[0] ?? null) : null
  // The rules (and the saved session) take the day's words without the day; the model takes a one-day line as typed.
  const readText = dayText(split, words)
  const modelText = readingText(split, words)
  // A day picked by hand, for a line that names none.
  const [dayPick, setDayPick] = useState<string | null>(null)
  const forDay = active?.day ?? (dayed ? dayPick : null)
  // What the last save kept beyond the session: rest days, and a day that was saved before the next one.
  const [restNote, setRestNote] = useState<string | null>(null)
  const [lastDay, setLastDay] = useState<string | null>(null)
  const showWhere = useShowWhere()
  const [edits, setEdits] = useState<Record<string, Edit>>({})
  const [classEdits, setClassEdits] = useState<Record<string, ClassEdit>>({})
  const [added, setAdded] = useState<Array<{ key: string; kind: Item['kind'] }>>([])
  const [editing, setEditing] = useState<{ key: string; field: Field } | null>(null)
  const [saved, setSaved] = useState<Session | null>(null)
  // Whether the last save joined a session already logged that day.
  const [joinedDay, setJoinedDay] = useState(false)
  const [savedNote, setSavedNote] = useState(false)
  // Things off the rails taken off the sheet, and the app's line about the day just saved (null where it was written in code).
  const [railsGone, setRailsGone] = useState<string[]>([])
  const [quip, setQuip] = useState<{ id: string; text: string; served: Served | null } | null>(null)
  // The mic: idle, asking once whether recordings may go to the cloud, listening, or waiting for the words.
  const [mic, setMic] = useState<'idle' | 'ask' | 'recording' | 'writing'>('idle')
  const [micNote, setMicNote] = useState<string | null>(null)
  const [spoken, setSpoken] = useState(false)
  const [level, setLevel] = useState(0)
  const [secs, setSecs] = useState(0)
  const recorder = useRef<Recorder | null>(null)
  const held = useRef(false)
  // The mic takes a tap or a hold: a short press leaves it listening until the next press.
  const pressedAt = useRef(0)
  const ending = useRef(false)
  const [tapped, setTapped] = useState(false)
  const field = useRef<HTMLTextAreaElement>(null)
  const nextId = useRef(0)

  const lastWeight = useMemo(() => lastWeightFrom(sessions), [sessions])
  const parts = useMemo(() => readParts(readText, lastWeight, learned), [readText, lastWeight, learned])
  const [lineRead, setLineRead] = useState<LineRead | null>(null)
  // True once the words are finished: Enter, leaving the field, or the mic's words written in. Typing clears it.
  const [finished, setFinished] = useState(Boolean(startWords))
  const status = useReaderStatus()
  // With no way to read a messy line right now (offline with no device model, or the cloud refused), it waits.
  const modelCanRead = !['offline-rules', 'quota-rules', 'blocked', 'rules'].includes(status.state)
  // What is sent to the model for the words as they stand: never a body note.
  const input = useMemo(() => modelInput(modelText.trim()), [modelText])
  const answer = lineRead?.input === input ? lineRead.answer : undefined

  // The whole line goes to the model once it is finished, in whatever words it was typed or said: on the device
  // when it has a model, in the cloud when it does not. Finished means Enter, leaving the field, the mic's words
  // written in, or typing stopped for a while. Until then the rules show what they can read as it is typed, and
  // the model's answer, in one fixed shape, replaces that. A line already read is not asked again.
  useEffect(() => {
    if (!firebaseConfigured || !modelCanRead || !input) return
    if (answer && answer.state !== 'failed') return
    const t = setTimeout(() => {
      const said = modelText.trim()
      setLineRead({ input, answer: { state: 'pending' } })
      const settle = (a: ModelState) => setLineRead((l) => (l?.input === input ? { input, answer: a } : l))
      readWithModel(said, said, learned, undefined, lastWeight)
        .then((r) => settle({ state: 'done', read: r.read ?? [], served: r.served, intent: r.intent }))
        .catch((e) => settle({ state: 'failed', why: cloudProblemOf(e) }))
    }, finished ? 0 : MODEL_PAUSE_MS)
    return () => clearTimeout(t)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [input, learned, lastWeight, modelCanRead, finished])

  // The reading: the model's for the whole line once it has answered with something to log; until then, or when
  // it cannot be asked, what the rules read straight away.
  const read: Array<{ r: Read; served?: Served }> =
    answer?.state === 'done' && answer.read.length
      ? answer.read.map((r) => ({ r, served: answer.served }))
      : parts.flatMap((p) => p.read.map((r) => ({ r })))
  const rulesRead = parts.some((p) => p.read.length)
  const readingNow = !!input && answer?.state === 'pending'
  // Why nothing is on the route for words that are there: the model could not be asked, or found nothing to log.
  const emptyWhy: string | null =
    !input || read.length || readingNow
      ? null
      : answer?.state === 'failed'
        ? answer.why === 'app-check'
          ? 'Reading in the cloud is paused for now, so this could not be read. Add it by hand below, or reload the page and try again.'
          : answer.why === 'network'
            ? 'Could not reach the cloud. Add it by hand below, or try again with a signal.'
            : answer.why === 'quota'
              ? 'Cloud allowance used up for today. Add it by hand below.'
              : 'Could not read this. Add it by hand below.'
        : answer?.state === 'done'
          ? answer.intent === 'question'
            ? 'That reads as a question. This screen logs what you did; Plan suggests what to do next.'
            : answer.intent === 'note'
              ? 'Nothing to log in that, only how you feel.'
              : answer.intent === 'log'
                ? 'That reads as a workout, but there is nothing to count yet. Add the sets and reps, or the time: chest day 1 hr.'
                : 'No workout found in that. Try: bench 4x8 @60, or badminton 1 hr.'
          : !firebaseConfigured
            ? 'No workout found in that. Try: bench 4x8 @60, or badminton 1 hr.'
            : !modelCanRead
              ? status.online
                ? 'Cannot be read right now. Add it by hand below.'
                : 'Read when there is a signal, or add it by hand below.'
              : null
  const servedBy = read.find((x) => x.served)?.served
  // What was said about the body: split off the line, shown apart, and kept on this device only.
  const notes = parts.map((p) => p.note).filter(Boolean)

  // The sheet: what was read from the words, then anything added by hand, minus anything removed.
  const items: Item[] = []
  const pushLift = (key: string, from: Station, hand: boolean, served?: Served) => {
    const edit = edits[key]
    if (edit?.removed) return
    items.push({ kind: 'lift', key, shown: applyEdit(from, edit), edit, byHand: hand ? 'added' : changedByHand(edit) ? 'changed' : null, served })
  }
  const pushClass = (key: string, from: ClassBlock, hand: boolean, served?: Served) => {
    const edit = classEdits[key]
    if (edit?.removed) return
    items.push({ kind: 'class', key, shown: applyClassEdit(from, edit, learned), edit, byHand: hand ? 'added' : classChangedByHand(edit) ? 'changed' : null, served })
  }
  const startFrom = plan ?? draft?.from ?? undefined
  startFrom?.lifts.forEach((l, i) => pushLift(`plan#${i}`, toStation(l), false))
  startFrom?.activities?.forEach((a, i) => pushClass(`plan-act#${i}`, toClass(a), false))
  revise?.stations.forEach((st, i) => pushLift(`saved-lift#${i}`, st, false))
  revise?.classes.forEach((c, i) => pushClass(`saved-class#${i}`, c, false))
  read.forEach(({ r, served }, i) => {
    if (r.kind === 'lift') pushLift(`${r.station.source}#${served ?? 'rules'}#${i}`, r.station, false, served)
    else if (r.kind === 'class') pushClass(`${r.block.source}#${served ?? 'rules'}#${i}`, r.block, false, served)
  })
  for (const a of added) {
    if (a.kind === 'lift') pushLift(a.key, blankStation(), true)
    else pushClass(a.key, blankClass(), true)
  }

  // Something added by hand has no name until the user gives it one; it is not part of the session yet.
  const stations = items.flatMap((it) => (it.kind === 'lift' && it.shown.name ? [it.shown] : []))
  const classes = items.flatMap((it) => (it.kind === 'class' && it.shown.name ? [it.shown] : []))
  // Lifts on the sheet that beat everything logged before (a first time is not a best: there is nothing to beat).
  const bests = new Set(
    newBests({ id: revise?.id ?? 'sheet', at: revise?.at ?? new Date().toISOString(), words: '', line: 'strength', stations, classes: [], readBy: 'rules' }, sessions).map((n) => n.toLowerCase()),
  )
  // What still needs a glance: a weight on a lift, or the line of an activity the app does not know.
  const questions = items.map((it) =>
    !it.shown.name ? null : it.kind === 'lift' ? openQuestion(it.shown, it.edit) : it.shown.unsure ? ('line' as const) : null,
  )
  const open = questions.filter(Boolean).length
  const firstOpen = questions.findIndex(Boolean)
  const count = stations.length + classes.length
  // Things that are not training ride apart, on a grey line of their own, and are never counted; each can be taken off.
  // A session being planned ahead has none; one being started from a suggestion keeps what was said with it.
  const rails: Array<{ key: string; item: OffRail }> = draft
    ? []
    : [
        ...(revise?.offRails ?? []).map((item, i) => ({ key: `saved-rail#${i}`, item })),
        ...read.flatMap(({ r }, i) => (r.kind === 'other' ? [{ key: `${r.item.name}#${i}`, item: r.item }] : [])),
      ].filter((x) => !railsGone.includes(x.key))
  const railItems = rails.map((x) => x.item)

  const line = count ? sessionLine(stations, classes) : null
  // Each station is drawn on its own line: a lift on Strength, an activity on the line it rides. The route
  // starts in the colour of its first station, under that line's dial, and changes colour where the line does.
  const lineOf = (it: Item): Line => (it.kind === 'lift' ? 'strength' : it.shown.line)
  const first = items.length ? lineOf(items[0]) : null
  const last = items.length ? lineOf(items[items.length - 1]) : null
  const ink = (l: Line | null) => ({ ['--line' as string]: l ? `var(--${l})` : 'var(--porcelain-3)' })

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

  const stopMic = async () => {
    held.current = false
    const r = recorder.current
    if (!r) return
    recorder.current = null
    setMic('writing')
    try {
      const samples = await r.stop()
      const heard = samples ? await transcribe(toBase64(wavFrom(samples))) : null
      if (!heard?.text) setMicNote('Did not catch that. Tap the mic and say it again.')
      else {
        setWords((w) => [w.trim(), heard.text].filter(Boolean).join(', '))
        setSpoken(true)
        setFinished(true)
        setSaved(null)
        setSavedNote(false)
      }
    } catch (e) {
      setMicNote(/quota|429|exhausted/i.test(String(e)) ? 'The free cloud allowance is used up for now. Typing still works.' : 'Could not reach the cloud. Typing still works.')
    } finally {
      setMic('idle')
    }
  }

  const startMic = async () => {
    // A second tap while the microphone is still starting does not start another.
    if (mic !== 'idle' || recorder.current || held.current) return
    setMicNote(null)
    if (!status.online) return setMicNote('The mic needs a connection. Typing still works.')
    // Asked once: speaking sends a recording off this device.
    if (!micAgreed(localStorage)) return setMic('ask')
    held.current = true
    const r = new Recorder()
    try {
      await r.start()
    } catch {
      held.current = false
      return setMicNote('The microphone is not available here. Typing still works.')
    }
    recorder.current = r
    setSecs(0)
    setMic('recording')
    // Let go before the microphone was ready: nothing was said.
    if (!held.current) void stopMic()
  }

  const pressMic = () => {
    // A recording begun with a tap ends on the next one.
    if (recorder.current) {
      ending.current = true
      void stopMic()
      return
    }
    ending.current = false
    pressedAt.current = Date.now()
    setTapped(false)
    void startMic()
  }

  const releaseMic = () => {
    if (ending.current) {
      ending.current = false
      return
    }
    // Held: letting go ends it. A tap leaves it listening until the next tap.
    if (Date.now() - pressedAt.current < HOLD_MS) setTapped(true)
    else void stopMic()
  }

  // While listening: the ring follows the voice, and a long recording ends by itself.
  useEffect(() => {
    if (mic !== 'recording') return
    const began = Date.now()
    const t = setInterval(() => {
      setLevel(recorder.current?.level() ?? 0)
      const s = (Date.now() - began) / 1000
      setSecs(Math.floor(s))
      if (s >= MAX_SECONDS) void stopMic()
    }, 90)
    return () => clearInterval(t)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [mic])

  // Leaving the screen lets go of the microphone.
  useEffect(() => () => recorder.current?.release(), [])

  const clear = () => {
    setSpoken(false)
    setWords('')
    setDayPick(null)
    setEdits({})
    setClassEdits({})
    setAdded([])
    setRailsGone([])
    setEditing(null)
    field.current?.focus()
  }

  /**
   * Keeps a rest record for each day not already kept as rest; returns the days kept as rest. A day that already has
   * training logged is not a rest day ("skipped the gym" said on a day with a run already saved).
   */
  const saveRests = (days: string[]) => {
    const kept = new Set(sessions.filter((x) => x.rest).map((x) => dayKey(new Date(x.at))))
    const trained = new Set(sessions.filter((x) => !x.rest && (x.stations.length > 0 || x.classes.length > 0)).map((x) => dayKey(new Date(x.at))))
    const restDays = days.filter((day) => !trained.has(day))
    for (const d of restDays.filter((day) => !kept.has(day))) {
      onSave({ id: crypto.randomUUID(), at: atOn(d, 12), words: 'Rest day', line: 'mobility', stations: [], classes: [], readBy: 'manual', rest: true })
    }
    return restDays
  }

  const save = () => {
    // A session being planned is kept as that day's session. What was said about the body is still a note.
    if (draft) {
      const planned = fromSheet(stations, classes, draft, new Date(), crypto.randomUUID())
      if (!planned) return
      if (notes.length) onNote?.(notes.join(', '))
      onDraft?.(planned)
      clear()
      return
    }
    // A line that is only about the body is kept as a note with no session.
    if (!count && !railItems.length && notes.length) {
      onNote?.(notes.join(', '))
      setSaved(null)
      setSavedNote(true)
      clear()
      return
    }
    // A line that names rest days with nothing to log keeps the rest days.
    if (multi && split && !count && !railItems.length && split.rests.length) {
      setRestNote(restSummary(saveRests(split.rests), split.empty))
      setSaved(null)
      setSavedNote(false)
      setLastDay(null)
      clear()
      return
    }
    if (!count && !railItems.length) return
    // The session keeps the words about the workout. What was said about the body is kept apart, in the
    // private store, so nothing about the body is in a record that could ever be synced.
    const said = notes.length ? parts.map((p) => p.workout).filter(Boolean).join(', ') : readText.trim()
    const base: Session = revise
      ? { ...revise, words: [revise.words, said].filter(Boolean).join(', '), line: line ?? revise.line, stations, classes }
      : {
          id: crypto.randomUUID(),
          at: forDay ? atOn(forDay) : new Date().toISOString(),
          words: said,
          // A day of only things off the rails rides no line of its own; it is never counted.
          line: line ?? 'mobility',
          stations,
          classes,
          readBy: servedBy ?? (read.length ? 'rules' : 'manual'),
        }
    const { offRails: _rails, quip: _quip, ...rest } = base
    // The app's line about the day: the one written in code at once, a model's when it arrives (never for touchy days).
    const first = revise
      ? revisedQuip(revise, stations, classes, railItems, readText, notes.length > 0)
      : firstQuip(stations, classes, railItems, readText, base.id, notes.length > 0)
    const made: Session = { ...rest, ...(railItems.length ? { offRails: railItems } : {}), ...(railItems.length && first ? { quip: first } : {}) }
    // One log per day: a second save on a day that already has a session joins it.
    const { session: s, joined } = revise ? { session: made, joined: false } : joinDay(sessions, made)
    onSave(s)
    setJoinedDay(joined)
    setQuip(s.quip ? { id: s.id, text: s.quip, served: null } : null)
    // A model's line is asked for whenever the line is new: a new session, or a changed one whose things changed.
    if (s.quip && s.quip !== revise?.quip) {
      const codeLine = s.quip
      void writeQuip(quipFacts(stations, classes, railItems)).then((r) => {
        if (!r) return
        onQuip?.(s.id, codeLine, r.text)
        setQuip((q) => (q?.id === s.id ? { id: s.id, text: r.text, served: r.served } : q))
      })
    }
    if (notes.length) onNote?.(notes.join(', '), s.id)
    setSaved(s)
    setSavedNote(notes.length > 0)
    // The first save of a line that covers several days also keeps its rest days; the next day's words go back
    // in the box, already read, and so on until every day is saved.
    const later = multi && split ? split.parts.slice(1) : []
    setRestNote(multi && split && split.rests.length ? restSummary(saveRests(split.rests), later.length ? [] : split.empty) : null)
    setLastDay(multi && later.length ? s.at : null)
    clear()
    if (later.length) {
      const now = new Date()
      setWords(later.map((p) => `${phraseFor(p.day, now)} ${p.text}`).join(', '))
      setFinished(true)
    }
  }

  return (
    <>
      <main className="page log" style={ink(first)}>
        <Dials sessions={sessions} active={first} />

        {items.length === 0 && parts.length === 0 && !revise && !plan && !draft && (
          <div className="row start">
            <Rail kind="origin" />
            <div className="hint">
              {restNote && !saved && (
                <p className="savedmsg" role="status">
                  {restNote}
                </p>
              )}
              {saved ? (
                <p className="savedmsg" role="status">
                  {joinedDay
                    ? `Added to ${dayKey(new Date(saved.at)) === dayKey(new Date()) ? 'today’s session' : `the session for ${longDay(dayKey(new Date(saved.at)))}`}`
                    : `Saved${dayKey(new Date(saved.at)) === dayKey(new Date()) ? '' : ` for ${longDay(dayKey(new Date(saved.at)))}`}`}
                  . {savedLine(saved) || 'Kept off the rails'}.
                  {savedNote ? ' Your note stays on this device.' : ''}
                  {restNote ? ` ${restNote}` : ''}
                </p>
              ) : savedNote ? (
                <p className="savedmsg" role="status">
                  Noted. It stays on this device.
                </p>
              ) : null}
              {saved && quip?.id === saved.id && (
                <p className="quip" role="status">
                  {quip.text}
                  {showWhere && <small>{quip.served === 'on-device' ? ' Written on this device' : quip.served === 'cloud' ? ' Written in the cloud' : ' Written by the app'}</small>}
                </p>
              )}
              <p>
                Type what you did, the way you would text it.
                <br />
                <i>bench 4x8 @60, ohp 3x10 @30</i>
                <br />
                <i>badminton 1 hr, then a 20 min run</i>
              </p>
            </div>
          </div>
        )}

        {draft && (
          <div className="row">
            <Rail kind="origin" />
            <div className="words revising">
              <small>{draftWord(draft)} session</small>
              <p className="plain">{draft.from ? 'Change anything, then save.' : 'Type it the way you would text it, then save.'}</p>
              <button className="change" onClick={onCancel}>
                Cancel
              </button>
            </div>
          </div>
        )}

        {parts.length > 0 && (
          <>
            <div className="row">
              <Rail kind={revise || plan || draft ? 'pass' : 'origin'} />
              <div className="words">
                <small>{spoken ? (showWhere ? 'You said, written down in the cloud' : 'You said') : revise || plan || draft ? 'You added' : 'You typed'}</small>
                <p>{words.trim()}</p>
              </div>
            </div>
            {/* Where the reading happens is said only when it limits what can be read, or when asked for. */}
            {(showWhere || LIMITED.has(status.state)) && (
              <div className="row tight">
                <Rail kind="pass" />
                <p className="source">
                  <PhoneIcon /> {STATE_TEXT[status.state]}
                </p>
              </div>
            )}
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

        {!revise && !plan && !draft && parts.length === 0 && items.length > 0 && (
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
                style={ink(lineOf(it))}
                item={it}
                asking={!isEditing && q === 'line'}
                dashed={dashed}
                editing={isEditing}
                onPick={(line) => {
                  patchClass(it.key, { line })
                  onLearn?.(it.shown.name, line)
                }}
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
              style={ink('strength')}
              item={it}
              best={bests.has(it.shown.name.toLowerCase()) && !isEditing}
              question={isEditing || q === 'line' ? null : q}
              dashed={dashed}
              editing={isEditing ? editing.field : null}
              onEdit={(f) => setEditing({ key: it.key, field: f })}
              onPatch={(e) => patch(it.key, e)}
              onDone={(typedName) => closeEditor(it, typedName)}
              onRemove={() => {
                patch(it.key, { removed: true })
                setEditing(null)
              }}
              onReport={onReport}
            />
          )
        })}

        {/* What follows the last station carries on in that station's colour. */}
        <div style={{ display: 'contents', ...ink(last) }}>
        {notes.length > 0 && (
          <div className="row">
            <Rail kind={items.length ? 'pass' : 'none'} />
            <div className="words notecard">
              <small>
                <LockIcon /> {notes.length === 1 ? 'Note' : 'Notes'} about your body, kept on this device
              </small>
              {notes.map((n, i) => (
                <p key={i}>{n}</p>
              ))}
            </div>
          </div>
        )}

        {readingNow && (
          <div className="row stn dashed" key="reading">
            <Rail kind="open" />
            <div className="stnbody reading" role="status">
              <span className="readingnow">{rulesRead ? 'Checking the whole line' : 'Reading'}</span>
            </div>
          </div>
        )}
        {emptyWhy && (
          <div className="row stn dashed" key="why">
            <Rail kind="open" />
            <div className="stnbody reading" role="status">
              <p className="why">{emptyWhy}</p>
            </div>
          </div>
        )}

        <div className={`row tail${firstOpen !== -1 ? ' dashed' : ''}${items.length ? '' : ' bare'}`}>
          <Rail kind={items.length ? 'pass' : 'none'} />
          <div className="adds">
            <button className="addlift" onClick={() => addByHand('lift')}>
              <PlusIcon /> Add a lift
            </button>
            <button className="addlift" onClick={() => addByHand('class')}>
              <PlusIcon /> Add an activity
            </button>
          </div>
        </div>

        {rails.length > 0 && (
          <div className="offrails" style={ink(null)}>
            <p className="offlabel">Off the rails</p>
            {rails.map(({ key, item }) => (
              <div className="row stn offrail dashed" key={key}>
                <Rail kind="open" />
                <div className="offbody">
                  <span className="offname">{item.name}</span>
                  {item.count !== null && <span className="offcount">× {item.count}</span>}
                  <button className="change" onClick={() => setRailsGone((g) => [...g, key])} aria-label={`Take ${item.name} off`}>
                    Remove
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
        </div>
      </main>

      <div className="dock">
        {mic === 'ask' && (
          <div className="micask" role="group" aria-label="Using the microphone">
            <p>
              Speaking sends a recording to the cloud to be written down. Type anything about your body instead: typed
              notes stay on this device.
            </p>
            <div>
              <button
                className="btn yes"
                onClick={() => {
                  agreeToMic(localStorage)
                  setMic('idle')
                  setMicNote('Tap the mic and say what you did.')
                }}
              >
                Use the mic
              </button>
              <button className="btn" onClick={() => setMic('idle')}>
                Not now
              </button>
            </div>
          </div>
        )}
        <div className="entry" role="region" aria-label="Say what you did">
          <div className="entryrow">
          <textarea
            ref={field}
            className="field"
            rows={1}
            value={words}
            placeholder={draft ? 'Type the session you want' : revise || plan ? 'Add to this session' : 'Say what you did'}
            aria-label="Say what you did"
            autoFocus
            enterKeyHint="done"
            onPointerDown={warmReader}
            onKeyDownCapture={warmReader}
            onChange={(e) => {
              setWords(e.target.value)
              setFinished(false)
              setSaved(null)
              setSavedNote(false)
              if (!e.target.value.trim()) setSpoken(false)
            }}
            onBlur={() => setFinished(true)}
            onKeyDown={(e) => {
              if (e.key !== 'Enter' || e.nativeEvent.isComposing) return
              if (e.metaKey || e.ctrlKey) save()
              // A workout is one line: Enter finishes it, so it is read now.
              else if (!e.shiftKey) {
                e.preventDefault()
                setFinished(true)
              }
            }}
          />
          {firebaseConfigured && (
            <button
              type="button"
              className={`mic ${mic}`}
              aria-label={mic === 'recording' ? 'Listening. Tap to finish' : 'Tap to say what you did'}
              aria-pressed={mic === 'recording'}
              disabled={mic === 'writing'}
              style={{ ['--level' as string]: level }}
              onPointerDown={(e) => {
                // Keep hearing about this press even if the finger slides off the button.
                try {
                  e.currentTarget.setPointerCapture(e.pointerId)
                } catch {
                  // Not every pointer can be captured; letting go over the button still ends it.
                }
                pressMic()
              }}
              onPointerUp={releaseMic}
              onPointerCancel={() => void stopMic()}
              onContextMenu={(e) => e.preventDefault()}
              onKeyDown={(e) => {
                if ((e.key === ' ' || e.key === 'Enter') && !e.repeat) pressMic()
              }}
              onKeyUp={(e) => {
                if (e.key === ' ' || e.key === 'Enter') releaseMic()
              }}
            >
              <MicIcon />
            </button>
          )}
          </div>
          {mic === 'recording' ? (
            <p className="micline on" role="status">
              Listening, 0:{String(secs).padStart(2, '0')}. {tapped ? 'Tap the mic' : 'Let go'} to finish.
            </p>
          ) : mic === 'writing' ? (
            <p className="micline on" role="status">
              {showWhere ? 'Writing it down in the cloud' : 'Writing it down'}
            </p>
          ) : micNote ? (
            <p className="micline" role="status">
              {micNote}
            </p>
          ) : (
            <p className="keys" aria-hidden="true">
              <kbd>{/Mac|iPhone|iPad/.test(navigator.platform) ? 'Cmd' : 'Ctrl'}</kbd> <kbd>Enter</kbd> saves
            </p>
          )}
        </div>
        {dayed && (multi || words.trim()) && (
          <div className="dayline" role="status">
            {multi && split ? (
              <>
                {lastDay && <span className="daydone">{longDay(dayKey(new Date(lastDay)))} saved. </span>}
                <span className="daynow">{active ? longDay(active.day) : 'Rest days'}</span>
                {split.parts.length > 1 && <span> · then {split.parts.slice(1).map((p) => shortDay(p.day)).join(', ')}</span>}
                {split.rests.length > 0 && <span> · Rest: {split.rests.map(shortDay).join(', ')}</span>}
                {split.empty.length > 0 && <span> · Nothing to log yet for {split.empty.map(shortDay).join(', ')}</span>}
              </>
            ) : (
              <label className="daypick">
                For
                <select value={dayPick ?? dayKey(new Date())} onChange={(e) => setDayPick(e.target.value === dayKey(new Date()) ? null : e.target.value)}>
                  {lastWeek().map((d, i) => (
                    <option key={d} value={d}>
                      {i === 0 ? 'Today' : i === 1 ? 'Yesterday' : longDay(d)}
                    </option>
                  ))}
                </select>
              </label>
            )}
          </div>
        )}
        <button className="save" disabled={draft ? !count : !count && !railItems.length && !notes.length && !(multi && split?.rests.length)} onClick={save}>
          <span className="roundel" aria-hidden="true" />
          <span>
            {draft
              ? `Save as ${draftWord(draft).toLowerCase()} session`
              : revise
                ? 'Save changes'
                : !count && railItems.length && !(forDay && forDay !== dayKey(new Date()))
                  ? 'Save'
                  : !count && !railItems.length && notes.length
                  ? 'Save note'
                  : multi && split && !count && !railItems.length && split.rests.length
                    ? `Save ${split.rests.length === 1 ? 'the rest day' : `${split.rests.length} rest days`}`
                    : forDay && forDay !== dayKey(new Date())
                      ? `Save ${weekdayOf(forDay)}`
                      : 'Save session'}
            {open > 0 ? `, ${open} to check` : ''}
          </span>
          <ArrowIcon />
        </button>
      </div>
    </>
  )
}

/** "Today's" or "Tomorrow's", for the day a session is being planned for. */
const draftWord = (d: Draft) => (d.forDay === dayKey(new Date()) ? 'Today’s' : 'Tomorrow’s')

/* ------------------------------------------------------- one station */

function StationRow({
  item,
  style,
  question,
  dashed,
  editing,
  onEdit,
  onPatch,
  onDone,
  onRemove,
  best = false,
  onReport,
}: {
  item: LiftItem
  /** The colour of the line this station is on. */
  style?: React.CSSProperties
  question: ReturnType<typeof openQuestion>
  dashed: boolean
  editing: Field | null
  onEdit: (f: Field) => void
  onPatch: (e: Edit) => void
  onDone: (typedName: string) => void
  onRemove: () => void
  /** This lift beats everything logged before it. */
  best?: boolean
  onReport?: (r: Omit<Report, 'id' | 'at'>) => void
}) {
  const showWhere = useShowWhere()
  const s = item.shown
  const kgOpen = question === 'kg-guess' || question === 'kg-missing'
  return (
    <div className={`row stn${dashed ? ' dashed' : ''}${best ? ' best' : ''}`} style={style}>
      <Rail kind={question || !s.name ? 'open' : 'station'} ticks={s.name ? s.sets : 0} />
      {editing ? (
        <Editor station={s} focus={editing} onPatch={onPatch} onDone={onDone} onRemove={onRemove} />
      ) : (
        <div className="stnbody">
          {best && <span className="bestplate">New best</span>}
          <div className="r1">
            <h2>
              <button className="tap" onClick={() => onEdit('name')} aria-label={`${s.name}, change the lift`}>
                {s.name}
              </button>
            </h2>
            <button
              className={`tap${kgOpen || s.kg === null ? ' guess' : ''}`}
              onClick={() => onEdit('kg')}
              aria-label={s.kg === null ? 'No weight, set one' : `${fmtKg(s.kg)} ${unitWord()}, change the weight`}
            >
              {question === 'kg-guess' && <em>Guess</em>}
              {s.kg === null ? (
                <em>{kgOpen ? 'No weight' : 'Bodyweight'}</em>
              ) : (
                <span className="kg">
                  {fmtKg(s.kg)}
                  <span>{unitLabel()}</span>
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
            ) : item.served && showWhere ? (
              <>
                <ServedTag served={item.served} />
                {onReport && (
                  <ReportButton
                    onReport={(reason) =>
                      onReport({ kind: 'reading', reason, input: modelInput(s.source), output: `${s.name} ${fmtWork(s)}${s.kg !== null ? ` ${fmtWeightWithUnit(s.kg)}` : ''}`, served: item.served! })
                    }
                  />
                )}
              </>
            ) : s.sets === 0 || (s.reps === null && s.seconds === null) ? null : (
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
        </div>
      )}
    </div>
  )
}

/* --------------------------------------------------------- one class */

/** A run, a game or a class on the route: a long station, because it is a stretch of time and not a count of sets. */
function ClassRow({
  item,
  style,
  asking,
  dashed,
  editing,
  onPick,
  onEdit,
  onPatch,
  onDone,
  onRemove,
}: {
  item: ClassItem
  /** The colour of the line this activity rides on. */
  style?: React.CSSProperties
  /** The app does not know this activity, and is asking which line it rides on. */
  asking: boolean
  dashed: boolean
  editing: boolean
  onPick: (line: Line) => void
  onEdit: () => void
  onPatch: (e: ClassEdit) => void
  onDone: (typedName: string) => void
  onRemove: () => void
}) {
  const showWhere = useShowWhere()
  const c = item.shown
  return (
    <div className={`row stn klass${dashed ? ' dashed' : ''}`} style={style}>
      <Rail kind={c.name && !asking ? 'class' : 'open'} />
      {editing ? (
        <ClassEditor block={c} onPatch={onPatch} onDone={onDone} onRemove={onRemove} />
      ) : (
        <div className="stnbody">
          <div className="r1">
            <h2>
              <button className="tap" onClick={onEdit} aria-label={`${c.name}, change the activity`}>
                {c.name}
              </button>
            </h2>
            <button className="tap" onClick={onEdit} aria-label={c.minutes === 0 ? 'Time not known, add the time' : `${c.minutes} minutes, change the time`}>
              {c.minutes === 0 ? (
                <span className="unit">Time not known</span>
              ) : (
                <span className="kg">
                  {c.minutes}
                  <span>min</span>
                </span>
              )}
            </button>
          </div>
          <div className="r2">
            {item.served && showWhere && !item.byHand && !asking ? (
              <ServedTag served={item.served} />
            ) : (
              <span className="unit">
                {item.byHand === 'added' ? 'Added by hand' : item.byHand === 'changed' ? 'Changed by hand' : asking ? 'New to the app' : `${LINE_NAME[c.line]} line`}
              </span>
            )}
            <button className="change" onClick={onEdit}>
              Change
            </button>
          </div>
          {asking && <LineNotice name={c.name} onPick={onPick} />}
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
        <span>Activity</span>
        <input
          value={name}
          placeholder="What did you do?"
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
          <span>{unitLabel()},</span>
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
        <b>{name}</b> is new to the app. Which line is it on?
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
  focus,
  onPatch,
  onDone,
  onRemove,
}: {
  station: Station
  focus: Field
  onPatch: (e: Edit) => void
  /** Called with the name as typed, which may not have reached the station yet. */
  onDone: (typedName: string) => void
  onRemove: () => void
}) {
  const [name, setName] = useState(s.name)
  const box = useRef<HTMLFormElement>(null)
  const timed = s.seconds !== null

  useEffect(() => {
    box.current?.scrollIntoView({ block: 'nearest', behavior: 'smooth' })
  }, [])

  const commitName = () => {
    if (name.trim() && name.trim().toLowerCase() !== s.name.toLowerCase()) onPatch({ name: name.trim() })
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
          Weight <small>{unitLabel()}</small>
        </span>
        <Stepper
          label={`weight in ${unitWord()}`}
          value={s.kg === null ? null : weightValue(s.kg)}
          limits={weightUnit() === 'lb' ? LIMITS.lb : LIMITS.kg}
          empty="none"
          decimal
          autoFocus={focus === 'kg'}
          onSet={(n) => onPatch({ kg: n === null ? null : toKg(n) })}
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
  // The value is already in the field's own unit (sets, reps, seconds, or a weight in kg or lb): shown as it is.
  const shown = text ?? (value === null ? '' : fmtNumber(value))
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

/* ------------------------------------------------------------ icons */

const PhoneIcon = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true">
    <rect x="6.5" y="2.5" width="11" height="19" rx="2.5" />
    <path d="M10.500 18h3" />
  </svg>
)

const MicIcon = () => (
  <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <rect x="9" y="3" width="6" height="11" rx="3" />
    <path d="M5.500 11.500a6.500 6.500 0 0 0 13 0M12 18v3" />
  </svg>
)

export const LockIcon = () => (
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <rect x="5" y="10.5" width="14" height="10" rx="2" />
    <path d="M8 10.500V7.500a4 4 0 0 1 8 0v3" />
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

/** Which path read a station the rules could not: shown on the station itself. */
function ServedTag({ served }: { served: Served }) {
  const showWhere = useShowWhere()
  if (!showWhere) return null
  return <span className={`servedtag ${served}`}>{served === 'on-device' ? 'Read on this device' : 'Read in the cloud'}</span>
}

/* ------------------------------------------------------------- days */

/** The moment a session on `day` is kept at: now for today; for an earlier day, that day at this time of day. */
function atOn(day: string, hour?: number): string {
  const now = new Date()
  const [y, m, d] = day.split('-').map(Number)
  if (day === dayKey(now) && hour === undefined) return now.toISOString()
  return new Date(y, m - 1, d, hour ?? now.getHours(), hour === undefined ? now.getMinutes() : 0).toISOString()
}

const asDate = (day: string) => {
  const [y, m, d] = day.split('-').map(Number)
  return new Date(y, m - 1, d)
}
const longDay = (day: string) => asDate(day).toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'short' })
const shortDay = (day: string) => asDate(day).toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric' })
const weekdayOf = (day: string) => asDate(day).toLocaleDateString('en-GB', { weekday: 'long' })

/** Today and the six days before it, as YYYY-MM-DD, newest first. */
function lastWeek(): string[] {
  const now = new Date()
  return Array.from({ length: 7 }, (_, i) => dayKey(new Date(now.getFullYear(), now.getMonth(), now.getDate() - i)))
}

/** What was kept as rest, and what is still to say. */
function restSummary(rests: string[], empty: string[]): string | null {
  const kept = !rests.length ? '' : rests.length === 1 ? `${longDay(rests[0])} kept as a rest day.` : `Rest days kept: ${rests.map(shortDay).join(', ')}.`
  const next = empty.length ? `Now say what you did on ${empty.map(longDay).join(' and ')}.` : ''
  return [kept, next].filter(Boolean).join(' ') || null
}
