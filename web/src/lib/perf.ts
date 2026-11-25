import { getPerformance, trace, type FirebasePerformance } from 'firebase/performance'
import { firebaseApp } from './firebase'

// Firebase Performance Monitoring traces around each model call, labelled with where it was served, so the
// console shows on-device and cloud timings side by side. Nothing from the workout is attached: only the
// path, the feature and the time.

let perf: FirebasePerformance | null | undefined

function performance(): FirebasePerformance | null {
  if (perf !== undefined) return perf
  const app = firebaseApp()
  try {
    perf = app && typeof window !== 'undefined' ? getPerformance(app) : null
  } catch {
    perf = null
  }
  return perf
}

/** Records one model call that started at `startMs` (epoch ms) and took `ms`. */
export function recordModelCall(name: 'model_read' | 'model_plan' | 'model_note' | 'model_say' | 'model_import' | 'model_summary' | 'model_coach' | 'model_quip', served: 'on-device' | 'cloud' | 'cache', startMs: number, ms: number): void {
  const p = performance()
  if (!p) return
  try {
    trace(p, name).record(startMs, Math.max(1, ms), { attributes: { served } })
  } catch {
    // Monitoring must never break the reading.
  }
}
