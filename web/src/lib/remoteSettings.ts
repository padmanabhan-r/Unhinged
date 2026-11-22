import { activate, ensureInitialized, fetchAndActivate, getRemoteConfig, getValue, isSupported, onConfigUpdate, type RemoteConfig } from 'firebase/remote-config'
import { firebaseApp } from './firebase'
import { applySettings, DEFAULTS, KEYS, toRaw } from './settings'

// Firebase Remote Config: the model name, the instructions and where each feature runs first can be changed in
// the Firebase console and reach the app without a new build. The built-in values are the defaults, so the
// app behaves the same with no connection, with no Firebase, and before the first fetch answers.

let rc: RemoteConfig | null | undefined

function takeFrom(remote: RemoteConfig): void {
  const raw = Object.fromEntries(Object.values(KEYS).map((k) => [k, getValue(remote, k).asString()]))
  const fromRemote = Object.values(KEYS).some((k) => getValue(remote, k).getSource() === 'remote')
  applySettings(raw, fromRemote, remote.fetchTimeMillis > 0 ? remote.fetchTimeMillis : null)
}

/**
 * Starts Remote Config: uses what the last visit fetched, fetches again (at most once an hour), and listens
 * for a change published while the app is open. Does nothing without Firebase. A failure leaves the
 * built-in values in place.
 */
export function startSettings(): void {
  const app = firebaseApp()
  if (!app || rc !== undefined) return
  rc = null
  void isSupported()
    .then((ok) => {
      if (!ok) return
      const remote = getRemoteConfig(app)
      rc = remote
      remote.settings.minimumFetchIntervalMillis = import.meta.env.DEV ? 0 : 60 * 60 * 1000
      remote.settings.fetchTimeoutMillis = 10_000
      remote.defaultConfig = toRaw(DEFAULTS)
      const refresh = () => takeFrom(remote)
      void ensureInitialized(remote)
        .then(refresh)
        .then(() => fetchAndActivate(remote))
        .then(refresh)
        .catch(() => undefined)
      onConfigUpdate(remote, {
        next: () => void activate(remote).then(refresh).catch(() => undefined),
        error: () => undefined,
        complete: () => undefined,
      })
    })
    .catch(() => undefined)
}
