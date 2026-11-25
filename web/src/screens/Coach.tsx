import { useEffect, useMemo, useRef, useState } from 'react'
import { askCoach } from '../lib/ai'
import { activeNiggles } from '../lib/bodyNotes'
import { addReply, coachContext, limitsFrom, toCoachReply, type CoachTurn, type Limit } from '../lib/coach'
import { firebaseConfigured } from '../lib/firebase'
import type { BodyNote, Plan, Session } from '../lib/model'
import { cloudProblemOf } from '../lib/readerStatus'
import { useShowWhere } from '../lib/showWhere'
import { digest } from '../lib/tomorrow'

const TURNS_KEY = 'unhinged.coach.v1'
const SHARED_KEY = 'unhinged.coach.shared.v1'

const load = <T,>(key: string, fallback: T): T => {
  try {
    const raw = localStorage.getItem(key)
    return raw ? (JSON.parse(raw) as T) : fallback
  } catch {
    return fallback
  }
}
const keep = (key: string, value: unknown) => {
  try {
    localStorage.setItem(key, JSON.stringify(value))
  } catch {
    /* storage full or blocked: the conversation just is not kept */
  }
}

const STARTERS = ['Why these exercises on these days?', 'I want my legs day to be harder', 'I play cricket four afternoons a week', 'Should I rest today?']

/**
 * A conversation about the plan. The coach answers, and when the person asks for a change or agrees to one, a card
 * shows exactly what changes, worked out in code; nothing changes until the person applies it. The conversation is
 * kept on this device. What is said here goes to the cloud; notes about the body do not, only the limits the person
 * chooses to share, which name a part of the body and nothing else.
 */
export function Coach({
  plan,
  sessions,
  notes,
  onApply,
  onClose,
}: {
  plan: Plan | null
  sessions: Session[]
  notes: BodyNote[]
  onApply: (p: Plan) => void
  onClose: () => void
}) {
  const showWhere = useShowWhere()
  const [turns, setTurns] = useState<CoachTurn[]>(() => load<CoachTurn[]>(TURNS_KEY, []))
  const [shared, setShared] = useState<string[]>(() => load<string[]>(SHARED_KEY, []))
  const [words, setWords] = useState('')
  const [thinking, setThinking] = useState(false)
  const [problem, setProblem] = useState<string | null>(null)
  const end = useRef<HTMLDivElement>(null)
  const box = useRef<HTMLTextAreaElement>(null)

  const now = new Date()
  const offered: Limit[] = useMemo(() => limitsFrom(activeNiggles(notes, new Date())), [notes])

  // Effects return nothing: Chrome's smooth scrolling now returns a promise, which React would take for a clean-up.
  useEffect(() => {
    keep(TURNS_KEY, turns)
  }, [turns])
  useEffect(() => {
    keep(SHARED_KEY, shared)
  }, [shared])
  useEffect(() => {
    void end.current?.scrollIntoView({ block: 'end', behavior: 'smooth' })
  }, [turns.length, thinking])

  const send = async (text: string) => {
    const said = text.trim()
    if (!said || thinking) return
    if (!navigator.onLine) return setProblem('The coach needs a connection. Your log and plan still work offline.')
    const asked: CoachTurn[] = [...turns, { role: 'user', text: said }]
    setTurns(asked)
    setWords('')
    setProblem(null)
    setThinking(true)
    try {
      const own = sessions.filter((s) => !s.sample)
      const context = coachContext({ plan, digest: digest(own.length ? own : sessions, now), limits: offered.filter((l) => shared.includes(l.id)), now })
      // The model is given the words of each turn; a card it proposed is described by what it changed.
      const history = asked.map((t) => ({ ...t, text: t.proposal ? `${t.text}\n(Proposed: ${t.proposal.changes.join('; ')}${t.applied ? '; applied' : ''})` : t.text }))
      const { json } = await askCoach(history, context)
      const reply = toCoachReply(json, plan, new Date(), crypto.randomUUID())
      const turn: CoachTurn = reply ? { role: 'coach', text: reply.text, proposal: reply.proposal } : { role: 'coach', text: 'That did not come back in a usable shape. Ask again in a moment.' }
      // Joined to the conversation as kept now (a card may have been applied, or the conversation started over), and
      // kept straight away, so an answer that lands after Done is there next time.
      const next = addReply(load<CoachTurn[]>(TURNS_KEY, []), asked, turn)
      keep(TURNS_KEY, next)
      setTurns(next)
    } catch (e) {
      const p = cloudProblemOf(e)
      setProblem(
        p === 'quota'
          ? 'The free cloud allowance is used up for now. It resets daily.'
          : p === 'app-check'
            ? 'The cloud turned this request down just now. Try again later.'
            : 'Could not reach the coach just now. Try again in a moment.',
      )
    } finally {
      setThinking(false)
      box.current?.focus()
    }
  }

  const apply = (i: number) => {
    const t = turns[i]
    if (!t.proposal) return
    onApply(t.proposal.plan)
    setTurns(turns.map((x, j) => (j === i ? { ...x, applied: true } : x)))
  }

  return (
    <main className="page coach">
      <header className="coachhead">
        <h2>Coach</h2>
        {turns.length > 0 && (
          <button className="change" onClick={() => setTurns([])}>
            Start over
          </button>
        )}
        <button className="change" onClick={onClose}>
          Done
        </button>
      </header>

      {!firebaseConfigured ? (
        <p className="coachintro">The coach needs a Firebase project with AI Logic. Your log and plan work without it.</p>
      ) : (
        <>
          {turns.length === 0 && (
            <p className="coachintro">
              Ask about your plan, or what to do today. The coach sees your plan and what you logged over the last four weeks, and suggests changes you can apply.
              {showWhere ? ' It runs in the cloud.' : ''}
            </p>
          )}

          {offered.length > 0 && (
            <section className="coachlimits" aria-label="Limits the coach may know">
              <p>
                Your notes about your body stay on this device. Share a limit, and the coach plans around it without seeing your words:
              </p>
              <div className="chips">
                {offered.map((l) => {
                  const on = shared.includes(l.id)
                  return (
                    <button key={l.id} className={on ? 'chip on' : 'chip'} aria-pressed={on} onClick={() => setShared(on ? shared.filter((x) => x !== l.id) : [...shared, l.id])}>
                      {on ? 'Shared: ' : 'Share: '}
                      {l.text}
                    </button>
                  )
                })}
              </div>
            </section>
          )}

          <div className="coachturns" aria-live="polite">
            {turns.map((t, i) => (
              <div key={i} className={t.role === 'user' ? 'turn me' : 'turn coach'}>
                <p>{t.text}</p>
                {t.proposal && (
                  <section className="proposal" aria-label="A change to your plan">
                    <h3>{plan ? 'Change to your plan' : 'A plan for you'}</h3>
                    <ul>
                      {t.proposal.changes.map((c, j) => (
                        <li key={j}>{c}</li>
                      ))}
                    </ul>
                    {t.applied ? (
                      <p className="applied">Applied. Each evening’s session follows it.</p>
                    ) : (
                      <button className="btn yes" onClick={() => apply(i)}>
                        Apply to my plan
                      </button>
                    )}
                  </section>
                )}
              </div>
            ))}
            {thinking && (
              <p className="turn coach thinking" role="status">
                {showWhere ? 'Thinking, in the cloud…' : 'Thinking…'}
              </p>
            )}
            <div ref={end} />
          </div>

          {turns.length === 0 && (
            <div className="chips starters">
              {STARTERS.map((s) => (
                <button key={s} className="chip" onClick={() => void send(s)}>
                  {s}
                </button>
              ))}
            </div>
          )}

          {problem && (
            <p className="acerror" role="alert">
              {problem}
            </p>
          )}

          <form
            className="coachask"
            onSubmit={(e) => {
              e.preventDefault()
              void send(words)
            }}
          >
            <textarea
              ref={box}
              rows={1}
              value={words}
              placeholder="Ask your coach"
              aria-label="Ask your coach"
              onChange={(e) => setWords(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && !e.shiftKey) {
                  e.preventDefault()
                  void send(words)
                }
              }}
            />
            <button className="btn yes" type="submit" disabled={!words.trim() || thinking}>
              Send
            </button>
          </form>
        </>
      )}
    </main>
  )
}
