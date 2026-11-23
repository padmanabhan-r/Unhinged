import { fingerprint } from './backup'

// Keeping the log on this device and the log in the person's account in step, both ways. Each device keeps
// the fingerprint of every record as it last saw both sides agree (the base). Comparing each side with that
// tells which side changed, so a record deleted on one device is deleted on the other, and a record changed
// on both is settled by the later change. There is no Firebase in this file.

/** A record that can be synced: an id, and the time it was last changed (or made, for older records). */
export interface Syncable {
  id: string
  at?: string
  changedAt?: string
}

export interface Sides<T> {
  put: T[]
  remove: string[]
}

export interface Merge<T> {
  /** What to write on this device. */
  here: Sides<T>
  /** What to send to the account. */
  there: Sides<T>
  /** The fingerprints both sides hold once those are done. */
  base: Record<string, string>
}

const when = (r: Syncable) => r.changedAt ?? r.at ?? ''

/**
 * Works out what each side needs so both hold the same records. `toCloud` turns a record on the device into
 * the form kept in the account (fingerprints compare those forms); records from the account are kept as they come.
 */
export function merge<T extends Syncable>(
  local: T[],
  remote: T[],
  base: Record<string, string>,
  toCloud: (record: T) => T = (r) => r,
): Merge<T> {
  const here: Sides<T> = { put: [], remove: [] }
  const there: Sides<T> = { put: [], remove: [] }
  const next: Record<string, string> = {}
  const mine = new Map(local.map((r) => [r.id, toCloud(r)]))
  const theirs = new Map(remote.map((r) => [r.id, r]))

  for (const id of new Set([...mine.keys(), ...theirs.keys()])) {
    const l = mine.get(id)
    const r = theirs.get(id)
    const was = base[id]
    if (l && r) {
      const fl = fingerprint(l)
      const fr = fingerprint(r)
      if (fl === fr) next[id] = fl
      else if (was === fl || (was !== fr && when(r) > when(l))) {
        // Changed only in the account, or changed on both and the account's change is the later one.
        here.put.push(r)
        next[id] = fr
      } else {
        there.put.push(l)
        next[id] = fl
      }
    } else if (l) {
      // Gone from the account after both had it: it was deleted on another device.
      if (was !== undefined) here.remove.push(id)
      else {
        there.put.push(l)
        next[id] = fingerprint(l)
      }
    } else if (r) {
      // Gone from here after both had it: it was deleted on this device.
      if (was !== undefined) there.remove.push(id)
      else {
        here.put.push(r)
        next[id] = fingerprint(r)
      }
    }
  }
  return { here, there, base: next }
}
