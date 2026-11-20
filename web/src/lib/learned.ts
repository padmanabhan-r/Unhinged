import type { Learned } from './classes'
import type { Line } from './lifts'
import type { KeyValue } from './storage'

const KEY = 'unhinged.learned.v1'

/** The lines the user has chosen for activities the app did not know. Asked once, then remembered. */
export function loadLearned(kv: KeyValue): Learned {
  try {
    return JSON.parse(kv.getItem(KEY) ?? '{}') as Learned
  } catch {
    return {}
  }
}

/** Remembers which line an activity rides on. Returns the updated record. */
export function learn(kv: KeyValue, learned: Learned, name: string, line: Line): Learned {
  const next = { ...learned, [name.trim().toLowerCase().replace(/\s+/g, ' ')]: line }
  kv.setItem(KEY, JSON.stringify(next))
  return next
}
