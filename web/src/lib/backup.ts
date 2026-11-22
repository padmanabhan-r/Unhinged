import type { Plan, Report, Session, Suggestion } from './model'
import { scrubForCloud, splitNote } from './notes'

// The cloud copy. The log lives on the device; a person can also keep a copy in their own private space in
// Firestore, under an anonymous id, so it is not lost with the browser or the phone. It is off until they
// turn it on. This file is the part with no Firebase in it: what a record looks like when it is copied, and
// working out what has changed since the last copy. Notes about the body are never copied: they are not in
// these records, and anything that looks like one is removed here again before a record leaves.

export interface KV {
  getItem(key: string): string | null
  setItem(key: string, value: string): void
  removeItem?(key: string): void
}

const ON = 'unhinged.backup.v1'
const SENT = 'unhinged.backup.sent.v1'

/** Whether the person has turned the cloud copy on. Off unless they did. */
export const backupOn = (kv: KV) => kv.getItem(ON) === 'on'
export const setBackupOn = (kv: KV, on: boolean) => kv.setItem(ON, on ? 'on' : 'off')

/** Removes anything that Firestore does not store (undefined) by going through JSON. */
const plain = <T>(x: T): T => JSON.parse(JSON.stringify(x)) as T

/**
 * A session as it is copied to the cloud: the words about the workout only. Newer sessions hold nothing
 * about the body; this also cleans ones saved before that, and the fragments each station was read from.
 */
export function sessionForCloud(s: Session): Session {
  return plain({
    ...s,
    words: scrubForCloud(s.words),
    stations: s.stations.map((st) => ({ ...st, source: splitNote(st.source).workout })),
    classes: s.classes.map((c) => ({ ...c, source: splitNote(c.source).workout })),
  })
}

export const suggestionForCloud = (s: Suggestion): Suggestion => plain(s)
export const planForCloud = (p: Plan): Plan => plain(p)

/** A report as it is sent: what the model was given goes through the same cleaning once more. */
export const reportForCloud = (r: Report): Report => plain({ ...r, input: scrubForCloud(r.input) })

/** Sample data is not the person's own and is never copied. */
export const ownSessions = (all: Session[]) => all.filter((s) => !s.sample)
export const ownSuggestions = (all: Suggestion[]) => all.filter((s) => s.servedBy !== 'sample')

/** A short fingerprint of a record, to tell whether it changed since it was last copied. */
export function fingerprint(record: unknown): string {
  const text = JSON.stringify(record)
  let h = 5381
  for (let i = 0; i < text.length; i++) h = ((h << 5) + h + text.charCodeAt(i)) | 0
  return `${text.length}.${(h >>> 0).toString(36)}`
}

export interface Change<T> {
  /** Records that are new, or different from what was last copied. */
  put: T[]
  /** Ids that were copied before and are gone now. */
  remove: string[]
}

/** What has to be sent so the cloud copy matches `now`, given the fingerprints of what was sent before. */
export function changes<T extends { id: string }>(sent: Record<string, string>, now: T[]): Change<T> {
  const ids = new Set(now.map((r) => r.id))
  return {
    put: now.filter((r) => sent[r.id] !== fingerprint(r)),
    remove: Object.keys(sent).filter((id) => !ids.has(id)),
  }
}

/** The fingerprints after a change has been handed to Firestore. */
export function afterSending<T extends { id: string }>(sent: Record<string, string>, change: Change<T>): Record<string, string> {
  const next = { ...sent }
  for (const r of change.put) next[r.id] = fingerprint(r)
  for (const id of change.remove) delete next[id]
  return next
}

export type Kind = 'sessions' | 'suggestions' | 'plans'

/** The fingerprints of what has been copied so far, per kind of record. */
export function loadSent(kv: KV): Record<Kind, Record<string, string>> {
  try {
    const raw = JSON.parse(kv.getItem(SENT) ?? '{}') as Partial<Record<Kind, Record<string, string>>>
    return { sessions: raw.sessions ?? {}, suggestions: raw.suggestions ?? {}, plans: raw.plans ?? {} }
  } catch {
    return { sessions: {}, suggestions: {}, plans: {} }
  }
}

export function saveSent(kv: KV, sent: Record<Kind, Record<string, string>>): void {
  try {
    kv.setItem(SENT, JSON.stringify(sent))
  } catch {
    // Storage full or blocked: everything is copied again next time, which is harmless.
  }
}

export const forgetSent = (kv: KV) => kv.setItem(SENT, '{}')
