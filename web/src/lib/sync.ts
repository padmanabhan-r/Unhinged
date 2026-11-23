import { useSyncExternalStore } from 'react'
import { afterSending, backupOn, changes, forgetSent, loadSent, ownSessions, ownSuggestions, planForCloud, reportForCloud, saveSent, sessionForCloud, setBackupOn, suggestionForCloud, type Kind, type KV } from './backup'
import { firebaseConfigured } from './firebase'
import { merge } from './merge'
import type { Report, Session } from './model'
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

/* ------------------------------------------------------ the account, both ways */

// Signing in with Google is offered, never required. Once signed in, the log on this device and the log in the
// account are kept in step both ways (merge.ts), so what is logged on the phone shows on the web and back.
// Notes about the body are never part of it.

const ACCOUNT = 'unhinged.account.v1'
const BASE = 'unhinged.sync.base.v1'

export type SyncState = 'syncing' | 'synced' | 'waiting' | 'error'

export interface AccountInfo {
  state: 'unavailable' | 'out' | 'signing-in' | 'in' | 'deleting'
  name: string
  email: string
  sync: SyncState
  /** When both sides last matched. */
  syncedAt: number | null
  /** How many of the person's own sessions there are. */
  sessions: number
  /** A message to show under the button, after something failed. */
  error: string | null
}

let account: AccountInfo = { state: firebaseConfigured ? 'out' : 'unavailable', name: '', email: '', sync: 'waiting', syncedAt: null, sessions: 0, error: null }
const accountListeners = new Set<() => void>()
const setAccount = (next: Partial<AccountInfo>) => {
  account = { ...account, ...next }
  accountListeners.forEach((f) => f())
}

type Base = Record<Kind, Record<string, string>>
function loadBase(kv: KV): Base {
  try {
    const raw = JSON.parse(kv.getItem(BASE) ?? '{}') as Partial<Base>
    return { sessions: raw.sessions ?? {}, suggestions: raw.suggestions ?? {}, plans: raw.plans ?? {} }
  } catch {
    return { sessions: {}, suggestions: {}, plans: {} }
  }
}
const saveBase = (kv: KV, base: Base) => {
  try {
    kv.setItem(BASE, JSON.stringify(base))
  } catch {
    // Full or blocked: the next sync starts from no base, which keeps every record on both sides.
  }
}

let syncStop: (() => void) | undefined

/** An account that suddenly holds nothing after this device synced several records with it. */
export const wiped = (remoteCount: number, syncedCount: number) => remoteCount === 0 && syncedCount >= 3

/** Keeps this device and the account in step until stopped. */
function startSync(storage: Storage, kv: KV): void {
  syncStop?.()
  const base = loadBase(kv)
  const remote: Partial<Record<Kind, Array<{ id: string }>>> = {}
  const kinds: Kind[] = ['sessions', 'suggestions', 'plans']
  const own = {
    sessions: () => ownSessions(storage.sessions.current()),
    suggestions: () => ownSuggestions(storage.suggestions.current()),
    plans: () => storage.plans.current(),
  }
  const toCloud = { sessions: sessionForCloud, suggestions: suggestionForCloud, plans: planForCloud }
  let applying = false
  let stopped = false
  const timers: Partial<Record<Kind, ReturnType<typeof setTimeout>>> = {}
  const offs: Array<() => void> = []

  const status = (sending: boolean) => {
    const count = own.sessions().length
    if (!navigator.onLine) return setAccount({ sync: 'waiting', sessions: count })
    if (!sending) return setAccount({ sync: kinds.every((k) => remote[k]) ? 'synced' : 'syncing', syncedAt: kinds.every((k) => remote[k]) ? Date.now() : account.syncedAt, sessions: count })
    setAccount({ sync: 'syncing', sessions: count })
    void cloud()
      .then((c) => c.settled())
      .then(() => !stopped && setAccount({ sync: 'synced', syncedAt: Date.now() }))
      .catch(() => !stopped && setAccount({ sync: 'error' }))
  }

  const run = (kind: Kind) => {
    const there = remote[kind]
    if (!there || stopped) return
    // The account emptied while this device still held records it had synced: it was deleted or wiped on
    // another device. Keep this device's log, stop syncing and sign out, rather than deleting everything here.
    if (wiped(there.length, Object.keys(base[kind]).length)) {
      stopped = true
      syncStop?.()
      saveAccount(kv, null)
      kv.removeItem?.(BASE)
      setAccount({ state: 'out', name: '', email: '', syncedAt: null, error: 'Your account was deleted or emptied on another device. Your log is still here.' })
      void cloud().then((c) => c.signOutAccount()).catch(() => undefined)
      return
    }
    const collection = storage[kind] as unknown as Storage['sessions']
    const m = merge(own[kind]() as Session[], there as Session[], base[kind], toCloud[kind] as (r: Session) => Session)
    base[kind] = m.base
    saveBase(kv, base)
    if (m.here.put.length || m.here.remove.length) {
      applying = true
      collection.apply(m.here.put, m.here.remove)
      applying = false
    }
    const sending = m.there.put.length > 0 || m.there.remove.length > 0
    if (sending) {
      // Assume the account holds what was just sent, until its own update arrives, so a change made in between
      // is not mistaken for a deletion on another device.
      const gone = new Set(m.there.remove)
      const sent = new Map(m.there.put.map((r) => [r.id, r]))
      remote[kind] = [...there.filter((r) => !gone.has(r.id) && !sent.has(r.id)), ...sent.values()]
      void cloud().then((c) => c.push(kind, m.there))
    }
    status(sending)
  }

  setAccount({ sync: navigator.onLine ? 'syncing' : 'waiting', sessions: own.sessions().length })
  for (const kind of kinds) {
    offs.push(
      storage[kind].subscribe(() => {
        if (applying) return
        clearTimeout(timers[kind])
        timers[kind] = setTimeout(() => run(kind), 600)
      }),
    )
    void cloud()
      .then((c) =>
        c.listen(
          kind,
          (records, fromCache) => {
            // Only what the cloud has confirmed: a cache that was never filled must not read as deletions.
            if (fromCache) return
            remote[kind] = records as Array<{ id: string }>
            run(kind)
          },
          () => setAccount({ sync: 'error' }),
        ),
      )
      .then((off) => (stopped ? off() : offs.push(off)))
      .catch(() => setAccount({ sync: navigator.onLine ? 'error' : 'waiting' }))
  }
  const online = () => status(false)
  window.addEventListener('online', online)
  window.addEventListener('offline', online)
  syncStop = () => {
    stopped = true
    kinds.forEach((k) => clearTimeout(timers[k]))
    offs.forEach((off) => off())
    window.removeEventListener('online', online)
    window.removeEventListener('offline', online)
    syncStop = undefined
  }
}

const saveAccount = (kv: KV, a: { name: string; email: string } | null) => {
  if (a) kv.setItem(ACCOUNT, JSON.stringify({ name: a.name, email: a.email }))
  else kv.removeItem?.(ACCOUNT)
}

/**
 * At start: someone signed in on this device carries on syncing; anyone else with the old cloud copy on keeps
 * that. Nobody else loads Firebase Auth at all.
 */
export function startCloud(storage: Storage, kv: KV): void {
  if (!firebaseConfigured) return
  let saved: { name: string; email: string } | null = null
  try {
    saved = JSON.parse(kv.getItem(ACCOUNT) ?? 'null') as { name: string; email: string } | null
  } catch {
    saved = null
  }
  if (!saved) return startBackup(storage, kv)
  setAccount({ state: 'in', name: saved.name, email: saved.email })
  startSync(storage, kv)
  // Signed out somewhere else, or the sign-in ran out: show the signed-out state.
  void cloud()
    .then((c) => c.currentAccount())
    .then((a) => {
      if (a) {
        saveAccount(kv, a)
        setAccount({ name: a.name, email: a.email })
      } else {
        syncStop?.()
        saveAccount(kv, null)
        kv.removeItem?.(BASE)
        setAccount({ state: 'out', name: '', email: '' })
      }
    })
    .catch(() => undefined)
}

/** Signs in with Google and starts keeping this device and the account in step. */
export async function signIn(storage: Storage, kv: KV): Promise<void> {
  setAccount({ state: 'signing-in', error: null })
  try {
    const a = await (await cloud()).signInWithGoogle()
    if (!a) return setAccount({ state: 'out' })
    stop?.()
    stop = undefined
    setBackupOn(kv, false)
    forgetSent(kv)
    kv.removeItem?.(BASE)
    saveAccount(kv, a)
    setAccount({ state: 'in', name: a.name, email: a.email, error: null })
    startSync(storage, kv)
  } catch {
    setAccount({ state: 'out', error: 'Could not sign in. Check the connection and try again.' })
  }
}

/** Stops syncing and signs out. The log on this device stays. */
export async function signOutNow(kv: KV): Promise<void> {
  syncStop?.()
  saveAccount(kv, null)
  kv.removeItem?.(BASE)
  setAccount({ state: 'out', name: '', email: '', syncedAt: null, error: null })
  await (await cloud()).signOutAccount().catch(() => undefined)
}

/** Deletes the account and everything in it. The log on this device stays. */
export async function deleteAccountNow(storage: Storage, kv: KV): Promise<boolean> {
  syncStop?.()
  setAccount({ state: 'deleting', error: null })
  try {
    await (await cloud()).deleteAccount()
    saveAccount(kv, null)
    kv.removeItem?.(BASE)
    setAccount({ state: 'out', name: '', email: '', syncedAt: null })
    return true
  } catch {
    setAccount({ state: 'in', error: 'Could not delete the account. Check the connection and try again.' })
    startSync(storage, kv)
    return false
  }
}

const subscribeAccount = (f: () => void) => {
  accountListeners.add(f)
  return () => void accountListeners.delete(f)
}

/** The account and how the sync is going, for Settings and the tour. */
export function useAccount(): AccountInfo {
  return useSyncExternalStore(subscribeAccount, () => account)
}

/** The account as it is now, outside React. */
export const accountNow = (): AccountInfo => account
