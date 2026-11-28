import { flushSync } from 'react-dom'
import { useEffect, useRef, useState } from 'react'
import { fmtDate } from './lib/format'
import { learn, loadLearned } from './lib/learned'
import { planTomorrow, readNoteOnDevice, warmReader } from './lib/ai'
import { noteFromRules, withModelReading } from './lib/bodyNotes'
import { currentPlan, fromPlanDay } from './lib/planImport'
import { lateQuip } from './lib/quip'
import { foldDays } from './lib/joinDay'
import { firebaseConfigured } from './lib/firebase'
import { fallbackSuggestion, lastLogged, shouldPlan, tomorrowOf } from './lib/tomorrow'
import { cloudProblemOf } from './lib/readerStatus'
import type { BodyNote, Report, Session, Suggestion } from './lib/model'
import { isSampleSession, isSampleSuggestion, sampleSessions, sampleSuggestion } from './lib/sample'
import { localStorageFor, privateStorageFor } from './lib/storage'
import { accountNow, deleteAccountNow, sendReport, signIn, signOutNow, startCloud, turnBackupOffAndErase, useAccount } from './lib/sync'
import { useCollection } from './lib/useCollection'
import { useMedia } from './lib/useMedia'
import { draftDay, type Draft } from './lib/today'
import { History } from './screens/History'
import { Home } from './screens/Home'
import { Insights } from './screens/Insights'
import { Log } from './screens/Log'
import { PlanScreen } from './screens/Plan'
import { Coach } from './screens/Coach'
import { Settings } from './screens/Settings'
import { Tour } from './screens/Tour'
import { LinePage, LiftPage } from './screens/Detail'
import type { Line } from './lib/lifts'
import { useWeightUnit } from './lib/units'

type Tab = 'home' | 'log' | 'plan' | 'history'

// Where records live. Screens only see the interface, so a synced store can replace this.
const storage = localStorageFor(localStorage)
// Notes about the body. Their own store, on this device only: nothing here is synced or sent anywhere.
const privateStore = privateStorageFor(localStorage)
// The cloud copy of sessions and suggested sessions, if the person has turned it on. Never the private store.
startCloud(storage, localStorage)

const WELCOMED = 'unhinged.welcomed.v1'

// Arriving from the front page with the choice already made there: start logging, or start with the sample
// data (only into an empty log). Done before the first draw, so the welcome does not flash past.
const start = new URLSearchParams(location.search).get('start')
if (start === 'log' || start === 'sample') {
  localStorage.setItem(WELCOMED, '1')
  if (start === 'sample' && storage.sessions.current().length === 0) {
    const now = new Date()
    for (const s of sampleSessions(now)) void storage.sessions.put(s)
    void storage.suggestions.put(sampleSuggestion(now))
  }
  history.replaceState(null, '', '/app')
}
/** Where the app opens: Log for someone who came in to log, otherwise Home. */
const firstTab: Tab = start === 'log' ? 'log' : 'home'

/** From this width the app is a desk layout: navigation on the left, a second pane on the right. */
const WIDE = '(min-width: 1040px)'

export default function App() {
  const [tab, setTab] = useState<Tab>(firstTab)
  const [revise, setRevise] = useState<Session | null>(null)
  // A session for today or tomorrow being typed or changed on the Log screen.
  const [draft, setDraft] = useState<Draft | null>(null)
  // A line chosen on an empty Home, typed into Log for the person.
  const [startWords, setStartWords] = useState<string | null>(null)
  const [status, setStatus] = useState<string | null>(null)
  const [plan, setPlan] = useState<Suggestion | null>(null)
  const [aiOpen, setAiOpen] = useState(false)
  // A line's page or a lift's page, opened from Home; the lift remembers the line it was opened from.
  const [detail, setDetail] = useState<{ line: Line; lift: string | null } | { line: null; lift: string } | null>(null)
  // The tour, opened again from Settings.
  const [tourOpen, setTourOpen] = useState(false)
  const [planning, setPlanning] = useState(false)
  const [planError, setPlanError] = useState<string | null>(null)
  const sessions = useCollection(storage.sessions)
  const suggestions = useCollection(storage.suggestions)
  const bodyNotes = useCollection(privateStore.bodyNotes)
  // The coach opens over Plan.
  const [coaching, setCoaching] = useState(false)
  // The training plan the person imported, if any. (`plan` below is a suggested session being started.)
  const ownPlan = currentPlan(useCollection(storage.plans))
  const wide = useMedia(WIDE)
  // A day of the imported plan set by the person as the session for a day: one session per day, so it takes the
  // place of any other for that day, and the daily writer leaves it alone.
  const setPlanDay = (day: number, forDay: string) => {
    if (!ownPlan) return
    const s = fromPlanDay(ownPlan, day, storage.sessions.current(), forDay, new Date(), crypto.randomUUID())
    for (const old of storage.suggestions.current().filter((x) => x.forDay === forDay)) void storage.suggestions.remove(old.id)
    void storage.suggestions.put(s)
  }

  // What was said about the body is saved at once as typed, read by plain code. When this device has the
  // on-device model it reads the note too and adds what it finds; with no such model nothing is asked.
  const keepNote = (words: string, sessionId?: string) => {
    const note = noteFromRules(words, new Date(), crypto.randomUUID(), sessionId)
    void privateStore.bodyNotes.put(note)
    void readNoteOnDevice(note.words).then((json) => {
      if (json !== null && privateStore.bodyNotes.current().some((n) => n.id === note.id)) void privateStore.bodyNotes.put(withModelReading(note, json))
    })
  }
  const notesOf = (s: Session): BodyNote[] => privateStore.bodyNotes.current().filter((n) => n.sessionId === s.id)
  // Deleting a session deletes its notes; undoing the delete brings them back.
  const removed = useRef(new Map<string, BodyNote[]>())
  const deleteSession = (s: Session) => {
    removed.current.set(s.id, notesOf(s))
    for (const n of notesOf(s)) void privateStore.bodyNotes.remove(n.id)
    void storage.sessions.remove(s.id)
  }
  const restoreSession = (s: Session) => {
    for (const n of removed.current.get(s.id) ?? []) void privateStore.bodyNotes.put(n)
    removed.current.delete(s.id)
    void storage.sessions.put(s)
  }

  // One log per day, for days saved twice before that was the rule (or brought in from another device): the later
  // sessions fold into the first, their notes about the body move with them, and the removed ones leave the cloud copy.
  useEffect(() => {
    const f = foldDays(sessions)
    if (!f.remove.length) return
    for (const n of privateStore.bodyNotes.current()) if (n.sessionId && f.into[n.sessionId]) void privateStore.bodyNotes.put({ ...n, sessionId: f.into[n.sessionId] })
    for (const s of f.put) void storage.sessions.put(s)
    for (const id of f.remove) void storage.sessions.remove(id)
  }, [sessions])

  /** Keeps a flag on something a model wrote, and sends it to us so it can be looked at. */
  const report = (r: Omit<Report, 'id' | 'at'>) => {
    const full: Report = { ...r, id: crypto.randomUUID(), at: new Date().toISOString() }
    void storage.reports.put(full)
    sendReport(full)
  }

  // Tomorrow's session is written in the cloud while online, and stored so Plan reads it with no signal. When the
  // cloud cannot write it, or writes one that fails our checks, it is written in code from the person's own log.
  const writeTomorrow = (auto: boolean) => {
    if (planning || (auto && !navigator.onLine)) return
    const now = new Date()
    const fromLog = () => fallbackSuggestion(storage.sessions.current(), tomorrowOf(now), now)
    if (!storage.sessions.current().length) {
      if (!auto) setPlanError('Log a session first: tomorrow’s is written from what you do.')
      return
    }
    if (!firebaseConfigured) {
      const s = fromLog()
      if (s) void storage.suggestions.put(s)
      return
    }
    setPlanning(true)
    setPlanError(null)
    planTomorrow(storage.sessions.current(), now, currentPlan(storage.plans.current()))
      .then((s) => {
        const kept = s ?? fromLog()
        if (kept) void storage.suggestions.put(kept)
        else if (!auto) setPlanError('That did not come back in a usable shape. Try again in a moment.')
      })
      .catch((e: unknown) => {
        const s = fromLog()
        if (s) return void storage.suggestions.put(s)
        if (auto) return
        const problem = cloudProblemOf(e)
        setPlanError(
          problem === 'quota'
            ? 'The free cloud allowance is used up for now. It resets daily.'
            : problem === 'app-check'
              ? 'The cloud turned this request down just now. Try again later.'
              : 'Could not reach the cloud. It will try again later, while you are online.',
        )
      })
      .finally(() => setPlanning(false))
  }

  // Chrome's on-device model takes seconds to start, so it is started on the first tap or key press anywhere,
  // not only in the box for typing; by the time a line is finished it is ready. Only when already downloaded.
  useEffect(() => {
    const warm = () => warmReader()
    window.addEventListener('pointerdown', warm, { once: true, capture: true })
    window.addEventListener('keydown', warm, { once: true, capture: true })
    return () => {
      window.removeEventListener('pointerdown', warm, { capture: true })
      window.removeEventListener('keydown', warm, { capture: true })
    }
  }, [])

  // From 5 pm, with something logged: write tomorrow's session without being asked, and again when something is
  // logged after the one the app wrote.
  const loggedAt = lastLogged(sessions)
  useEffect(() => {
    if (shouldPlan(suggestions, sessions, new Date())) writeTomorrow(true)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sessions.length, loggedAt])
  const [learned, setLearned] = useState(() => loadLearned(localStorage))
  // The tour is shown once, to someone with nothing saved.
  const [welcomed, setWelcomed] = useState(
    () => localStorage.getItem(WELCOMED) === '1' || storage.sessions.current().length > 0,
  )
  const hasSample = sessions.some(isSampleSession) || suggestions.some(isSampleSuggestion)
  const account = useAccount()
  const unit = useWeightUnit()

  /** Leaves the tour (or the empty Home) for a tab, with the sample data first if asked for. */
  const enter = (withSample: boolean, to: Tab = 'home') => {
    localStorage.setItem(WELCOMED, '1')
    if (withSample && storage.sessions.current().length === 0) {
      const now = new Date()
      for (const s of sampleSessions(now)) void storage.sessions.put(s)
      void storage.suggestions.put(sampleSuggestion(now))
    }
    setTourOpen(false)
    setWelcomed(true)
    go(to)
  }

  const removeSample = () => {
    for (const n of bodyNotes.filter((x) => sessions.some((s) => isSampleSession(s) && s.id === x.sessionId))) void privateStore.bodyNotes.remove(n.id)
    for (const s of sessions.filter(isSampleSession)) void storage.sessions.remove(s.id)
    for (const s of suggestions.filter(isSampleSuggestion)) void storage.suggestions.remove(s.id)
    if (plan && isSampleSuggestion(plan)) setPlan(null)
    if (revise && isSampleSession(revise)) setRevise(null)
  }

  /** Moves between Home and a detail page with a view transition where the browser has them. */
  const shift = (next: typeof detail) => {
    const doc = document as Document & { startViewTransition?: (cb: () => void) => unknown }
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    if (doc.startViewTransition && !reduced) doc.startViewTransition(() => flushSync(() => setDetail(next)))
    else setDetail(next)
  }

  const go = (t: Tab) => {
    setDetail(null)
    setAiOpen(false)
    setRevise(null)
    setPlan(null)
    setDraft(null)
    setStartWords(null)
    setStatus(null)
    setTab(t)
  }

  if (!welcomed || tourOpen)
    return (
      <Tour
        onSkip={() => (tourOpen ? setTourOpen(false) : enter(false))}
        onLog={() => enter(false, 'log')}
        onSample={sessions.length === 0 ? () => enter(true) : undefined}
        replay={tourOpen}
        account={
          account.state === 'out' || account.state === 'signing-in'
            ? {
                busy: account.state === 'signing-in',
                error: account.error,
                onSignIn: () =>
                  void signIn(storage, localStorage).then(() => {
                    if (accountNow().state === 'in') (tourOpen ? setTourOpen(false) : enter(false))
                  }),
              }
            : undefined
        }
      />
    )

  return (
    <div className="app">
      <header className="head">
        <h1 className="wordmark">Unhinged</h1>
        <span className="date">{fmtDate(new Date())}</span>
        <button className="aibtn" aria-label="Settings" aria-expanded={aiOpen} onClick={() => setAiOpen((v) => !v)}>
          <GearIcon />
        </button>
      </header>
      {hasSample && (
        <div className="samplebar" role="status">
          <span>Sample data, not yours</span>
          <button className="change" onClick={removeSample}>
            Remove
          </button>
        </div>
      )}
      {/* Every weight on every screen is shown in the unit in use; changing it in Settings redraws them. */}
      <div className="stage" key={unit}>
        {aiOpen && (
          <Settings
            onClose={() => setAiOpen(false)}
            onBackupErase={() => void turnBackupOffAndErase(localStorage)}
            onSignIn={() => void signIn(storage, localStorage)}
            onSignOut={() => void signOutNow(localStorage)}
            onDelete={() => void deleteAccountNow(storage, localStorage)}
            onTour={() => setTourOpen(true)}
            sessions={sessions}
          />
        )}
        {!aiOpen && detail?.lift != null && (
          <LiftPage key={detail.lift} name={detail.lift} sessions={sessions} onBack={() => shift(detail.line ? { line: detail.line, lift: null } : null)} />
        )}
        {!aiOpen && detail && detail.lift === null && detail.line && (
          <LinePage
            key={detail.line}
            line={detail.line}
            sessions={sessions}
            now={new Date()}
            onBack={() => shift(null)}
            onLift={(name) => setDetail({ line: detail.line!, lift: name })}
          />
        )}
        {!aiOpen && !detail && tab === 'home' && (
          <Home
            onLine={(line) => shift({ line, lift: null })}
            onDay={() => go('history')}
            sessions={sessions}
            suggestions={suggestions}
            onLog={() => go('log')}
            onPlan={() => go('plan')}
            onTry={(line) => {
              go('log')
              setStartWords(line)
            }}
            onSample={() => enter(true)}
            plan={ownPlan}
            onPlanDay={(day) => setPlanDay(day, draftDay(new Date()))}
          />
        )}
        {!aiOpen && tab === 'log' && (
          <Log
            key={revise?.id ?? plan?.id ?? (draft ? `draft-${draft.from?.id ?? 'new'}` : startWords ?? 'new')}
            startWords={startWords ?? undefined}
            sessions={sessions}
            revise={revise ?? undefined}
            plan={plan ?? undefined}
            draft={draft ?? undefined}
            onDraft={(s) => {
              // One session per day: the one set here takes the place of any other for that day.
              for (const old of storage.suggestions.current().filter((x) => x.forDay === s.forDay)) void storage.suggestions.remove(old.id)
              void storage.suggestions.put(s)
              go('plan')
            }}
            learned={learned}
            onLearn={(name, line) => setLearned((cur) => learn(localStorage, cur, name, line))}
            onReport={report}
            onNote={keepNote}
            onCancel={() => go(plan || draft ? 'plan' : 'history')}
            onQuip={(id, codeLine, text) => {
              // Only onto the session as it is now, if it is still there with the line written at the save.
              const next = lateQuip(storage.sessions.current().find((x) => x.id === id), codeLine, text)
              if (next) void storage.sessions.put(next)
            }}
            onSave={(s) => {
              void storage.sessions.put(s)
              setPlan(null)
              if (revise) {
                setRevise(null)
                setStatus('Changes saved.')
                setTab('history')
              }
            }}
          />
        )}
        {!aiOpen && tab === 'history' && (
          <History
            sessions={sessions}
            status={status}
            onEdit={(s) => {
              setRevise(s)
              setStatus(null)
              setTab('log')
            }}
            onDelete={(s) => {
              setStatus(null)
              deleteSession(s)
            }}
            onRestore={restoreSession}
            notes={bodyNotes}
            onDeleteNote={(n) => void privateStore.bodyNotes.remove(n.id)}
          />
        )}
        {!aiOpen && tab === 'plan' && coaching && (
          <Coach
            plan={ownPlan}
            sessions={sessions}
            notes={bodyNotes}
            onApply={(p) => {
              // One plan is in use at a time: the coach's takes the place of the old.
              for (const old of storage.plans.current()) void storage.plans.remove(old.id)
              void storage.plans.put(p)
            }}
            onClose={() => setCoaching(false)}
          />
        )}
        {!aiOpen && tab === 'plan' && !coaching && (
          <PlanScreen
            onCoach={firebaseConfigured ? () => setCoaching(true) : undefined}
            suggestions={suggestions}
            sessions={sessions}
            onLog={() => go('log')}
            onEdit={(s) => {
              go('log')
              setDraft({ from: s, forDay: s.forDay })
            }}
            onType={(forDay) => {
              go('log')
              setDraft({ from: null, forDay })
            }}
          onPlan={firebaseConfigured ? () => writeTomorrow(false) : undefined}
          planning={planning}
          planError={planError}
          onReport={report}
            notes={bodyNotes}
            plan={ownPlan}
            onPlanSave={
              firebaseConfigured
                ? (p) => {
                    // One plan is in use at a time: a new one takes the place of the old.
                    for (const old of storage.plans.current()) void storage.plans.remove(old.id)
                    void storage.plans.put(p)
                  }
                : undefined
            }
            onPlanRemove={(p) => void storage.plans.remove(p.id)}
            onPlanDay={setPlanDay}
            onAdjust={(s) => void storage.suggestions.put(s)}
            onEased={(id) => {
              const n = privateStore.bodyNotes.current().find((x) => x.id === id)
              if (n) void privateStore.bodyNotes.put({ ...n, easedAt: new Date().toISOString() })
            }}
            onStart={(s) => {
              setRevise(null)
              setPlan(s)
              setTab('log')
            }}
          />
        )}
      </div>
      {wide && (
        <aside className="side" aria-label={tab === 'home' ? 'History' : 'This week'}>
          {tab === 'home' ? (
            <History
              inSide
              sessions={sessions}
              status={null}
              onEdit={(s) => {
                setRevise(s)
                setTab('log')
              }}
              onDelete={deleteSession}
              onRestore={restoreSession}
              notes={bodyNotes}
              onDeleteNote={(n) => void privateStore.bodyNotes.remove(n.id)}
            />
          ) : (
            <Insights sessions={sessions} inSide />
          )}
        </aside>
      )}
      {/* Writing a session for a day is part of Plan, and changing a saved one is part of History. */}
      <Nav tab={draft || plan ? 'plan' : revise ? 'history' : tab} onTab={go} settingsOpen={aiOpen} onSettings={() => setAiOpen((v) => !v)} />
    </div>
  )
}

/* ---------------------------------------------------------------- Nav */

function Nav({ tab, onTab, settingsOpen, onSettings }: { tab: Tab; onTab: (t: Tab) => void; settingsOpen: boolean; onSettings: () => void }) {
  const items: Array<[Tab, string, React.ReactNode]> = [
    ['home', 'Home', <path key="p" d="M4 10.500 12 4l8 6.500V19a1.500 1.500 0 0 1-1.500 1.500h-4V15h-5v5.500h-4A1.500 1.500 0 0 1 4 19Z" />],
    ['log', 'Log', <path key="p" d="M9 3v4.5M9 16.5V21M15 9.5h5M15 14.5h5M13.400 12a4.400 4.400 0 1 1-8.800 0 4.400 4.400 0 0 1 8.800 0Z" />],
    ['plan', 'Plan', <path key="p" d="M6.500 5h11A2.500 2.500 0 0 1 20 7.500V18a2.500 2.500 0 0 1-2.500 2.500h-11A2.500 2.500 0 0 1 4 18V7.500A2.500 2.500 0 0 1 6.500 5ZM4 10h16M8.500 3v4M15.500 3v4" />],
    ['history', 'History', <path key="p" d="M20.600 12a8.600 8.600 0 1 1-17.200 0 8.600 8.600 0 0 1 17.200 0ZM12 7.400V12l3.200 2" />],
  ]
  return (
    <nav className="nav" aria-label="Main">
      {items.map(([id, label, icon]) => (
        <button key={id} className={id === tab && !settingsOpen ? 'cur' : undefined} aria-current={id === tab && !settingsOpen ? 'page' : undefined} onClick={() => onTab(id)}>
          <span className="pill">
            <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
              {icon}
            </svg>
          </span>
          {label}
        </button>
      ))}
      {/* On the desk layout, Settings sits at the foot of the navigation; on a phone it is the gear in the header. */}
      <button className={settingsOpen ? 'navset cur' : 'navset'} aria-current={settingsOpen ? 'page' : undefined} onClick={onSettings}>
        <span className="pill">
          <GearIcon />
        </span>
        Settings
      </button>
    </nav>
  )
}

const GearIcon = () => (
  <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <path d="M18.89 9.30 L21.42 10.13 L21.42 13.87 L18.89 14.70 L18.78 14.97 L19.98 17.33 L17.33 19.98 L14.97 18.78 L14.70 18.89 L13.87 21.42 L10.13 21.42 L9.30 18.89 L9.03 18.78 L6.67 19.98 L4.02 17.33 L5.22 14.97 L5.11 14.70 L2.58 13.87 L2.58 10.13 L5.11 9.30 L5.22 9.03 L4.02 6.67 L6.67 4.02 L9.03 5.22 L9.30 5.11 L10.13 2.58 L13.87 2.58 L14.70 5.11 L14.97 5.22 L17.33 4.02 L19.98 6.67 L18.78 9.03Z" />
    <circle cx="12" cy="12" r="3.200" />
  </svg>
)

