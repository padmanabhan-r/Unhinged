import { useSyncExternalStore } from 'react'
import { afterSending, backupOn, changes, forgetSent, loadSent, ownSessions, ownSuggestions, planForCloud, reportForCloud, saveSent, sessionForCloud, setBackupOn, suggestionForCloud, type Kind, type KV } from './backup'
import { firebaseConfigured } from './firebase'
import type { Report } from './model'
import type { Storage } from './storage'

// Keeps the cloud copy in step with the log on the device, when the person has turned it on. The device is
// always the source: this only ever copies outwards. The Firebase code is loaded on first use.

export type BackupState = 'unavailable' | 'off' | 'copying' | 'copied' | 'waiting' | 'erasing' | 'error'

export interface BackupInfo {
  state: BackupState
  /** How many sessions the copy holds, once known. */
  sessions: number | null
}

let info: BackupInfo = { state: firebaseConfigured ? 'off' : 'unavailable', sessions: null }
const listeners = new Set<() => void>()
const set = (next: Partial<BackupInfo>) => {
  info = { ...info, ...next }
  listeners.forEach((f) => f())
}

const cloud = () => import('./cloud')

let stop: (() => void) | undefined

function copyNow(storage: Storage, kv: KV): void {
  if (!backupOn(kv) || !firebaseConfigured) return
  const sent = loadSent(kv)
  const now: Record<Kind, Array<{ id: string }>> = {
    sessions: ownSessions(storage.sessions.current()).map(sessionForCloud),
    suggestions: ownSuggestions(storage.suggestions.current()).map(suggestionForCloud),
    plans: storage.plans.current().map(planForCloud),
  }
  const todo = (['sessions', 'suggestions', 'plans'] as Kind[]).map((kind) => ({ kind, change: changes(sent[kind], now[kind]) })).filter((t) => t.change.put.length || t.change.remove.length)
  const count = now.sessions.length
  if (!todo.length) return set({ state: navigator.onLine ? 'copied' : 'waiting', sessions: count })
  set({ state: navigator.onLine ? 'copying' : 'waiting', sessions: count })
  void cloud()
    .then(async (c) => {
      for (const t of todo) {
        await c.push(t.kind, t.change)
        sent[t.kind] = afterSending(sent[t.kind], t.change)
      }
      // Firestore now holds the change in its own cache on the device, so it will be sent even after a restart.
      saveSent(kv, sent)
      await c.settled()
      if (backupOn(kv)) set({ state: 'copied' })
    })
    .catch(() => set({ state: navigator.onLine ? 'error' : 'waiting' }))
}

/** Starts keeping the cloud copy in step, if it is turned on. Safe to call more than once. */
export function startBackup(storage: Storage, kv: KV): void {
  if (!firebaseConfigured) return
  stop?.()
  if (!backupOn(kv)) return set({ state: 'off' })
  const run = () => copyNow(storage, kv)
  const offs = [storage.sessions.subscribe(run), storage.suggestions.subscribe(run), storage.plans.subscribe(run)]
  window.addEventListener('online', run)
  stop = () => {
    offs.forEach((off) => off())
    window.removeEventListener('online', run)
  }
  run()
}

/** Turns the cloud copy on and makes the first copy. */
export function turnBackupOn(storage: Storage, kv: KV): void {
  setBackupOn(kv, true)
  startBackup(storage, kv)
}

/** Turns the cloud copy off and erases it, along with the anonymous id. The log on the device is untouched. */
export async function turnBackupOffAndErase(kv: KV): Promise<void> {
  stop?.()
  stop = undefined
  set({ state: 'erasing' })
  try {
    await (await cloud()).erase()
    setBackupOn(kv, false)
    forgetSent(kv)
    set({ state: 'off', sessions: null })
  } catch {
    // Not erased (no connection): the copy stays on, so it can be tried again.
    set({ state: 'error' })
  }
}

/**
 * Sends a flag on something a model wrote to us, so it can be looked at. It is also kept on the device. The
 * person pressed Report, so this is sent whether or not the cloud copy is on; offline it waits in the queue.
 */
export function sendReport(report: Report): void {
  if (!firebaseConfigured) return
  void cloud()
    .then((c) => c.sendReport(reportForCloud(report)))
    .catch(() => undefined)
}

const subscribe = (f: () => void) => {
  listeners.add(f)
  return () => void listeners.delete(f)
}

/** The state of the cloud copy, for the screen that shows where things are kept. */
export function useBackup(): BackupInfo {
  return useSyncExternalStore(subscribe, () => info)
}
