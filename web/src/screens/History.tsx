import { useEffect, useState } from 'react'
import { fmtKg, fmtMinutes, fmtWork, LINE_NAME } from '../lib/format'
import type { Session } from '../lib/model'
import { byDay, dayLabel } from '../lib/week'

const fmtTime = (d: Date) => d.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })

export function History({
  sessions,
  status,
  onEdit,
  onDelete,
  onRestore,
}: {
  sessions: Session[]
  /** A line to announce on arrival, such as "Changes saved". */
  status: string | null
  onEdit: (s: Session) => void
  onDelete: (s: Session) => void
  onRestore: (s: Session) => void
}) {
  const [deleted, setDeleted] = useState<Session | null>(null)
  const now = new Date()

  // The offer to undo stays for a few seconds, then the delete stands.
  useEffect(() => {
    if (!deleted) return
    const t = setTimeout(() => setDeleted(null), 7000)
    return () => clearTimeout(t)
  }, [deleted])

  const groups = byDay(sessions)

  return (
    <>
      <main className="page history">
        {status && !deleted && (
          <p className="arrived" role="status">
            {status}
          </p>
        )}
        {groups.length === 0 && <p className="empty">Nothing saved yet. Your sessions will appear here as routes.</p>}
        {groups.map((g) => (
          <section key={g.day}>
            <h2 className="day">{dayLabel(new Date(g.sessions[0].at), now)}</h2>
            {g.sessions.map((s) => (
              <article key={s.id} style={{ ['--line' as string]: `var(--${s.line})` }}>
                <header>
                  <h3>
                    <i /> {LINE_NAME[s.line]} line
                  </h3>
                  <time dateTime={s.at}>
                    {s.sample && <em>Sample</em>}
                    {fmtTime(new Date(s.at))}
                  </time>
                </header>
                {s.words && <p className="said">{s.words}</p>}
                <ul>
                  {s.stations.map((st, i) => (
                    <li key={i}>
                      <span>{st.name}</span>
                      <span>{fmtWork(st)}</span>
                      <span>{st.kg === null ? 'bodyweight' : `${fmtKg(st.kg)} kg`}</span>
                    </li>
                  ))}
                  {s.classes.map((c, i) => (
                    <li key={'c' + i}>
                      <span>{c.name}</span>
                      <span className="kind">{LINE_NAME[c.line]}</span>
                      <span>{fmtMinutes(c.minutes)}</span>
                    </li>
                  ))}
                </ul>
                <footer>
                  <button className="change" onClick={() => onEdit(s)}>
                    Change
                  </button>
                  <button
                    className="change"
                    onClick={() => {
                      onDelete(s)
                      setDeleted(s)
                    }}
                  >
                    Delete
                  </button>
                </footer>
              </article>
            ))}
          </section>
        ))}
      </main>
      {deleted && (
        <div className="undo" role="status">
          <p>Session deleted.</p>
          <button
            className="btn yes"
            onClick={() => {
              onRestore(deleted)
              setDeleted(null)
            }}
          >
            Undo
          </button>
        </div>
      )}
    </>
  )
}
