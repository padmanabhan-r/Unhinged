// Keeps the hosted app inside the Gemini API free tier, which the whole project shares: 500 requests a day and 15 a
// minute for gemini-3.5-flash-lite (read from Google AI Studio for unhinged-log, 21 Nov 2026). Two guards, both on
// the device: a line already read is never sent again, and each device gets a daily share of cloud calls. Answers
// from the on-device model cost nothing and are not counted.

export interface KV {
  getItem(key: string): string | null
  setItem(key: string, value: string): void
}

/** Cloud calls one device may make in a day: a heavy day of logging is about twenty. Remote Config can change it. */
export const CLOUD_CALLS_PER_DAY = 40
const BUDGET_KEY = 'unhinged.cloudBudget.v1'
const CACHE_KEY = 'unhinged.readCache.v1'
/** Readings kept for reuse, newest first. */
export const CACHE_SIZE = 300

const dayOf = (now: Date) => `${now.getFullYear()}-${now.getMonth() + 1}-${now.getDate()}`

function load<T>(kv: KV, key: string, fallback: T): T {
  try {
    const raw = kv.getItem(key)
    return raw ? (JSON.parse(raw) as T) : fallback
  } catch {
    return fallback
  }
}

function save(kv: KV, key: string, value: unknown): void {
  try {
    kv.setItem(key, JSON.stringify(value))
  } catch {
    // Storage full or blocked: the guard then only lasts for this page.
  }
}

/** Cloud calls left today on this device. */
export function cloudCallsLeft(kv: KV, now = new Date(), perDay = CLOUD_CALLS_PER_DAY): number {
  const b = load(kv, BUDGET_KEY, { day: '', used: 0 })
  return b.day === dayOf(now) ? Math.max(0, perDay - b.used) : perDay
}

/** Counts one cloud call against today's share. */
export function spendCloudCall(kv: KV, now = new Date()): void {
  const day = dayOf(now)
  const b = load(kv, BUDGET_KEY, { day, used: 0 })
  save(kv, BUDGET_KEY, { day, used: (b.day === day ? b.used : 0) + 1 })
}

/** The error used when this device's share is spent; it reads as a quota problem everywhere else. */
export class DailyShareUsed extends Error {
  constructor() {
    super("This device's daily share of the free cloud allowance (quota) is used up")
  }
}

/** The same line, however it was spaced or capitalised, is one reading. */
export const cacheKey = (text: string) => text.trim().toLowerCase().replace(/\s+/g, ' ')

export interface CachedReading {
  json: unknown
  served: 'on-device' | 'cloud'
}

type Cache = Array<[string, CachedReading]>

export function cachedReading(kv: KV, text: string): CachedReading | null {
  const k = cacheKey(text)
  return load<Cache>(kv, CACHE_KEY, []).find(([key]) => key === k)?.[1] ?? null
}

export function cacheReading(kv: KV, text: string, reading: CachedReading): void {
  const k = cacheKey(text)
  const rest = load<Cache>(kv, CACHE_KEY, []).filter(([key]) => key !== k)
  save(kv, CACHE_KEY, [[k, reading], ...rest].slice(0, CACHE_SIZE))
}
