import { useSyncExternalStore } from 'react'

// What can be changed from the Firebase console without a new build: the cloud model, the instructions given
// to the model, where each feature runs first, and each device's daily share of cloud calls. The values arrive
// through Firebase Remote Config (remoteSettings.ts) and are checked here; anything that does not fit is ignored
// and the built-in value is used instead. Body notes are not in here on purpose: they are read on the device
// only, and no setting can change that.

/** Where a feature runs first. The same words Firebase AI Logic uses for its inference modes. */
export type Mode = 'prefer_on_device' | 'only_on_device' | 'prefer_in_cloud' | 'only_in_cloud'

export const MODES: Mode[] = ['prefer_on_device', 'only_on_device', 'prefer_in_cloud', 'only_in_cloud']

export interface Settings {
  /** The cloud model used when the device cannot answer. */
  cloudModel: string
  /** Where shorthand is read first. */
  readingMode: Mode
  /** Where tomorrow's session is written first. */
  planMode: Mode
  /** The instruction sent before the lift names and the line to read. */
  readingInstructions: string
  /** The instruction sent before the counts for tomorrow's session. */
  planInstructions: string
  /** The instruction sent with a voice recording to be written down. */
  voiceInstructions: string
  /** The instruction sent with a photo or a PDF of a training plan. */
  importInstructions: string
  /** Cloud calls one device may make in a day. */
  cloudCallsPerDay: number
}

/** The built-in values, used until Remote Config answers and whenever one of its values does not fit. */
export const DEFAULTS: Settings = {
  cloudModel: 'gemini-3.5-flash-lite',
  readingMode: 'prefer_on_device',
  planMode: 'prefer_in_cloud',
  readingInstructions: [
    'Read this gym log entry into JSON. Use only what is written; never invent a number.',
    'A lift: kind "lift", its usual name, sets, reps (or seconds for a timed hold), weight and unit ("kg", "lb", or "none" for bodyweight; null when no weight is given).',
    'When sets differ, write one item per distinct set, each with sets 1, in order. "60x8" means 60 kg for 8 reps.',
    'A run, a game or a class: kind "activity", its name and minutes.',
    'Numbers may be words ("four sets of eight at sixty"). "20s" means 20 kg dumbbells.',
  ].join('\n'),
  planInstructions: [
    "You suggest tomorrow's session for someone with no fixed programme who lifts, runs, plays sport and takes classes as the week allows.",
    'Choose from what they already do. Favour what has rested longest; do not repeat what they did yesterday. Keep it to 3 to 6 lifts, or one activity, or both if short.',
    'For each lift give sets and reps (or seconds for a hold), not weights. "why" is one plain sentence about the reason, under 25 words, with no medical or injury advice.',
  ].join('\n'),
  voiceInstructions:
    'Write down what this person says about their workout, word for word, as one line of plain text. Keep their numbers and the names of exercises as said. Add nothing, explain nothing, and use no quotation marks. If no speech can be heard, answer with the single word: inaudible.',
  importInstructions:
    "This is a photo or a PDF of a training plan. Copy it into JSON. title: the plan's name, or a short description of it. days: each training day in order, with its name as written and its lifts. For each lift give its usual name, sets and reps (or seconds for a timed hold, with reps null). Leave out rest days, warm-ups, notes, weights and anything that is not a lift. Use only what is on the page; if it is not a training plan, answer with no days.",
  cloudCallsPerDay: 40,
}

/** The Remote Config key for each setting. The same keys are used on Android. */
export const KEYS: Record<keyof Settings, string> = {
  cloudModel: 'cloud_model',
  readingMode: 'reading_mode',
  planMode: 'plan_mode',
  readingInstructions: 'reading_instructions',
  planInstructions: 'plan_instructions',
  voiceInstructions: 'voice_instructions',
  importInstructions: 'import_instructions',
  cloudCallsPerDay: 'cloud_calls_per_day',
}

/** The settings as Remote Config holds them: every value a string. */
export function toRaw(s: Settings): Record<string, string> {
  return Object.fromEntries((Object.keys(KEYS) as Array<keyof Settings>).map((k) => [KEYS[k], String(s[k])]))
}

const mode = (v: string | undefined, fallback: Mode): Mode => (MODES.includes(v?.trim() as Mode) ? (v!.trim() as Mode) : fallback)

const words = (v: string | undefined, fallback: string): string => {
  const t = v?.trim() ?? ''
  return t.length >= 20 && t.length <= 2000 ? t : fallback
}

/** Checks each value from Remote Config; one that does not fit falls back to the built-in value. */
export function settingsFrom(raw: Record<string, string | undefined>): Settings {
  const model = raw[KEYS.cloudModel]?.trim() ?? ''
  const calls = Number(raw[KEYS.cloudCallsPerDay])
  return {
    cloudModel: /^gemini-[a-z0-9.-]{2,48}$/.test(model) ? model : DEFAULTS.cloudModel,
    readingMode: mode(raw[KEYS.readingMode], DEFAULTS.readingMode),
    planMode: mode(raw[KEYS.planMode], DEFAULTS.planMode),
    readingInstructions: words(raw[KEYS.readingInstructions], DEFAULTS.readingInstructions),
    planInstructions: words(raw[KEYS.planInstructions], DEFAULTS.planInstructions),
    voiceInstructions: words(raw[KEYS.voiceInstructions], DEFAULTS.voiceInstructions),
    importInstructions: words(raw[KEYS.importInstructions], DEFAULTS.importInstructions),
    cloudCallsPerDay: raw[KEYS.cloudCallsPerDay]?.trim() && Number.isInteger(calls) && calls >= 0 && calls <= 500 ? calls : DEFAULTS.cloudCallsPerDay,
  }
}

/** A short tag that changes when the reading instructions or the model change, so old cached readings are not reused. */
/**
 * Said in code, not in Remote Config, because the app depends on it: the four intents, and how a session with
 * no counts is written. The instructions before it can still be changed from Remote Config. The same words as
 * READING_RULES on Android.
 */
export const READING_RULES =
  'Say what the entry is for in "intent": "log" when it says what they did, "note" when it is only about how they or their body feel, "question" when it asks something, "unclear" otherwise. ' +
  'A session given only by muscle or type and time ("chest day for an hour", "legs 45 min") is one activity with its minutes. ' +
  'For an activity give its line: "strength", "cardio", "sport" or "mobility"; for a lift give line null. ' +
  'Anything they did that is not exercise, such as a drink or food, is kind "other": one item for each separate thing written, its name in a word or two, and "count" when a number is said or can be counted ("a beer, another, another one" is 3), else null. Only what is written: never add an item. Exercise is never "other": push-ups, a run or a class is a lift or an activity. How they or their body feel is still not an item. ' +
  'Give "count" null for every lift and activity. ' +
  'An exercise named with no numbers anywhere in the entry, even one with no numbers ("glute bridges, bird dog"), is still an item, with its sets, reps, seconds and minutes null. ' +
  '"4x8" is 4 sets of 8 reps, in the order written. A number before the x is a weight only when it has a unit or is too large to be sets ("60x8" is 60 kg for 8 reps); for a bodyweight lift (pull-ups, chin-ups, push-ups, dips) it is never a weight: "20x1 pullups" is 20 sets of 1.'

export function readingTag(s: Settings): string {
  let h = 5381
  for (const ch of `${s.cloudModel}\n${s.readingInstructions}\n${READING_RULES}`) h = ((h << 5) + h + ch.charCodeAt(0)) | 0
  return (h >>> 0).toString(36)
}

export interface SettingsInfo {
  settings: Settings
  /** Whether the values in use came from Remote Config, and when they were last fetched. */
  remote: boolean
  fetchedAt: number | null
}

let info: SettingsInfo = { settings: DEFAULTS, remote: false, fetchedAt: null }
const listeners = new Set<() => void>()

/** The settings in use right now. */
export const settings = (): Settings => info.settings

/** Puts values from Remote Config into use, after checking them. */
export function applySettings(raw: Record<string, string | undefined>, remote: boolean, fetchedAt: number | null): void {
  info = { settings: settingsFrom(raw), remote, fetchedAt }
  listeners.forEach((f) => f())
}

/** Back to the built-in values. For tests. */
export function resetSettings(): void {
  info = { settings: DEFAULTS, remote: false, fetchedAt: null }
  listeners.forEach((f) => f())
}

const subscribe = (f: () => void) => {
  listeners.add(f)
  return () => void listeners.delete(f)
}

/** The settings in use and where they came from, for the screen that shows where reading happens. */
export function useSettingsInfo(): SettingsInfo {
  return useSyncExternalStore(subscribe, () => info)
}
