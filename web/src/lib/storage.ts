import { findClass } from './classes'
import { findLift, type Group, type Line } from './lifts'
import type { BodyNote, Plan, Report, Session, Station, Suggestion } from './model'
import { sessionLine } from './parse'

/**
 * A set of records that screens read and write without knowing where they live.
 * The local implementation below keeps them in the browser; a synced one can replace it.
 */
export interface Collection<T extends { id: string }> {
  /** The records as last known. The same array is returned until something changes. */
  current(): T[]
  /** Adds a record, or replaces the one with the same id. */
  put(item: T): Promise<void>
  remove(id: string): Promise<void>
  /**
   * Writes records exactly as given, all at once: for records arriving from the person's account, which keep
   * the time they were changed on the other device.
   */
  apply(put: T[], remove: string[]): void
  /** Calls `fn` after every change. Returns a function that stops it. */
  subscribe(fn: () => void): () => void
}

/** Records that may be synced to the user's account. */
export interface Storage {
  sessions: Collection<Session>
  plans: Collection<Plan>
  suggestions: Collection<Suggestion>
  /** Flags on model answers, kept so they can be reviewed. */
  reports: Collection<Report>
}

/** Records that stay on this device, whatever else is synced. */
export interface PrivateStorage {
  bodyNotes: Collection<BodyNote>
}

/** The part of `localStorage` this module needs, so tests can pass a plain object. */
export interface KeyValue {
  getItem(key: string): string | null
  setItem(key: string, value: string): void
}

function localCollection<T extends { id: string }>(
  kv: KeyValue,
  key: string,
  tidy: (raw: T) => T = (x) => x,
  /** Stamp each write with the time it was made, so a sync can tell which change came later. */
  stamp = false,
): Collection<T> {
  let items: T[] = []
  try {
    const raw = kv.getItem(key)
    if (raw) items = (JSON.parse(raw) as T[]).map(tidy)
  } catch {
    items = []
  }
  const listeners = new Set<() => void>()
  const commit = (next: T[]) => {
    items = next
    kv.setItem(key, JSON.stringify(items))
    for (const fn of listeners) fn()
  }
  return {
    current: () => items,
    async put(given) {
      const item = stamp ? { ...given, changedAt: new Date().toISOString() } : given
      const i = items.findIndex((x) => x.id === item.id)
      commit(i === -1 ? [...items, item] : items.map((x, n) => (n === i ? item : x)))
    },
    async remove(id) {
      if (items.some((x) => x.id === id)) commit(items.filter((x) => x.id !== id))
    },
    apply(put, remove) {
      if (!put.length && !remove.length) return
      const byId = new Map(put.map((r) => [r.id, tidy(r)]))
      const gone = new Set(remove)
      const kept = items.filter((x) => !gone.has(x.id)).map((x) => byId.get(x.id) ?? x)
      const added = [...byId.values()].filter((r) => !items.some((x) => x.id === r.id))
      commit([...kept, ...added])
    },
    subscribe(fn) {
      listeners.add(fn)
      return () => listeners.delete(fn)
    },
  }
}

const GROUPS = ['push', 'pull', 'legs', 'core']
const LINES = ['strength', 'cardio', 'sport', 'mobility']

/**
 * Brings a session saved by an earlier build up to date. The first builds had four lines named after
 * parts of the body; a lift's old line is now its group, and every line is one of the four kinds of activity.
 */
function tidySession(s: Session): Session {
  const stations = s.stations.map((raw) => {
    const st = raw as Station & { line?: string }
    const { line: oldLine, ...rest } = st
    const group = (rest.group ?? (GROUPS.includes(oldLine ?? '') ? oldLine : findLift(st.name).info.group) ?? null) as Group | null
    return { ...rest, group, reps: st.reps ?? null, seconds: st.seconds ?? null, guess: (st.guess ?? []).filter((g) => g === 'kg') }
  })
  const classes = (s.classes ?? []).map((c) => (LINES.includes(c.line) ? c : { ...c, line: findClass(c.name).info.line }))
  const line = (LINES.includes(s.line) ? s.line : sessionLine(stations, classes)) as Line
  return { ...s, line, stations, classes, readBy: s.readBy ?? 'rules' }
}

export function localStorageFor(kv: KeyValue): Storage {
  return {
    sessions: localCollection<Session>(kv, 'unhinged.sessions.v1', tidySession, true),
    plans: localCollection<Plan>(kv, 'unhinged.plans.v1', undefined, true),
    suggestions: localCollection<Suggestion>(kv, 'unhinged.suggestions.v1', undefined, true),
    reports: localCollection<Report>(kv, 'unhinged.reports.v1'),
  }
}

export function privateStorageFor(kv: KeyValue): PrivateStorage {
  return { bodyNotes: localCollection<BodyNote>(kv, 'unhinged.private.bodynotes.v1') }
}
