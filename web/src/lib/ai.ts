import {
  getAI,
  getGenerativeModel,
  GoogleAIBackend,
  InferenceMode,
  InferenceSource,
  type GenerativeModel,
} from 'firebase/ai'
import type { Learned } from './classes'
import { firebaseApp, startAppCheck } from './firebase'
import { noteCloudResult } from './readerStatus'
import { recordModelCall } from './perf'
import { DailyShareUsed, cacheReading, cachedReading, cloudCallsLeft, spendCloudCall } from './budget'
import { fromModel, modelInput, parseModelText, READING_SCHEMA, readingPrompt } from './modelReader'
import type { Session, Suggestion } from './model'
import { digest, PLAN_SCHEMA, planPrompt, toSuggestion, tomorrowOf } from './tomorrow'
import type { Read } from './parse'

// Every model call in the app goes through Firebase AI Logic. Nothing calls a model API directly.

/** The cloud model used when the device cannot answer. Free tier, small and fast. */
export const CLOUD_MODEL = 'gemini-3.5-flash-lite'

/** Which path answered. Shown on every result. */
export type Served = 'on-device' | 'cloud'

/** What Chrome's built-in model can do on this machine, as Chrome reports it. */
export type DeviceStatus =
  | 'available' // downloaded and ready
  | 'downloadable' // supported, needs a one-time download started by a tap
  | 'downloading'
  | 'unavailable' // the browser has the API but this machine cannot run the model
  | 'unsupported' // this browser has no on-device model at all

const EXPECT = { expectedInputs: [{ type: 'text' as const, languages: ['en'] }], expectedOutputs: [{ type: 'text' as const, languages: ['en'] }] }

interface PromptApi {
  availability(options?: unknown): Promise<string>
}

/** Asks Chrome directly whether its built-in model is here, without starting anything. */
export async function deviceStatus(): Promise<DeviceStatus> {
  const lm = (self as unknown as { LanguageModel?: PromptApi }).LanguageModel
  if (!lm) return 'unsupported'
  try {
    const a = await lm.availability(EXPECT)
    return a === 'available' || a === 'downloadable' || a === 'downloading' ? a : 'unavailable'
  } catch {
    return 'unavailable'
  }
}

let hybrid: GenerativeModel | undefined

/** One model for short reading jobs: on the device when it can, in the cloud when it cannot. */
export function readingModel(): GenerativeModel | undefined {
  if (hybrid) return hybrid
  const app = firebaseApp()
  if (!app) return undefined
  startAppCheck()
  const ai = getAI(app, { backend: new GoogleAIBackend() })
  hybrid = getGenerativeModel(ai, {
    mode: InferenceMode.PREFER_ON_DEVICE,
    inCloudParams: { model: CLOUD_MODEL, generationConfig: { maxOutputTokens: 200 } },
    onDeviceParams: { createOptions: EXPECT },
  })
  return hybrid
}

/**
 * Starts the on-device model, downloading it the first time. Must be called from a tap or a key press:
 * Chrome refuses to start a download otherwise. Progress runs from 0 to 1.
 */
export async function prepareDevice(onProgress?: (fraction: number) => void): Promise<void> {
  const m = readingModel()
  if (!m) throw new Error('Firebase is not configured')
  await m.initializeDeviceModel(onProgress)
}

export interface Answer {
  text: string
  served: Served
  /** Milliseconds from asking to the full answer. */
  ms: number
}

/** Asks once and reports which path answered and how long it took. */
export async function ask(prompt: string): Promise<Answer> {
  const m = readingModel()
  if (!m) throw new Error('Firebase is not configured')
  const t0 = performance.now()
  const result = await m.generateContent(prompt)
  const ms = Math.round(performance.now() - t0)
  return {
    text: result.response.text().trim(),
    served: result.response.inferenceSource === InferenceSource.ON_DEVICE ? 'on-device' : 'cloud',
    ms,
  }
}

const readers = new Map<InferenceMode, GenerativeModel>()

/**
 * The model that reads workouts, answering in JSON that fits READING_SCHEMA on both paths.
 * PREFER_ON_DEVICE in the app; the other modes are for measuring each path on its own.
 */
export function workoutReader(mode: InferenceMode = InferenceMode.PREFER_ON_DEVICE): GenerativeModel | undefined {
  const existing = readers.get(mode)
  if (existing) return existing
  const app = firebaseApp()
  if (!app) return undefined
  startAppCheck()
  const ai = getAI(app, { backend: new GoogleAIBackend() })
  const m = getGenerativeModel(ai, {
    mode,
    inCloudParams: {
      model: CLOUD_MODEL,
      generationConfig: { maxOutputTokens: 400, responseMimeType: 'application/json', responseJsonSchema: READING_SCHEMA as unknown as Record<string, unknown> },
    },
    onDeviceParams: { createOptions: EXPECT, promptOptions: { responseConstraint: READING_SCHEMA } },
  })
  readers.set(mode, m)
  return m
}

export interface ModelReading {
  read: Read[] | null
  served: Served
  ms: number
}

/**
 * Reads one part of a line that the rules could not. Body notes are removed before anything is sent,
 * because the answer may come from the cloud. Returns null readings when the model's answer does not fit.
 */
export async function readWithModel(
  workout: string,
  source: string,
  learned: Learned = {},
  mode: InferenceMode = InferenceMode.PREFER_ON_DEVICE,
): Promise<ModelReading> {
  const m = workoutReader(mode)
  if (!m) throw new Error('Firebase is not configured')
  const input = modelInput(workout)
  // A line already read is not sent again.
  const kv = typeof localStorage === 'undefined' ? null : localStorage
  const cached = kv ? cachedReading(kv, input) : null
  if (cached) {
    recordModelCall('model_read', 'cache', Date.now(), 1)
    return { read: fromModel(cached.json, source, learned), served: cached.served, ms: 0 }
  }
  // With no model on this device the call goes to the cloud, so it needs a share of today's allowance.
  if (kv && cloudCallsLeft(kv) === 0 && (await deviceStatus()) !== 'available') {
    const e = new DailyShareUsed()
    noteCloudResult(e)
    throw e
  }
  const t0 = performance.now()
  const started = Date.now()
  let result
  try {
    result = await m.generateContent(readingPrompt(input))
  } catch (e) {
    noteCloudResult(e)
    throw e
  }
  const ms = Math.round(performance.now() - t0)
  const served: Served = result.response.inferenceSource === InferenceSource.ON_DEVICE ? 'on-device' : 'cloud'
  recordModelCall('model_read', served, started, ms)
  if (served === 'cloud') {
    noteCloudResult(null)
    if (kv) spendCloudCall(kv)
  }
  const json = parseModelText(result.response.text())
  const read = fromModel(json, source, learned)
  if (kv && read?.length) cacheReading(kv, input, { json, served })
  return { read, served, ms }
}

let warmed = false

/**
 * Starts the on-device workout reader so the first answer is not slowed by loading the model. Called
 * from a tap or key press (Chrome requires one), and only when the model is already downloaded.
 */
export function warmReader(): void {
  if (warmed || !firebaseApp()) return
  warmed = true
  void deviceStatus().then((s) => {
    if (s === 'available') void workoutReader()?.initializeDeviceModel().catch(() => undefined)
  })
}

let planner: GenerativeModel | undefined

/**
 * The model that writes tomorrow's session: the cloud first, since it needs more reasoning than the device
 * model offers; on the device only when offline.
 */
function plannerModel(): GenerativeModel | undefined {
  if (planner) return planner
  const app = firebaseApp()
  if (!app) return undefined
  startAppCheck()
  const ai = getAI(app, { backend: new GoogleAIBackend() })
  planner = getGenerativeModel(ai, {
    mode: InferenceMode.PREFER_IN_CLOUD,
    inCloudParams: {
      model: CLOUD_MODEL,
      generationConfig: { maxOutputTokens: 600, responseMimeType: 'application/json', responseJsonSchema: PLAN_SCHEMA as unknown as Record<string, unknown> },
    },
    onDeviceParams: { createOptions: EXPECT, promptOptions: { responseConstraint: PLAN_SCHEMA } },
  })
  return planner
}

/** Writes tomorrow's session from the last four weeks. Returns null when the answer does not fit. */
export async function planTomorrow(sessions: Session[], now = new Date()): Promise<Suggestion | null> {
  const m = plannerModel()
  if (!m) throw new Error('Firebase is not configured')
  const own = sessions.filter((s) => !s.sample)
  const kv = typeof localStorage === 'undefined' ? null : localStorage
  if (kv && cloudCallsLeft(kv, now) === 0) {
    const e = new DailyShareUsed()
    noteCloudResult(e)
    throw e
  }
  let result
  const started = Date.now()
  try {
    result = await m.generateContent(planPrompt(digest(own.length ? own : sessions, now)))
  } catch (e) {
    noteCloudResult(e)
    throw e
  }
  noteCloudResult(null)
  const served = result.response.inferenceSource === InferenceSource.ON_DEVICE ? 'on-device' : 'cloud'
  recordModelCall('model_plan', served, started, Date.now() - started)
  if (served === 'cloud' && kv) spendCloudCall(kv, now)
  return toSuggestion(parseModelText(result.response.text()), sessions, tomorrowOf(now), served, new Date())
}
