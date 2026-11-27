import { useEffect, useMemo, useState } from 'react'
import { newBests } from '../lib/depth'
import { fmtClassTime, fmtKg, fmtWork, LINE_NAME } from '../lib/format'
import type { BodyNote, Session } from '../lib/model'
import { linesOf } from '../lib/parse'
import { byDay, dayLabel } from '../lib/week'
import { LockIcon } from './Log'
import { fmtWeightWithUnit, unitLabel } from '../lib/units'

const fmtTime = (d: Date) => d.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })

export function History({
  sessions,
  status,
  onEdit,
  onDelete,
  onRestore,
  notes = [],
  onDeleteNote,
  inSide = false,
}: {
  sessions: Session[]
  /** Notes about the body, kept on this device. */
  notes?: BodyNote[]
  onDeleteNote?: (n: BodyNote) => void
  /** A line to announce on arrival, such as "Changes saved". */
  status: string | null
  onEdit: (s: Session) => void
  onDelete: (s: Session) => void
  onRestore: (s: Session) => void
  /** Drawn in the desktop side panel, beside another screen's main region. */
  inSide?: boolean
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
  // Which lifts in each session beat everything logged before it.
  const bests = useMemo(() => new Map(sessions.map((s) => [s.id, new Set(newBests(s, sessions).map((n) => n.toLowerCase()))])), [sessions])
  // Notes saved alone, with no session, are listed above the days.
  const loose = notes.filter((n) => !n.sessionId || !sessions.some((s) => s.id === n.sessionId)).sort((a, b) => b.at.localeCompare(a.at))

  // One main region per page: in the side panel this is a section.
  const Root = inSide ? 'section' : 'main'

  return (
    <>
      <Root className="page history" {...(inSide ? { 'aria-label': 'History' } : {})}>
        {status && !deleted && (
          <p className="arrived" role="status">
            {status}
          </p>
        )}
        {groups.length === 0 && loose.length === 0 && <p className="empty">Nothing saved yet. Your sessions will appear here as routes.</p>}
        {loose.length > 0 && (
          <section>
            <h2 className="day">Notes about your body</h2>
            {loose.map((n) => (
              <NoteLine key={n.id} note={n} now={now} dated onDelete={onDeleteNote} />
            ))}
          </section>
        )}
        {groups.map((g) => (
          <section key={g.day}>
            <h2 className="day">{dayLabel(new Date(g.sessions[0].at), now)}</h2>
            {g.sessions.map((s) =>
              s.rest || (!s.stations.length && !s.classes.length) ? (
                <article key={s.id} className="restday" aria-label={s.rest ? 'Rest day' : 'Off the rails'}>
                  <header>
                    <h3>
                      <span style={{ ['--line' as string]: 'var(--porcelain-3)' }}>
                        <i /> {s.rest ? 'Rest day' : 'Off the rails'}
                      </span>
                    </h3>
                  </header>
                  {!s.rest && <OffRails session={s} />}
                  {notes
                    .filter((n) => n.sessionId === s.id)
                    .map((n) => (
                      <NoteLine key={n.id} note={n} now={now} onDelete={onDeleteNote} />
                    ))}
                  <footer>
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
              ) : (
              <article key={s.id}>
                <header>
                  <h3>
                    {linesOf(s.stations, s.classes).map((l) => (
                      <span key={l} style={{ ['--line' as string]: `var(--${l})` }}>
                        <i /> {LINE_NAME[l]}
                      </span>
                    ))}
                    {linesOf(s.stations, s.classes).length > 1 ? 'lines' : 'line'}
                  </h3>
                  <time dateTime={s.at}>
                    {s.sample && <em>Sample</em>}
                    {fmtTime(new Date(s.at))}
                  </time>
                </header>
                {s.words && <p className="said">{s.words}</p>}
                {notes
                  .filter((n) => n.sessionId === s.id)
                  .map((n) => (
                    <NoteLine key={n.id} note={n} now={now} onDelete={onDeleteNote} />
                  ))}
                <ul>
                  {s.stations.map((st, i) => (
                    <li key={i}>
                      <span>
                        {st.name}
                        {bests.get(s.id)?.has(st.name.toLowerCase()) && <em className="bestplate small">New best</em>}
                      </span>
                      <span>{fmtWork(st)}</span>
                      <span>{st.kg === null ? 'bodyweight' : `${fmtKg(st.kg)} ${unitLabel()}`}</span>
                    </li>
                  ))}
                  {s.classes.map((c, i) => (
                    <li key={'c' + i}>
                      <span>{c.name}</span>
                      <span className="kind">{LINE_NAME[c.line]}</span>
                      <span>{fmtClassTime(c.minutes)}</span>
                    </li>
                  ))}
                </ul>
                <OffRails session={s} />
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
              ),
            )}
          </section>
        ))}
      </Root>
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

/** A note about the body as it was typed, with what was picked out of it. Shown only here, on this device. */
function NoteLine({ note, now, dated, onDelete }: { note: BodyNote; now: Date; dated?: boolean; onDelete?: (n: BodyNote) => void }) {
  const picked = [note.weightKg !== null ? fmtWeightWithUnit(note.weightKg) : '', ...note.niggles.map((g) => (g.side ? `${g.side} ${g.area}` : g.area))].filter(Boolean)
  return (
    <div className="hnote">
      <small>
        <LockIcon /> Note, kept on this device{dated ? ` · ${dayLabel(new Date(note.at), now)}` : ''}
        {note.easedAt ? ' · gone now' : ''}
      </small>
      <p>{note.words}</p>
      {picked.length > 0 && <span className="picked">{picked.join(' · ')}</span>}
      {onDelete && (
        <button className="change" onClick={() => onDelete(note)}>
          Delete note
        </button>
      )}
    </div>
  )
}

/** What went off the rails that day, and the app's line about it; nothing when there was none. */
function OffRails({ session }: { session: Session }) {
  if (!session.offRails?.length) return null
  return (
    <div className="offday">
      <p>
        <b>Off the rails</b> {session.offRails.map((r) => (r.count !== null ? `${r.name} × ${r.count}` : r.name)).join(', ')}
      </p>
      {session.quip && <p className="offquip">{session.quip}</p>}
    </div>
  )
}
