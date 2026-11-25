import { describe, expect, it } from 'vitest'
import { findLift, isBodyweight } from './lifts'

describe('lifts done with the body', () => {
  it('knows glute bridges and bird dogs, so they are not renamed to something near', () => {
    expect(findLift('glute bridges').info).toMatchObject({ name: 'Glute bridge', group: 'legs' })
    expect(findLift('bird dog').info).toMatchObject({ name: 'Bird dog', group: 'core' })
    expect(isBodyweight('Glute bridge')).toBe(true)
    expect(isBodyweight('Bird dog')).toBe(true)
  })
})
