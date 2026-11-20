import { useState } from 'react'
import { fmtDate, fmtKg, fmtMinutes, fmtWork, LINE_NAME } from './lib/format'
import type { Session } from './lib/model'
import { localStorageFor } from './lib/storage'
import { useCollection } from './lib/useCollection'
import { Log } from './screens/Log'

type Tab = 'log' | 'today' | 'history' | 'insights'

// Where records live. Screens only see the interface, so a synced store can replace this.
const storage = localStorageFor(localStorage)

export default function App() {
  const [tab, setTab] = useState<Tab>('log')
  const sessions = useCollection(storage.sessions)

  return (
    <div className="app">
      <header className="head">
        <h1 className="wordmark">Unhinged</h1>
        <span className="date">{fmtDate(new Date())}</span>
      </header>
      {tab === 'log' && <Log sessions={sessions} onSave={(s) => void storage.sessions.put(s)} />}
      {tab === 'history' && <History sessions={sessions} />}
      {(tab === 'today' || tab === 'insights') && (
        <main className="page">
          <p className="empty">This screen is not built yet.</p>
        </main>
      )}
      <Nav tab={tab} onTab={setTab} />
    </div>
  )
}

/* ------------------------------------------------------------ History */

function History({ sessions }: { sessions: Session[] }) {
  if (!sessions.length)
    return (
      <main className="page">
        <p className="empty">Nothing saved yet. Your sessions will appear here as routes.</p>
      </main>
    )
  return (
    <main className="page history">
      {[...sessions].reverse().map((s) => (
        <article key={s.id} style={{ ['--line' as string]: `var(--${s.line})` }}>
          <header>
            <h2>
              <i /> {LINE_NAME[s.line]} line
            </h2>
            <time dateTime={s.at}>{fmtDate(new Date(s.at))}</time>
          </header>
          {s.words && <p className="said">{s.words}</p>}
          <ul>
            {s.stations.map((st, i) => (
              <li key={i}>
                <span>{st.name}</span>
                <span>{fmtWork(st)}</span>
                <span>{st.kg === null ? 'no weight' : `${fmtKg(st.kg)} kg`}</span>
              </li>
            ))}
            {s.classes.map((c, i) => (
              <li key={'c' + i}>
                <span>{c.name}</span>
                <span className="kind">class</span>
                <span>{fmtMinutes(c.minutes)}</span>
              </li>
            ))}
          </ul>
        </article>
      ))}
    </main>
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
