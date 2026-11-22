import { InferenceMode } from 'firebase/ai'
import { afterEach, describe, expect, it } from 'vitest'
import template from '../../../remoteconfig.template.json'
import { readingPrompt } from './modelReader'
import { applySettings, DEFAULTS, KEYS, MODES, readingTag, resetSettings, settings, settingsFrom, toRaw } from './settings'

afterEach(resetSettings)

describe('settings from Remote Config', () => {
  it('uses the built-in values when nothing arrives', () => {
    expect(settingsFrom({})).toEqual(DEFAULTS)
    expect(settingsFrom(toRaw(DEFAULTS))).toEqual(DEFAULTS)
  })

  it('takes a value that fits', () => {
    const s = settingsFrom({ cloud_model: 'gemini-3.8-flash', reading_mode: 'only_in_cloud', plan_mode: 'only_on_device', cloud_calls_per_day: '12' })
    expect(s.cloudModel).toBe('gemini-3.8-flash')
    expect(s.readingMode).toBe('only_in_cloud')
    expect(s.planMode).toBe('only_on_device')
    expect(s.cloudCallsPerDay).toBe(12)
  })

  it('ignores a value that does not fit, one setting at a time', () => {
    const s = settingsFrom({ cloud_model: 'some other model', reading_mode: 'cloud please', reading_instructions: 'too short', cloud_calls_per_day: '-3', plan_mode: 'only_in_cloud' })
    expect(s.cloudModel).toBe(DEFAULTS.cloudModel)
    expect(s.readingMode).toBe(DEFAULTS.readingMode)
    expect(s.readingInstructions).toBe(DEFAULTS.readingInstructions)
    expect(s.cloudCallsPerDay).toBe(DEFAULTS.cloudCallsPerDay)
    expect(s.planMode).toBe('only_in_cloud')
    expect(settingsFrom({ cloud_calls_per_day: '' }).cloudCallsPerDay).toBe(DEFAULTS.cloudCallsPerDay)
    expect(settingsFrom({ cloud_calls_per_day: '9999' }).cloudCallsPerDay).toBe(DEFAULTS.cloudCallsPerDay)
    expect(settingsFrom({ cloud_calls_per_day: '0' }).cloudCallsPerDay).toBe(0)
  })

  it('changes the prompt when the instructions change, and the tag that keeps old readings apart', () => {
    const before = readingTag(settings())
    const instructions = 'Read this gym log entry into JSON. Answer in kilograms only, whatever is written.'
    applySettings({ ...toRaw(DEFAULTS), reading_instructions: instructions }, true, 1)
    expect(readingPrompt('bench 4x8', settings().readingInstructions).startsWith(instructions)).toBe(true)
    expect(readingTag(settings())).not.toBe(before)
  })

  it('names the same modes as Firebase AI Logic', () => {
    expect([...MODES].sort()).toEqual(Object.values(InferenceMode).sort())
  })

  it('has the same defaults as the template published to Remote Config', () => {
    const published = Object.fromEntries(Object.entries(template.parameters).map(([k, p]) => [k, p.defaultValue.value]))
    expect(published).toEqual(toRaw(DEFAULTS))
    expect(Object.keys(published).sort()).toEqual(Object.values(KEYS).sort())
  })
})
