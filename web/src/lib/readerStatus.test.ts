import { describe, expect, it } from 'vitest'
import { cloudProblemOf, readerState, STATE_TEXT } from './readerStatus'

describe('readerState', () => {
  it('prefers the device, and says when the cloud reads instead', () => {
    expect(readerState('available', true, null)).toBe('device')
    expect(readerState('downloading', true, null)).toBe('downloading')
    expect(readerState('unsupported', true, null)).toBe('cloud')
    expect(readerState('unavailable', true, null)).toBe('cloud')
  })
  it('keeps reading on the device when offline, and falls back to the rules without it', () => {
    expect(readerState('available', false, null)).toBe('offline-device')
    expect(readerState('unsupported', false, null)).toBe('offline-rules')
  })
  it('says when the free cloud allowance is used up, and what still works', () => {
    expect(readerState('available', true, 'quota')).toBe('quota-device')
    expect(readerState('downloadable', true, 'quota')).toBe('quota-rules')
  })
  it('only calls the app blocked when nothing else can read', () => {
    expect(readerState('unsupported', true, 'app-check')).toBe('blocked')
    expect(readerState('available', true, 'app-check')).toBe('device')
  })
  it('is the rules alone in a build with no Firebase', () => {
    expect(readerState('available', true, null, false)).toBe('rules')
  })
  it('has a line of text for every state', () => {
    for (const t of Object.values(STATE_TEXT)) expect(t.length).toBeGreaterThan(5)
  })
})

describe('cloudProblemOf, beyond quota words', () => {
  it('does not read the method name in a URL as a rate limit', () => {
    expect(cloudProblemOf(new Error('FirebaseError: [AI/fetch-error] Error fetching from https://firebasevertexai.googleapis.com/v1beta/projects/x/models/gemini:generateContent: [503 ] Service Unavailable'))).not.toBe('quota')
    expect(cloudProblemOf(new Error('[429 ] Resource has been exhausted (e.g. check quota).'))).toBe('quota')
    expect(cloudProblemOf(new Error('Rate limit exceeded'))).toBe('quota')
  })
})
