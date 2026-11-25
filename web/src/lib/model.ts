import type { Group, Line } from './lifts'

/** Who produced a reading: the rules, a model on the device, a model in the cloud, or the user by hand. */
export type ReadBy = 'rules' | 'on-device' | 'cloud' | 'manual'

/** One lift in a session. A station on the route. */
export interface Station {
  /** The fragment of the user's words this station was read from. */
  source: string
  name: string
  /** The part of the body it works, or null for a lift the table does not know. Every lift is on the Strength line. */
  group: Group | null
  sets: number
  /** Reps per set, or null for a timed hold. */
  reps: number | null
  /** Seconds per set for a timed hold such as a plank, otherwise null. */
  seconds: number | null
  /** Weight in kg, or null when none was typed and none is known. */
  kg: number | null
  /** What was not typed and had to be assumed. */
  guess: Array<'kg'>
}

/** Anything logged as a stretch of time with no sets: a run, a game of badminton, a Pilates class. */
export interface ClassBlock {
  source: string
  name: string
  minutes: number
  /** Which of the four lines it rides on. */
  line: Line
  /** True while the line is only a default for a name the app does not know, until the user picks one. */
  unsure?: boolean
}

export interface Session {
  id: string
  /** ISO timestamp of the day it was done: when it was saved, or that day when an earlier day was named. */
  at: string
  /** The user's words about the workout, as typed. Anything said about the body is kept apart, in a BodyNote. */
  words: string
  line: Line
  stations: Station[]
  classes: ClassBlock[]
  readBy: ReadBy
  /** True for the labelled sample data offered on first launch. */
  sample?: boolean
  /** A rest day the person logged: no lifts and no activities, kept so History shows it and it is not taken for a gap. */
  rest?: boolean
  /** Things done that are not training ("3 beers"): shown, never counted. */
  offRails?: OffRail[]
  /** The app's one line about the day, written when it was saved. */
  quip?: string
  /** When it was last changed, on whichever device: settles a change made on two devices. */
  changedAt?: string
}

/** Something done that is not training ("3 beers", "pizza"): kept on the session, never counted as training. */
export interface OffRail {
  name: string
  /** How many, when a number was said or could be counted; null otherwise. */
  count: number | null
}

/** A lift as a plan or a suggestion states it, before it has been done. */
export interface PlannedLift {
  name: string
  group: Group | null
  sets: number
  reps: number | null
  seconds: number | null
  kg: number | null
}

/** A training plan imported from a photo or a PDF, or typed in. */
export interface Plan {
  id: string
  at: string
  title: string
  from: 'photo' | 'pdf' | 'typed' | 'coach'
  days: Array<{ name: string; lifts: PlannedLift[] }>
  /** When it was last changed, on whichever device: settles a change made on two devices. */
  changedAt?: string
}

/** Tomorrow's suggested session: prepared while online, kept for use offline. */
export interface Suggestion {
  id: string
  /** The local day it is for, as YYYY-MM-DD. */
  forDay: string
  /** ISO timestamp of when it was prepared. */
  at: string
  /** Who wrote it: a model on the device or in the cloud, the sample data, or the person ('you'). */
  servedBy: 'on-device' | 'cloud' | 'sample' | 'you'
  line: Line
  lifts: PlannedLift[]
  /** A run, a game or a class suggested instead of, or as well as, lifts. */
  activities?: Array<{ name: string; minutes: number; line: Line }>
  /** One line on why this session, in plain words. */
  why: string
  /** Changes made on this device after it was written: a lift swapped or left out because of a note about the body. */
  adjusted?: Array<{ from: string; to: string | null }>
  /** When it was last changed, on whichever device: settles a change made on two devices. */
  changedAt?: string
}

/**
 * Body weight, niggles and how it felt. Health-adjacent, so it is kept in private storage only:
 * never synced, never placed in a cloud prompt.
 */
export interface BodyNote {
  id: string
  at: string
  /** The session it was typed with, if any. */
  sessionId?: string
  /** The person's own words, kept as typed. */
  words: string
  weightKg: number | null
  niggles: Niggle[]
  feel: string | null
  /** Who picked the parts out of the words: plain code, or the on-device model. Never the cloud. */
  readBy: 'on-device' | 'rules' | 'manual'
  /** Set when the person says it no longer bothers them; lifts are no longer marked from it. */
  easedAt?: string
}

/** Something about one part of the body, in the person's own words. Logged and remembered, never judged. */
export interface Niggle {
  area: string
  side?: 'left' | 'right'
  note: string
}

/** A flag on something a model wrote: a reading or a suggested session. */
export interface Report {
  id: string
  at: string
  /** What was reported. */
  kind: 'reading' | 'suggestion' | 'plan'
  reason: 'wrong' | 'inappropriate'
  /** What the model was given, with any body note already removed. */
  input: string
  /** What it answered, as shown. */
  output: string
  served: 'on-device' | 'cloud' | 'sample'
}
