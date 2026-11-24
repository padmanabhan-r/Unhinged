// The cloud model sometimes refuses a request because it is busy ("experiencing high demand", HTTP 500 or 503),
// and the same request works a few seconds later. Such a refusal is asked once more after a pause before the
// person sees anything. A used-up allowance, a refused App Check token or a timeout is not repeated: waiting a
// moment does not fix those. The same rule as android/.../core/ReaderStatus.kt.

/**
 * An error that says the cloud allowance is used up. Whole words only: every Firebase AI error carries a URL ending
 * in ":generateContent", which a bare "rate" would match.
 */
export const QUOTA_ERROR = /quota|\b429\b|resource.?exhausted|rate.?limit|too many requests/i
const BUSY_ERROR = /high demand|overloaded|\b50[03]\b|internal|unavailable/i

/** Whether a failed cloud call is worth asking again in a moment. */
export function isBusy(error: unknown): boolean {
  const text = String(error)
  return !QUOTA_ERROR.test(text) && BUSY_ERROR.test(text)
}

/** Asks, and when the cloud says it is busy, asks once more after a pause. */
export async function onceMoreIfBusy<T>(ask: () => Promise<T>, waitMs = 2000): Promise<T> {
  try {
    return await ask()
  } catch (e) {
    if (!isBusy(e)) throw e
    await new Promise((r) => setTimeout(r, waitMs))
    return ask()
  }
}
