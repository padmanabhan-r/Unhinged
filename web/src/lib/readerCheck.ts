// Checks the model reader against lines people really typed: each saved session's words, read again on one path
// (this device or the cloud), and compared with what the person saved on the confirm sheet. Shown under
// Settings > Developer details. Nothing here is sent anywhere but the model the check asks.
import type { Session } from './model'
import type { Read } from './parse'
import { matches, type Case, type Reading } from './score'

export type CheckPath = 'device' | 'cloud'

export interface CheckRow {
  id: string
  text: string
  ok: boolean
  /** 'on-device', 'cloud', or 'error: …' when the line could not be read. */
  served: string
  ms: number
  expect: Reading
  got: Reading
}

export interface CheckSummary {
  passed: number
  total: number
  /** Median time of the lines that were read, in ms. */
  medianMs: number | null
  /** Lines answered on the path that was asked for. */
  onPath: number
  errors: number
}

/** What a session was saved as, in the test set's shape. */
export function readingOf(s: Pick<Session, 'stations' | 'classes'>): Reading {
  return {
    lifts: s.stations.map((x) => ({ lift: x.name, sets: x.sets, reps: x.reps ?? undefined, seconds: x.seconds ?? undefined, kg: x.kg })),
    classes: s.classes.map((c) => ({ name: c.name, minutes: c.minutes })),
  }
}

/**
 * The person's own sessions as test lines, oldest first. Left out: the sample, rest days, sessions with no words,
 * sessions typed in by hand, and any with a lift or activity added by hand (it has no words to be read from).
 * Each line carries the weights known before it, as the app had them when it was typed.
 */
export function casesFromLog(sessions: Session[]): { cases: Case[]; skipped: number } {
  const own = sessions.filter((s) => !s.sample).sort((a, b) => a.at.localeCompare(b.at))
  const cases: Case[] = []
  const known: Record<string, number> = {}
  let skipped = 0
  for (const s of own) {
    const checkable =
      !s.rest &&
      s.readBy !== 'manual' &&
      s.words.trim() !== '' &&
      s.stations.length + s.classes.length > 0 &&
      [...s.stations, ...s.classes].every((x) => x.source.trim() !== '')
    if (checkable) cases.push({ id: s.id, category: 'log', text: s.words, lastWeights: { ...known }, expect: readingOf(s) })
    else skipped++
    for (const st of s.stations) if (st.kg !== null) known[st.name] = st.kg
  }
  return { cases, skipped }
}

export type ReadOne = (c: Case) => Promise<{ reading: Reading; served: string; ms: number }>

/** Reads the lines one at a time, in order. A line that fails counts as a miss and the check goes on. */
export async function checkReader(
  cases: Case[],
  read: ReadOne,
  opts: { onRow?: (row: CheckRow, done: number) => void; stopped?: () => boolean } = {},
): Promise<CheckRow[]> {
  const rows: CheckRow[] = []
  for (const c of cases) {
    if (opts.stopped?.()) break
    let row: CheckRow
    try {
      const r = await read(c)
      row = { id: c.id, text: c.text, ok: matches(c.expect, r.reading), served: r.served, ms: r.ms, expect: c.expect, got: r.reading }
    } catch (e) {
      const why = e instanceof Error ? e.message : String(e)
      row = { id: c.id, text: c.text, ok: false, served: 'error: ' + why.slice(0, 80), ms: 0, expect: c.expect, got: { lifts: [], classes: [] } }
    }
    rows.push(row)
    opts.onRow?.(row, rows.length)
  }
  return rows
}

export function summarise(rows: CheckRow[], path: CheckPath): CheckSummary {
  const read = rows.filter((r) => !r.served.startsWith('error'))
  const times = read.map((r) => r.ms).sort((a, b) => a - b)
  return {
    passed: rows.filter((r) => r.ok).length,
    total: rows.length,
    medianMs: times.length ? times[Math.floor(times.length / 2)] : null,
    onPath: rows.filter((r) => r.served === (path === 'device' ? 'on-device' : 'cloud')).length,
    errors: rows.length - read.length,
  }
}

const show = (r: Reading) =>
  [
    ...r.lifts.map((l) => `${l.lift} ${l.sets}x${l.reps ?? (l.seconds != null ? `${l.seconds}s` : '?')}${l.kg === null ? '' : ` @${l.kg}`}`),
    ...r.classes.map((c) => `${c.name} ${c.minutes} min`),
  ].join('; ') || 'nothing'

/** Plain text to paste into field notes: the result, then each miss with what was wanted and what came back. */
export function report(rows: CheckRow[], path: CheckPath, source: string, device: string, when: Date): string {
  const s = summarise(rows, path)
  const lines = [
    `Reader check, ${when.toISOString().slice(0, 16).replace('T', ' ')}, ${device}`,
    `${source}, ${path === 'device' ? 'on this device only' : 'in the cloud only'}`,
    `${s.passed} of ${s.total} read exactly as saved; median ${s.medianMs ?? '-'} ms; ${s.onPath} answered ${path === 'device' ? 'on the device' : 'in the cloud'}; ${s.errors} not read`,
  ]
  for (const r of rows.filter((x) => !x.ok)) lines.push('', `"${r.text}" (${r.served}, ${r.ms} ms)`, `  wanted: ${show(r.expect)}`, `  got:    ${show(r.got)}`)
  return lines.join('\n')
}

/** What the app's reader produced, in the test set's shape. */
export function readingFromRead(read: Read[]): Reading {
  return readingOf({
    stations: read.flatMap((r) => (r.kind === 'lift' ? [r.station] : [])),
    classes: read.flatMap((r) => (r.kind === 'class' ? [r.block] : [])),
  })
}
