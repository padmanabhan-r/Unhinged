import {
  getAI,
  getGenerativeModel,
  GoogleAIBackend,
  InferenceMode,
  InferenceSource,
  type GenerativeModel,
} from 'firebase/ai'
import { firebaseApp, startAppCheck } from './firebase'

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
