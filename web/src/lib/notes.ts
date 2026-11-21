// Body notes ride along in the same line as the workout: "bench 4x8 @60 felt heavy, shoulder twingy".
// They are health-adjacent, so they are split off here, kept on the device, and never sent to the cloud.

/** Words that start a note about the body or how it felt. Matched as whole words or word starts. */
const MARKERS = [
  'felt', 'feel', 'feeling', 'feels', 'sore', 'pain', 'painful', 'hurt', 'hurts', 'hurting', 'ache', 'aching', 'achy',
  'tight', 'twing', 'twinge', 'niggle', 'niggly', 'tweak', 'tweaked', 'injur', 'pulled', 'strain', 'strained', 'sprain',
  'tired', 'exhausted', 'knackered', 'dizzy', 'sick', 'ill', 'weigh', 'weighed', 'bodyweight is', 'slept',
]

const MARKER = new RegExp(`\\b(?:${MARKERS.join('|')})`, 'i')

/** Body parts: a clause that is only a body part and a feeling ("shoulder twingy") is a note. */
const BODY = /\b(?:knee|knees|shoulder|shoulders|back|lower back|neck|elbow|elbows|wrist|wrists|hip|hips|ankle|ankles|hamstring|hamstrings|calf|calves|quad|quads|chest|groin|foot|feet)\b/i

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
 */
export function splitNote(part: string): Split {
  const text = part.trim()
  const m = text.match(MARKER)
  if (m && m.index !== undefined) {
    // Words just before the marker belong to the note: "back was sore", "my left knee a bit tight".
    const words = text.slice(0, m.index).trim().split(/\s+/).filter(Boolean)
    while (words.length && LEAD.test(words[words.length - 1])) words.pop()
    const workout = words.join(' ')
    const note = text.slice(workout.length).trim()
    // What is left with no number in it and a body part is still a note, not a lift.
    if (!/\d/.test(workout) && BODY.test(workout)) return { workout: '', note: text }
    return { workout, note }
  }
  // A body part with no numbers in it is a note, not a lift: "left knee", "shoulder twingy".
  if (BODY.test(text) && !/\d/.test(text) && !/\b(?:press|raise|curl|row|squat|extension|fly|flies|deadlift)\b/i.test(text)) {
    return { workout: '', note: text }
  }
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
