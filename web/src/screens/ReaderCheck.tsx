import { InferenceMode } from 'firebase/ai'
import { useEffect, useMemo, useRef, useState } from 'react'
import { deviceStatus, readWithModel, type DeviceStatus } from '../lib/ai'
import type { Session } from '../lib/model'
import {
  casesFromLog,
  checkReader,
  readingFromRead,
  report,
  summarise,
  type CheckPath,
  type CheckRow,
} from '../lib/readerCheck'
import type { Case } from '../lib/score'

/** Cloud lines are spaced so a check stays inside the free tier's requests per minute. */
const CLOUD_GAP_MS = 4500

type Source = 'log' | 'test' | 'heldout'

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms))

function browser(): string {
  const ua = navigator.userAgent
  const chrome = ua.match(/Chrome\/(\d+)/)?.[1]
  const os = /Mac OS X/.test(ua) ? 'Mac' : /Android/.test(ua) ? 'Android' : /Windows/.test(ua) ? 'Windows' : /Linux/.test(ua) ? 'Linux' : 'this computer'
  return chrome ? `Chrome ${chrome} on ${os}` : `a browser on ${os}`
}

const seconds = (ms: number | null) => (ms === null ? '–' : `${(ms / 1000).toFixed(1)} s`)

/**
 * Reads lines again on one path and compares each with its answer: the person's own log (what was saved), the shared
 * test lines, or the held-out lines (their expected readings). Shown under Developer details; it saves and changes
 * nothing.
 */
export function ReaderCheck({ sessions, device }: { sessions: Session[]; device: DeviceStatus | null }) {
  const [source, setSource] = useState<Source>('log')
  const [path, setPath] = useState<CheckPath>(device === 'available' ? 'device' : 'cloud')
  const [rows, setRows] = useState<CheckRow[] | null>(null)
  const [running, setRunning] = useState<{ done: number; total: number } | null>(null)
  const [copied, setCopied] = useState(false)
  const [testCases, setTestCases] = useState<Case[] | null>(null)
  const [heldOut, setHeldOut] = useState<Case[] | null>(null)
  const stop = useRef(false)
  const ran = useRef<{ source: Source; path: CheckPath } | null>(null)

  const log = useMemo(() => casesFromLog(sessions), [sessions])
  const deviceReady = device === 'available'
  const cases = source === 'log' ? log.cases : source === 'test' ? (testCases ?? []) : (heldOut ?? [])
  const count = cases.length

  // The test lines are loaded only when asked for, so they are not part of the app people download.
  useEffect(() => {
    if (source === 'test' && !testCases)
      void import('../../../shared/shorthand-cases.json').then((m) => setTestCases((m.default as unknown as { cases: Case[] }).cases))
    if (source === 'heldout' && !heldOut)
      void import('../../../shared/heldout-cases.json').then((m) => setHeldOut((m.default as unknown as { cases: Case[] }).cases))
  }, [source, testCases, heldOut])

  const start = async () => {
    const list = cases
    if (path === 'device' && (await deviceStatus()) !== 'available') return
    stop.current = false
    ran.current = { source, path }
    setRows([])
    setCopied(false)
    setRunning({ done: 0, total: list.length })
    const mode = path === 'device' ? InferenceMode.ONLY_ON_DEVICE : InferenceMode.ONLY_IN_CLOUD
    let first = true
    const out = await checkReader(
      list,
      async (c) => {
        if (path === 'cloud' && !first) await sleep(CLOUD_GAP_MS)
        first = false
        const last = c.lastWeights ?? {}
        const r = await readWithModel(c.text, c.text, {}, mode, (n) => last[n] ?? null, { fresh: true })
        return { reading: readingFromRead(r.read ?? []), served: r.served, ms: r.ms }
      },
      {
        onRow: (row, done) => {
          setRows((rs) => [...(rs ?? []), row])
          setRunning({ done, total: list.length })
        },
        stopped: () => stop.current,
      },
    )
    setRows(out)
    setRunning(null)
  }

  const copy = async () => {
    if (!rows || !ran.current) return
    const what = ran.current.source === 'log' ? `Own log, ${rows.length} lines` : ran.current.source === 'test' ? `Shared test lines, ${rows.length}` : `Held-out lines, ${rows.length}`
    try {
      await navigator.clipboard.writeText(report(rows, ran.current.path, what, browser(), new Date()))
      setCopied(true)
    } catch {
      setCopied(false)
    }
  }

  const s = rows && ran.current ? summarise(rows, ran.current.path) : null
  const misses = rows?.filter((r) => !r.ok) ?? []

  return (
    <div className="rcheck" aria-label="Check the reader">
      <h3>Check the reader</h3>
      <p className="acnote">Reads lines again and compares each with its answer. Nothing is saved or changed.</p>

      <div className="chips" role="radiogroup" aria-label="Which lines">
        <button role="radio" aria-checked={source === 'log'} className={`chip${source === 'log' ? ' on' : ''}`} disabled={!!running} onClick={() => setSource('log')}>
          Your log · {log.cases.length} {log.cases.length === 1 ? 'line' : 'lines'}
        </button>
        <button role="radio" aria-checked={source === 'test'} className={`chip${source === 'test' ? ' on' : ''}`} disabled={!!running} onClick={() => setSource('test')}>
          Shared test lines{testCases ? ` · ${testCases.length}` : ''}
        </button>
        <button role="radio" aria-checked={source === 'heldout'} className={`chip${source === 'heldout' ? ' on' : ''}`} disabled={!!running} onClick={() => setSource('heldout')}>
          Held-out lines{heldOut ? ` · ${heldOut.length}` : ''}
        </button>
      </div>
      <div className="chips" role="radiogroup" aria-label="Where">
        <button role="radio" aria-checked={path === 'device'} className={`chip${path === 'device' ? ' on' : ''}`} disabled={!!running || !deviceReady} onClick={() => setPath('device')}>
          On this device
        </button>
        <button role="radio" aria-checked={path === 'cloud'} className={`chip${path === 'cloud' ? ' on' : ''}`} disabled={!!running} onClick={() => setPath('cloud')}>
          In the cloud
        </button>
      </div>
      {!deviceReady && <p className="acnote">The on-device model is not ready in this browser, so only the cloud can be checked here.</p>}
      {path === 'cloud' && count > 1 && (
        <p className="acnote">Cloud lines are spaced {CLOUD_GAP_MS / 1000} s apart to stay inside the free allowance: about {Math.ceil((count * (CLOUD_GAP_MS + 2500)) / 60000)} min.</p>
      )}
      {source === 'log' && log.skipped > 0 && (
        <p className="acnote">
          {log.skipped} saved {log.skipped === 1 ? 'session is' : 'sessions are'} left out: rest days, and sessions with something added by hand.
        </p>
      )}

      {running ? (
        <button className="btn wide" onClick={() => (stop.current = true)}>
          Stop · {running.done} of {running.total}
        </button>
      ) : (
        <button className="btn yes wide" disabled={count === 0 || (path === 'device' && !deviceReady)} onClick={() => void start()}>
          Check {count} {count === 1 ? 'line' : 'lines'}
        </button>
      )}

      {s && s.total > 0 && (
        <div className="acanswer rresult" role="status">
          <p>
            <strong>
              {s.passed} of {s.total}
            </strong>{' '}
            read exactly as {ran.current?.source === 'log' ? 'saved' : 'expected'}
          </p>
          <small>
            median {seconds(s.medianMs)} · {s.onPath} of {s.total} {ran.current?.path === 'device' ? 'on this device' : 'in the cloud'}
            {s.errors ? ` · ${s.errors} not read` : ''}
          </small>
          {misses.length > 0 && (
            <ul className="rmiss">
              {misses.map((m) => (
                <li key={m.id}>
                  <q>{m.text}</q>
                  <span>{m.served.startsWith('error') ? m.served.replace('error: ', 'Not read: ') : 'Read differently'}</span>
                </li>
              ))}
            </ul>
          )}
          {!running && (
            <button className="change" onClick={() => void copy()}>
              {copied ? 'Copied' : 'Copy the results'}
            </button>
          )}
        </div>
      )}
    </div>
  )
}
