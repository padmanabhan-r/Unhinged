// Body notes ride along in the same line as the workout: "bench 4x8 @60 felt heavy, shoulder twingy".
// They are health-adjacent, so they are split off here, kept on the device, and never sent to the cloud.

/**
 * Words that start a note about the body or how it felt. Whole words only, so "weighted pull ups" or "pulldown"
 * are not taken for a note. A few stems take any ending.
 */
const MARKERS = [
  'felt', 'feel', 'feels', 'feeling', 'sore', 'soreness', 'pain', 'pains', 'painful', 'hurt', 'hurts', 'hurting',
  'ache', 'aches', 'aching', 'achy', 'tight', 'tightness', 'twing\\w*', 'twinge\\w*', 'niggle\\w*', 'tweak\\w*',
  'injur\\w*', 'pulled', 'strain', 'strained', 'sprain', 'sprained', 'tired', 'exhausted', 'knackered', 'dizzy', 'sick',
  'ill', 'weigh', 'weighed', 'weighing', 'bodyweight is', 'slept',
]

const MARKER = new RegExp(`\\b(?:${MARKERS.join('|')})\\b`, 'i')

/** Body parts, on their own. */
const BODY = /^(?:knee|knees|shoulder|shoulders|back|neck|elbow|elbows|wrist|wrists|hip|hips|ankle|ankles|hamstring|hamstrings|calf|calves|quad|quads|chest|groin|foot|feet)$/i

/** Words that lead into a note and go with it: body parts, sides, and small linking words. */
const LEAD = /^(?:knee|knees|shoulder|shoulders|back|neck|elbow|elbows|wrist|wrists|hip|hips|ankle|ankles|hamstring|hamstrings|calf|calves|quad|quads|chest|groin|foot|feet|lower|upper|left|right|my|the|a|an|bit|little|slightly|very|really|quite|was|is|were|are|got|getting|and|but|so|still|kind|of)$/i

export interface Split {
  /** The part to read as a workout. */
  workout: string
  /** What was said about the body, or an empty string. Stays on the device. */
  note: string
}

/**
 * Splits one comma-separated part of the user's words into the workout and any note about the body.
 * "bench 4x8 @60 felt heavy" gives "bench 4x8 @60" and "felt heavy"; "shoulder twingy" is all note.
 * A body part on its own is not a note: "chest day" and "back and biceps" are workouts.
 */
export function splitNote(part: string): Split {
  const text = part.trim()
  const m = text.match(MARKER)
  if (m && m.index !== undefined) {
    // Words just before the marker belong to the note: "back was sore", "my left knee a bit tight".
    const words = text.slice(0, m.index).trim().split(/\s+/).filter(Boolean)
    while (words.length && LEAD.test(words[words.length - 1])) words.pop()
    const workout = words.join(' ')
    return { workout, note: text.slice(workout.length).trim() }
  }
  // Only a body part and small words, with nothing done: "left knee", "my lower back".
  const words = text.split(/\s+/).filter(Boolean)
  if (words.length && words.every((w) => LEAD.test(w)) && words.some((w) => BODY.test(w))) return { workout: '', note: text }
  return { workout: text, note: '' }
}

/** Removes every body note from a line before it may be sent to the cloud. */
export function scrubForCloud(text: string): string {
  return text
    .split(/[,;\n]+/)
    .map((p) => splitNote(p).workout)
    .filter(Boolean)
    .join(', ')
}
