import { useEffect, useRef, useState } from 'react'
import { fmtDate } from './lib/format'
import { learn, loadLearned } from './lib/learned'
import { planTomorrow, readNoteOnDevice } from './lib/ai'
import { noteFromRules, withModelReading } from './lib/bodyNotes'
import { currentPlan } from './lib/planImport'
import { firebaseConfigured } from './lib/firebase'
import { shouldPlan } from './lib/tomorrow'
import type { BodyNote, Report, Session, Suggestion } from './lib/model'
import { isSampleSession, isSampleSuggestion, sampleSessions, sampleSuggestion } from './lib/sample'
import { localStorageFor, privateStorageFor } from './lib/storage'
import { sendReport, startBackup, turnBackupOffAndErase, turnBackupOn } from './lib/sync'
import { useCollection } from './lib/useCollection'
import { useMedia } from './lib/useMedia'
import { AiCheck } from './screens/AiCheck'
import { History } from './screens/History'
import { Insights } from './screens/Insights'
import { Log } from './screens/Log'
import { Today } from './screens/Today'
import { Welcome } from './screens/Welcome'

type Tab = 'log' | 'today' | 'history' | 'insights'

// Where records live. Screens only see the interface, so a synced store can replace this.
const storage = localStorageFor(localStorage)
// Notes about the body. Their own store, on this device only: nothing here is synced or sent anywhere.
const privateStore = privateStorageFor(localStorage)
// The cloud copy of sessions and suggested sessions, if the person has turned it on. Never the private store.
startBackup(storage, localStorage)

const WELCOMED = 'unhinged.welcomed.v1'

/** From this width the app is a desk layout: navigation on the left, a second pane on the right. */
const WIDE = '(min-width: 1040px)'

export default function App() {
  const [tab, setTab] = useState<Tab>('log')
  const [revise, setRevise] = useState<Session | null>(null)
  const [status, setStatus] = useState<string | null>(null)
  const [plan, setPlan] = useState<Suggestion | null>(null)
  const [aiOpen, setAiOpen] = useState(false)
  const [planning, setPlanning] = useState(false)
  const [planError, setPlanError] = useState<string | null>(null)
  const sessions = useCollection(storage.sessions)
  const suggestions = useCollection(storage.suggestions)
  const bodyNotes = useCollection(privateStore.bodyNotes)
  // The training plan the person imported, if any. (`plan` below is a suggested session being started.)
  const ownPlan = currentPlan(useCollection(storage.plans))
  const wide = useMedia(WIDE)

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

  /** Keeps a flag on something a model wrote, and sends it to us so it can be looked at. */
  const report = (r: Omit<Report, 'id' | 'at'>) => {
    const full: Report = { ...r, id: crypto.randomUUID(), at: new Date().toISOString() }
    void storage.reports.put(full)
    sendReport(full)
  }

  // Tomorrow's session is written in the cloud while online, and stored so Today reads it with no signal.
  const writeTomorrow = (auto: boolean) => {
    if (!firebaseConfigured || planning || (auto && !navigator.onLine)) return
    setPlanning(true)
    setPlanError(null)
    planTomorrow(storage.sessions.current(), new Date(), currentPlan(storage.plans.current()))
      .then((s) => {
        if (s) void storage.suggestions.put(s)
        else if (!auto) setPlanError('That did not come back in a usable shape. Try again in a moment.')
      })
      .catch((e: unknown) => {
        if (!auto) setPlanError(/quota|429|exhausted/i.test(String(e)) ? 'The free cloud allowance is used up for now. It resets daily.' : 'Could not reach the cloud. It will try again this evening while you are online.')
      })
      .finally(() => setPlanning(false))
  }

  // In the evening, once a day, with something logged: write tomorrow's session without being asked.
  useEffect(() => {
    if (shouldPlan(suggestions, sessions, new Date())) writeTomorrow(true)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sessions.length])
  const [learned, setLearned] = useState(() => loadLearned(localStorage))
  // The welcome is shown once, to someone with nothing saved.
  const [welcomed, setWelcomed] = useState(
    () => localStorage.getItem(WELCOMED) === '1' || storage.sessions.current().length > 0,
  )
  const hasSample = sessions.some(isSampleSession) || suggestions.some(isSampleSuggestion)

  const enter = (withSample: boolean) => {
    localStorage.setItem(WELCOMED, '1')
    if (withSample) {
      const now = new Date()
      for (const s of sampleSessions(now)) void storage.sessions.put(s)
      void storage.suggestions.put(sampleSuggestion(now))
      setTab('today')
    }
    setWelcomed(true)
  }

  const removeSample = () => {
    for (const n of bodyNotes.filter((x) => sessions.some((s) => isSampleSession(s) && s.id === x.sessionId))) void privateStore.bodyNotes.remove(n.id)
    for (const s of sessions.filter(isSampleSession)) void storage.sessions.remove(s.id)
    for (const s of suggestions.filter(isSampleSuggestion)) void storage.suggestions.remove(s.id)
    if (plan && isSampleSuggestion(plan)) setPlan(null)
    if (revise && isSampleSession(revise)) setRevise(null)
  }

  const go = (t: Tab) => {
    setAiOpen(false)
    setRevise(null)
    setPlan(null)
    setStatus(null)
    setTab(t)
  }

  if (!welcomed)
    return (
      <div className="app solo">
        <header className="head">
          <h1 className="wordmark">Unhinged</h1>
        </header>
        <div className="stage">
          <Welcome onStart={() => enter(false)} onSample={() => enter(true)} />
        </div>
      </div>
    )

  return (
    <div className="app">
      <header className="head">
        <h1 className="wordmark">Unhinged</h1>
        <span className="date">{fmtDate(new Date())}</span>
        <button className="aibtn" aria-label="Where the reading happens" aria-expanded={aiOpen} onClick={() => setAiOpen((v) => !v)}>
          <ChipIcon />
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
      <div className="stage">
        {aiOpen && (
          <AiCheck
            onClose={() => setAiOpen(false)}
            onBackupOn={() => turnBackupOn(storage, localStorage)}
            onBackupErase={() => void turnBackupOffAndErase(localStorage)}
          />
        )}
        {!aiOpen && tab === 'log' && (
          <Log
            key={revise?.id ?? plan?.id ?? 'new'}
            sessions={sessions}
            revise={revise ?? undefined}
            plan={plan ?? undefined}
            learned={learned}
            onLearn={(name, line) => setLearned((cur) => learn(localStorage, cur, name, line))}
            onReport={report}
            onNote={keepNote}
            onCancel={() => go(plan ? 'today' : 'history')}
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
        {!aiOpen && tab === 'insights' && <Insights sessions={sessions} />}
        {!aiOpen && tab === 'today' && (
          <Today
            suggestions={suggestions}
            sessions={sessions}
            onLog={() => go('log')}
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
        <aside className="side" aria-label={tab === 'insights' ? 'History' : 'This week'}>
          {tab === 'insights' ? (
            <History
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
            <Insights sessions={sessions} />
          )}
        </aside>
      )}
      <Nav tab={tab} onTab={go} />
    </div>
  )
}

/* ---------------------------------------------------------------- Nav */

function Nav({ tab, onTab }: { tab: Tab; onTab: (t: Tab) => void }) {
  const items: Array<[Tab, string, React.ReactNode]> = [
    ['log', 'Log', <path key="p" d="M9 3v4.5M9 16.5V21M15 9.5h5M15 14.5h5M13.400 12a4.400 4.400 0 1 1-8.800 0 4.400 4.400 0 0 1 8.800 0Z" />],
    ['today', 'Today', <path key="p" d="M6.500 5h11A2.500 2.500 0 0 1 20 7.500V18a2.500 2.500 0 0 1-2.500 2.500h-11A2.500 2.500 0 0 1 4 18V7.500A2.500 2.500 0 0 1 6.500 5ZM4 10h16M8.500 3v4M15.500 3v4" />],
    ['history', 'History', <path key="p" d="M20.600 12a8.600 8.600 0 1 1-17.200 0 8.600 8.600 0 0 1 17.200 0ZM12 7.400V12l3.200 2" />],
    ['insights', 'Insights', <path key="p" d="M6 20v-6M12 20V5M18 20V10" />],
  ]
  return (
    <nav className="nav" aria-label="Main">
      {items.map(([id, label, icon]) => (
        <button key={id} className={id === tab ? 'cur' : undefined} aria-current={id === tab ? 'page' : undefined} onClick={() => onTab(id)}>
          <span className="pill">
            <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
              {icon}
            </svg>
          </span>
          {label}
        </button>
      ))}
    </nav>
  )
}

const ChipIcon = () => (
  <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <rect x="6" y="6" width="12" height="12" rx="2.5" />
    <path d="M9.5 3v3M14.5 3v3M9.5 18v3M14.5 18v3M3 9.5h3M3 14.5h3M18 9.5h3M18 14.5h3" />
  </svg>
)

