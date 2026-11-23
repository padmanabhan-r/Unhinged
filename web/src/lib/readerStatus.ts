import { useEffect, useSyncExternalStore } from 'react'
import { deviceStatus, type DeviceStatus } from './ai'
import { firebaseConfigured } from './firebase'

// Where the reading can happen right now, and what still works. Shown on the Log screen, so the person
// always knows why a line was or was not read, and never has to guess whether the app is broken.

/** What went wrong the last time the cloud was asked, if anything. */
export type CloudProblem = 'quota' | 'app-check' | 'network' | null

let device: DeviceStatus | null = null
let cloudProblem: CloudProblem = null
let cloudProblemAt = 0
const listeners = new Set<() => void>()
const emit = () => listeners.forEach((f) => f())

/** What a failed cloud call says about the cloud. */
export function cloudProblemOf(error: unknown): CloudProblem {
  const text = String(error)
  return /quota|\b429\b|resource.?exhausted|rate.?limit|too many requests/i.test(text) ? 'quota' : /app.?check|401|unauthenticated/i.test(text) ? 'app-check' : /fetch|network|offline|failed to/i.test(text) ? 'network' : null
}

/** Records what a failed cloud call says about the cloud. A success clears it. */
export function noteCloudResult(error: unknown | null): void {
  if (error === null) {
    if (cloudProblem) {
      cloudProblem = null
      emit()
    }
    return
  }
  cloudProblem = cloudProblemOf(error)
  cloudProblemAt = Date.now()
  emit()
}

/** Re-reads the device model's state; call after a download starts or ends. */
export function refreshDevice(): void {
  void deviceStatus().then((s) => {
    if (s !== device) {
      device = s
      emit()
    }
  })
}

export type ReaderState =
  | 'device' // the device model reads; the cloud is there as a fallback
  | 'downloading' // the device model is downloading; the cloud reads meanwhile
  | 'cloud' // no device model here; the cloud reads
  | 'offline-device' // offline; the device model reads
  | 'offline-rules' // offline and no device model: only clean shorthand is read
  | 'quota-device' // the free cloud allowance is used up; the device model reads
  | 'quota-rules' // allowance used up and no device model
  | 'blocked' // the cloud refuses this app (App Check)
  | 'rules' // no Firebase in this build: rules only

export interface ReaderStatus {
  state: ReaderState
  device: DeviceStatus | null
  online: boolean
}

/** Works out the state from the device model, the connection and the last cloud answer. Pure, for testing. */
export function readerState(device: DeviceStatus | null, online: boolean, problem: CloudProblem, configured = true): ReaderState {
  if (!configured) return 'rules'
  const onDevice = device === 'available'
  if (!online) return onDevice ? 'offline-device' : 'offline-rules'
  if (problem === 'quota') return onDevice ? 'quota-device' : 'quota-rules'
  if (problem === 'app-check' && !onDevice) return 'blocked'
  if (onDevice) return 'device'
  if (device === 'downloading') return 'downloading'
  return 'cloud'
}

/** A short line for the Log screen: where reading happens now, and what still works. */
export const STATE_TEXT: Record<ReaderState, string> = {
  device: 'Read on this device',
  downloading: 'Device model downloading; the cloud reads meanwhile',
  cloud: 'No model on this device; messy lines are read in the cloud',
  'offline-device': 'Offline: read on this device',
  'offline-rules': 'Offline: clean shorthand only; the rest waits for a signal',
  'quota-device': 'Cloud allowance used up for today: read on this device',
  'quota-rules': 'Cloud allowance used up for today: clean shorthand only',
  blocked: 'The cloud did not accept this app; clean shorthand only',
  rules: 'Read on this device',
}

const subscribe = (f: () => void) => {
  listeners.add(f)
  window.addEventListener('online', f)
  window.addEventListener('offline', f)
  return () => {
    listeners.delete(f)
    window.removeEventListener('online', f)
    window.removeEventListener('offline', f)
  }
}

let snapshot: ReaderStatus = { state: 'rules', device: null, online: true }

function current(): ReaderStatus {
  // A quota or network problem is forgotten after ten minutes, so the cloud is tried again.
  if (cloudProblem && Date.now() - cloudProblemAt > 10 * 60_000) cloudProblem = null
  const online = navigator.onLine
  const state = readerState(device, online, cloudProblem, firebaseConfigured)
  if (state !== snapshot.state || device !== snapshot.device || online !== snapshot.online) snapshot = { state, device, online }
  return snapshot
}

/** The reader's state, kept current as the connection and the device model change. */
export function useReaderStatus(): ReaderStatus {
  useEffect(() => {
    if (device === null) refreshDevice()
    const t = setInterval(() => (device === 'downloading' ? refreshDevice() : undefined), 5000)
    return () => clearInterval(t)
  }, [])
  return useSyncExternalStore(subscribe, current)
}
