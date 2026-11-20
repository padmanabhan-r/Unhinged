import { useSyncExternalStore } from 'react'
import type { Collection } from './storage'

/** The records of a collection, re-rendering the component whenever they change. */
export function useCollection<T extends { id: string }>(c: Collection<T>): T[] {
  return useSyncExternalStore(c.subscribe, c.current)
}
