import { useSyncExternalStore } from 'react'

// Whether each answer says where it was made: "Read on this device", "Written in the cloud". People using the app
// do not need it, so it is off; the switch is in Settings, under Developer details, for demos and testing. What
// matters to a person is said whatever this is: notes about the body stay on the device, speaking sends a
// recording to the cloud, and a line that cannot be read says why.

const KEY = 'unhinged.showWhere.v1'
const listeners = new Set<() => void>()

function read(): boolean {
  try {
    return localStorage.getItem(KEY) === '1'
  } catch {
    return false
  }
}

export function setShowWhere(on: boolean): void {
  try {
    if (on) localStorage.setItem(KEY, '1')
    else localStorage.removeItem(KEY)
  } catch {
    // Blocked storage: the switch lasts for this page only.
  }
  for (const f of listeners) f()
}

export function useShowWhere(): boolean {
  return useSyncExternalStore(
    (f) => {
      listeners.add(f)
      return () => listeners.delete(f)
    },
    read,
    () => false,
  )
}
