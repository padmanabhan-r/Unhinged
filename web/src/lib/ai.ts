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
import { intentOf, readModelAnswer, modelInput, parseModelText, READING_SCHEMA, readingPrompt, type Intent } from './modelReader'
import { NOTE_SCHEMA, notePrompt } from './bodyNotes'
import type { Plan, Session, Suggestion } from './model'
import { IMPORT_SCHEMA, toPlan } from './planImport'
import { summaryPrompt, tidySummary } from './progress'
import { quipPrompt, tidyQuip } from './quip'
import { DEFAULTS, readingTag, settings } from './settings'
import { digest, PLAN_SCHEMA, planPrompt, toSuggestion, tomorrowOf } from './tomorrow'
import { onceMoreIfBusy } from './retry'
import { COACH_SCHEMA, type CoachTurn } from './coach'
import type { LastWeight, Read } from './parse'
import { tidyTranscript } from './voice'

// Every model call in the app goes through Firebase AI Logic. Nothing calls a model API directly.

/**
 * The cloud model used when the device cannot answer, unless Remote Config names another. Free tier, small
 * and fast.
 */
export const CLOUD_MODEL = DEFAULTS.cloudModel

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

// A model keeps its configuration for life, so there is one per configuration: when Remote Config changes the
// cloud model or where a feature runs first, the next call builds a new one.
const models = new Map<string, GenerativeModel>()

function modelFor(key: string, build: (cloudModel: string) => Parameters<typeof getGenerativeModel>[1]): GenerativeModel | undefined {
  const cloudModel = settings().cloudModel
  const id = `${key}|${cloudModel}`
  const existing = models.get(id)
  if (existing) return existing
  const app = firebaseApp()
  if (!app) return undefined
  startAppCheck()
  const ai = getAI(app, { backend: new GoogleAIBackend() })
  const m = getGenerativeModel(ai, build(cloudModel))
  models.set(id, m)
  return m
}

// The on-device model answers one question at a time: a second one asked while it is busy destroys the first
// ("the model execution session has been destroyed"). So every call that may run on the device waits its turn.
let turn: Promise<unknown> = Promise.resolve()

function inTurn<T>(job: () => Promise<T>): Promise<T> {
  const next = turn.then(job, job)
  turn = next.catch(() => undefined)
  return next
}

/** One model for short reading jobs: on the device when it can, in the cloud when it cannot. */
export function readingModel(): GenerativeModel | undefined {
  return modelFor('ask', (model) => ({
    mode: InferenceMode.PREFER_ON_DEVICE,
    inCloudParams: { model, generationConfig: { maxOutputTokens: 200 } },
    onDeviceParams: { createOptions: EXPECT },
  }))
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
  let t0 = 0
  const result = await inTurn(() => {
    t0 = performance.now()
    return m.generateContent(prompt)
  })
  const ms = Math.round(performance.now() - t0)
  return {
    text: result.response.text().trim(),
    served: result.response.inferenceSource === InferenceSource.ON_DEVICE ? 'on-device' : 'cloud',
    ms,
  }
}

/** Where shorthand is read first: on the device unless Remote Config says otherwise. */
export const readingMode = (): InferenceMode => settings().readingMode as InferenceMode

/**
 * The model that reads workouts, answering in JSON that fits READING_SCHEMA on both paths.
 * PREFER_ON_DEVICE in the app unless Remote Config says otherwise; a mode can be passed to measure one path
 * on its own.
 */
export function workoutReader(mode: InferenceMode = readingMode()): GenerativeModel | undefined {
  return modelFor(`read|${mode}`, (model) => ({
    mode,
    inCloudParams: {
      model,
      // Room for a long session: each item is about 60 tokens, and a line of nine items was cut off at 600 (25 Nov).
      generationConfig: { maxOutputTokens: 1000, responseMimeType: 'application/json', responseJsonSchema: READING_SCHEMA as unknown as Record<string, unknown> },
    },
    onDeviceParams: { createOptions: EXPECT, promptOptions: { responseConstraint: READING_SCHEMA } },
  }))
}

export interface ModelReading {
  read: Read[] | null
  served: Served
  ms: number
  /** What the model judged the line was for. */
  intent: Intent | null
}

/**
 * Reads a whole line as typed or said. Body notes are removed before anything is sent, because the answer may
 * come from the cloud. Returns null readings when the model's answer does not fit; the intent says what the
 * line was for.
 */
export async function readWithModel(
  workout: string,
  source: string,
  learned: Learned = {},
  mode: InferenceMode = readingMode(),
  /** Last time's weight for a lift, offered as a guess where none was said. */
  lastWeight: LastWeight = () => null,
  /** Fresh: asked again whatever was read before, and outside the day's cloud share (the reader check). */
  { fresh = false }: { fresh?: boolean } = {},
): Promise<ModelReading> {
  const now = settings()
  if (!firebaseApp()) throw new Error('Firebase is not configured')
  const input = modelInput(workout)
  // A line already read is not sent again. The tag changes with the instructions and the model, so a
  // reading made under old instructions is not reused.
  const kv = typeof localStorage === 'undefined' || fresh ? null : localStorage
  const cacheAs = `${readingTag(now)} ${input}`
  const cached = kv ? cachedReading(kv, cacheAs) : null
  if (cached) {
    recordModelCall('model_read', 'cache', Date.now(), 1)
    return { read: readModelAnswer(cached.json, source, learned, lastWeight), served: cached.served, ms: 0, intent: intentOf(cached.json) }
  }
  // A cloud call needs a share of today's allowance. With the share spent, a device that has the model reads
  // on the device only; one that does not cannot read this line today.
  if (kv && cloudCallsLeft(kv, new Date(), now.cloudCallsPerDay) === 0) {
    if ((await deviceStatus()) !== 'available') {
      const e = new DailyShareUsed()
      noteCloudResult(e)
      throw e
    }
    mode = InferenceMode.ONLY_ON_DEVICE
  }
  const m = workoutReader(mode)
  if (!m) throw new Error('Firebase is not configured')
  let t0 = 0
  let started = 0
  let result
  const askLine = () => {
    t0 = performance.now()
    started = Date.now()
    return m.generateContent(readingPrompt(input, now.readingInstructions))
  }
  // A call that can only go to the cloud does not wait for the device.
  const askOnce = () => (mode === InferenceMode.ONLY_IN_CLOUD ? askLine() : inTurn(askLine))
  try {
    result = await askOnce()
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
  let json = parseModelText(result.response.text())
  let read = readModelAnswer(json, source, learned, lastWeight)
  // A model now and then answers a line that has things in it ("had 4 beers and a pizza") with nothing at all, called a
  // note or a log. Such an empty answer is asked once more, and never kept, so the same words are not read as empty
  // again. A question, or words with no workout in them, are answered once and kept.
  const settled = (j: unknown) => intentOf(j) === 'question' || intentOf(j) === 'unclear'
  if (!read?.length && !settled(json) && /[a-z]{3,}/i.test(input)) {
    try {
      const again = await askOnce()
      if ((again.response.inferenceSource === InferenceSource.ON_DEVICE ? 'on-device' : 'cloud') === 'cloud' && kv) spendCloudCall(kv)
      const json2 = parseModelText(again.response.text())
      const read2 = readModelAnswer(json2, source, learned, lastWeight)
      if (read2?.length) {
        json = json2
        read = read2
      }
    } catch {
      // The first answer stands.
    }
  }
  const intent = intentOf(json)
  if (kv && (read?.length || settled(json))) cacheReading(kv, cacheAs, { json, served })
  return { read, served, ms, intent }
}

/**
 * Reads a note about the body with the on-device model, and only with it. The check here is our own, made
 * before anything is asked: with no built-in model in the browser, an "only on device" request can still be
 * sent to the cloud by the SDK (firebase-js-sdk issue 10635), so without the model this refuses to run and
 * returns null. The model is given no cloud settings, and an answer that did not come from the device is
 * thrown away.
 */
export async function readNoteOnDevice(note: string): Promise<unknown | null> {
  if (!firebaseApp() || !('LanguageModel' in self) || (await deviceStatus()) !== 'available') return null
  const m = modelFor('note', () => ({
    mode: InferenceMode.ONLY_ON_DEVICE,
    onDeviceParams: { createOptions: EXPECT, promptOptions: { responseConstraint: NOTE_SCHEMA } },
  }))
  if (!m) return null
  let started = 0
  try {
    const result = await inTurn(() => {
      started = Date.now()
      return m.generateContent(notePrompt(note))
    })
    if (result.response.inferenceSource !== InferenceSource.ON_DEVICE) return null
    recordModelCall('model_note', 'on-device', started, Date.now() - started)
    return parseModelText(result.response.text())
  } catch {
    return null
  }
}

/**
 * Reads a training plan from a photo (a JPEG) or a PDF, both as base64. Cloud only: the on-device models
 * cannot take a PDF through Firebase AI Logic, and a page of small type needs the larger model. Returns null
 * when no plan could be found in it. It counts against this device's daily share like any other cloud call.
 */
/**
 * One turn of the coach: the conversation so far, with the context (plan, counts, shared limits) as the system
 * instruction. Cloud only: Firebase AI Logic holds a conversation only in the cloud. The context changes as the plan
 * and the log do, so the model is made fresh for each turn rather than kept. It counts against this device's daily
 * share like any other cloud call; a busy cloud is asked once more.
 */
export async function askCoach(turns: CoachTurn[], context: string): Promise<{ json: unknown; ms: number }> {
  const now = settings()
  const kv = typeof localStorage === 'undefined' ? null : localStorage
  if (kv && cloudCallsLeft(kv, new Date(), now.cloudCallsPerDay) === 0) {
    const e = new DailyShareUsed()
    noteCloudResult(e)
    throw e
  }
  const app = firebaseApp()
  if (!app) throw new Error('Firebase is not configured')
  startAppCheck()
  const ai = getAI(app, { backend: new GoogleAIBackend() })
  const m = getGenerativeModel(ai, {
    mode: InferenceMode.ONLY_IN_CLOUD,
    inCloudParams: {
      model: now.cloudModel,
      systemInstruction: context,
      generationConfig: { maxOutputTokens: 2000, responseMimeType: 'application/json', responseJsonSchema: COACH_SCHEMA as unknown as Record<string, unknown> },
    },
  })
  const contents = turns.map((t) => ({ role: (t.role === 'user' ? 'user' : 'model') as 'user' | 'model', parts: [{ type: 'text' as const, text: t.text }] }))
  const started = Date.now()
  let result
  try {
    result = await onceMoreIfBusy(() =>
      Promise.race([
        m.generateContent({ contents }),
        new Promise<never>((_, reject) => setTimeout(() => reject(new Error('network: the cloud took too long')), 40_000)),
      ]),
    )
  } catch (e) {
    noteCloudResult(e)
    throw e
  }
  const ms = Date.now() - started
  noteCloudResult(null)
  recordModelCall('model_coach', 'cloud', started, ms)
  if (kv) spendCloudCall(kv)
  return { json: parseModelText(result.response.text()), ms }
}

export async function importPlan(base64: string, mimeType: 'image/jpeg' | 'application/pdf'): Promise<{ plan: Plan | null; ms: number }> {
  const now = settings()
  const kv = typeof localStorage === 'undefined' ? null : localStorage
  if (kv && cloudCallsLeft(kv, new Date(), now.cloudCallsPerDay) === 0) {
    const e = new DailyShareUsed()
    noteCloudResult(e)
    throw e
  }
  const m = modelFor('import', (model) => ({
    mode: InferenceMode.ONLY_IN_CLOUD,
    inCloudParams: {
      model,
      // A four-day plan of 34 lifts took up to 1,598 tokens (25 Nov); at 1,500 it was cut off mid-answer and lost.
      generationConfig: { maxOutputTokens: 4096, responseMimeType: 'application/json', responseJsonSchema: IMPORT_SCHEMA as unknown as Record<string, unknown> },
    },
  }))
  if (!m) throw new Error('Firebase is not configured')
  const started = Date.now()
  let result
  try {
    // A busy cloud is asked once more before the person sees anything.
    result = await onceMoreIfBusy(() =>
      Promise.race([
        m.generateContent([
          { type: 'inlineData', inlineData: { mimeType, data: base64 } },
          { type: 'text', text: now.importInstructions },
        ]),
        new Promise<never>((_, reject) => setTimeout(() => reject(new Error('network: the cloud took too long')), 45_000)),
      ]),
    )
  } catch (e) {
    noteCloudResult(e)
    throw e
  }
  const ms = Date.now() - started
  noteCloudResult(null)
  recordModelCall('model_import', 'cloud', started, ms)
  if (kv) spendCloudCall(kv)
  return { plan: toPlan(parseModelText(result.response.text()), mimeType === 'application/pdf' ? 'pdf' : 'photo', new Date(), crypto.randomUUID()), ms }
}

export interface Heard {
  /** What was said, written down, or an empty string when nothing could be made out. */
  text: string
  served: 'cloud'
  ms: number
}

/**
 * Writes down a voice recording (a WAV file, as base64). Cloud only: the on-device models cannot take audio
 * through Firebase AI Logic. It counts against this device's daily share like any other cloud call.
 */
export async function transcribe(wavBase64: string): Promise<Heard> {
  const now = settings()
  const kv = typeof localStorage === 'undefined' ? null : localStorage
  if (kv && cloudCallsLeft(kv, new Date(), now.cloudCallsPerDay) === 0) {
    const e = new DailyShareUsed()
    noteCloudResult(e)
    throw e
  }
  const m = modelFor('say', (model) => ({
    mode: InferenceMode.ONLY_IN_CLOUD,
    inCloudParams: { model, generationConfig: { maxOutputTokens: 200 } },
  }))
  if (!m) throw new Error('Firebase is not configured')
  const started = Date.now()
  let result
  try {
    // A recording that is not written down in 20 seconds is given up on, so the mic never hangs.
    result = await Promise.race([
      m.generateContent([
        { type: 'inlineData', inlineData: { mimeType: 'audio/wav', data: wavBase64 } },
        { type: 'text', text: now.voiceInstructions },
      ]),
      new Promise<never>((_, reject) => setTimeout(() => reject(new Error('network: the cloud took too long')), 20_000)),
    ])
  } catch (e) {
    noteCloudResult(e)
    throw e
  }
  const ms = Date.now() - started
  noteCloudResult(null)
  recordModelCall('model_say', 'cloud', started, ms)
  if (kv) spendCloudCall(kv)
  return { text: tidyTranscript(result.response.text()), served: 'cloud', ms }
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

/**
 * The model that writes tomorrow's session: the cloud first, since it needs more reasoning than the device
 * model offers; on the device only when offline. Remote Config can change where it runs first.
 */
function plannerModel(): GenerativeModel | undefined {
  const mode = settings().planMode as InferenceMode
  return modelFor(`plan|${mode}`, (model) => ({
    mode,
    inCloudParams: {
      model,
      generationConfig: { maxOutputTokens: 600, responseMimeType: 'application/json', responseJsonSchema: PLAN_SCHEMA as unknown as Record<string, unknown> },
    },
    onDeviceParams: { createOptions: EXPECT, promptOptions: { responseConstraint: PLAN_SCHEMA } },
  }))
}

/** Writes tomorrow's session from the last four weeks. Returns null when the answer does not fit. */
export async function planTomorrow(sessions: Session[], now = new Date(), plan: Plan | null = null): Promise<Suggestion | null> {
  const m = plannerModel()
  if (!m) throw new Error('Firebase is not configured')
  const own = sessions.filter((s) => !s.sample)
  const kv = typeof localStorage === 'undefined' ? null : localStorage
  if (kv && cloudCallsLeft(kv, now, settings().cloudCallsPerDay) === 0) {
    const e = new DailyShareUsed()
    noteCloudResult(e)
    throw e
  }
  let result
  let started = Date.now()
  try {
    result = await inTurn(() => {
      started = Date.now()
      return m.generateContent(planPrompt(digest(own.length ? own : sessions, now), settings().planInstructions, plan))
    })
  } catch (e) {
    noteCloudResult(e)
    throw e
  }
  noteCloudResult(null)
  const served = result.response.inferenceSource === InferenceSource.ON_DEVICE ? 'on-device' : 'cloud'
  recordModelCall('model_plan', served, started, Date.now() - started)
  if (served === 'cloud' && kv) spendCloudCall(kv, now)
  return toSuggestion(parseModelText(result.response.text()), sessions, tomorrowOf(now), served, new Date(), plan)
}

/**
 * Phrases how the person is doing, from facts counted in code (lib/progress.ts): on the device when it can, in
 * the cloud otherwise. Returns null when no model can answer or the answer is not usable; the screen then keeps
 * the sentence written by code. The facts never include anything about the body.
 */
export async function writeSummary(facts: string): Promise<{ text: string; served: Served } | null> {
  if (!firebaseApp()) return null
  const kv = typeof localStorage === 'undefined' ? null : localStorage
  let mode: InferenceMode = InferenceMode.PREFER_ON_DEVICE
  // With today's cloud share spent, only a device with the model can still write it.
  if (kv && cloudCallsLeft(kv, new Date(), settings().cloudCallsPerDay) === 0) {
    if ((await deviceStatus()) !== 'available') return null
    mode = InferenceMode.ONLY_ON_DEVICE
  }
  const m = modelFor(`summary|${mode}`, (model) => ({
    mode,
    inCloudParams: { model, generationConfig: { maxOutputTokens: 100 } },
    onDeviceParams: { createOptions: EXPECT },
  }))
  if (!m) return null
  let started = Date.now()
  try {
    const result = await inTurn(() => {
      started = Date.now()
      return m.generateContent(summaryPrompt(facts))
    })
    const served: Served = result.response.inferenceSource === InferenceSource.ON_DEVICE ? 'on-device' : 'cloud'
    recordModelCall('model_summary', served, started, Date.now() - started)
    if (served === 'cloud') {
      noteCloudResult(null)
      if (kv) spendCloudCall(kv)
    }
    const text = tidySummary(result.response.text())
    return text ? { text, served } : null
  } catch (e) {
    noteCloudResult(e)
    return null
  }
}

/**
 * The app's one line about a day off the rails, from facts made in code (lib/quip.ts), never the words as typed: on
 * the device when it can, in the cloud otherwise. Null when no model can answer or the line is not usable; the screen
 * then keeps the line written in code.
 */
export async function writeQuip(facts: string): Promise<{ text: string; served: Served } | null> {
  if (!firebaseApp()) return null
  const kv = typeof localStorage === 'undefined' ? null : localStorage
  let mode: InferenceMode = InferenceMode.PREFER_ON_DEVICE
  // With today's cloud share spent, only a device with the model can still write it.
  if (kv && cloudCallsLeft(kv, new Date(), settings().cloudCallsPerDay) === 0) {
    if ((await deviceStatus()) !== 'available') return null
    mode = InferenceMode.ONLY_ON_DEVICE
  }
  const m = modelFor(`quip|${mode}`, (model) => ({
    mode,
    inCloudParams: { model, generationConfig: { maxOutputTokens: 80 } },
    onDeviceParams: { createOptions: EXPECT },
  }))
  if (!m) return null
  let started = Date.now()
  try {
    const result = await inTurn(() => {
      started = Date.now()
      return m.generateContent(quipPrompt(facts))
    })
    const served: Served = result.response.inferenceSource === InferenceSource.ON_DEVICE ? 'on-device' : 'cloud'
    recordModelCall('model_quip', served, started, Date.now() - started)
    if (served === 'cloud') {
      noteCloudResult(null)
      if (kv) spendCloudCall(kv)
    }
    const text = tidyQuip(result.response.text(), facts)
    return text ? { text, served } : null
  } catch (e) {
    noteCloudResult(e)
    return null
  }
}
