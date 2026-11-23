import { describe, expect, it } from 'vitest'
import { fingerprint } from './backup'
import { merge } from './merge'
import { wiped } from './sync'

type R = { id: string; at: string; changedAt?: string; words: string }
const rec = (id: string, words: string, changedAt?: string): R => ({ id, at: '2026-11-20T10:00:00.000Z', words, ...(changedAt ? { changedAt } : {}) })
const fp = fingerprint

describe('merge', () => {
  it('leaves records that match on both sides alone', () => {
    const a = rec('a', 'bench 4x8 @60')
    const m = merge([a], [a], {})
    expect(m.here).toEqual({ put: [], remove: [] })
    expect(m.there).toEqual({ put: [], remove: [] })
    expect(m.base).toEqual({ a: fp(a) })
  })

  it('takes a record changed in the account', () => {
    const old = rec('a', 'bench 4x8 @60')
    const changed = rec('a', 'bench 4x8 @62.5', '2026-11-21T10:00:00.000Z')
    const m = merge([old], [changed], { a: fp(old) })
    expect(m.here.put).toEqual([changed])
    expect(m.there.put).toEqual([])
    expect(m.base.a).toBe(fp(changed))
  })

  it('sends a record changed on this device', () => {
    const old = rec('a', 'bench 4x8 @60')
    const changed = rec('a', 'bench 4x8 @62.5', '2026-11-21T10:00:00.000Z')
    const m = merge([changed], [old], { a: fp(old) })
    expect(m.there.put).toEqual([changed])
    expect(m.here.put).toEqual([])
    expect(m.base.a).toBe(fp(changed))
  })

  it('settles a record changed on both sides by the later change', () => {
    const old = rec('a', 'bench 4x8 @60')
    const mine = rec('a', 'bench 4x8 @62.5', '2026-11-21T10:00:00.000Z')
    const theirs = rec('a', 'bench 5x5 @65', '2026-11-21T11:00:00.000Z')
    expect(merge([mine], [theirs], { a: fp(old) }).here.put).toEqual([theirs])
    expect(merge([theirs], [mine], { a: fp(old) }).there.put).toEqual([theirs])
  })

  it('keeps this device on a tie, and when there is no base', () => {
    const mine = rec('a', 'bench 4x8 @62.5', '2026-11-21T10:00:00.000Z')
    const theirs = rec('a', 'bench 5x5 @65', '2026-11-21T10:00:00.000Z')
    expect(merge([mine], [theirs], {}).there.put).toEqual([mine])
  })

  it('deletes here what was deleted on another device', () => {
    const a = rec('a', 'bench 4x8 @60')
    const m = merge([a], [], { a: fp(a) })
    expect(m.here.remove).toEqual(['a'])
    expect(m.base).toEqual({})
  })

  it('sends a record that is new on this device', () => {
    const a = rec('a', 'bench 4x8 @60')
    const m = merge([a], [], {})
    expect(m.there.put).toEqual([a])
    expect(m.base.a).toBe(fp(a))
  })

  it('deletes in the account what was deleted on this device', () => {
    const a = rec('a', 'bench 4x8 @60')
    const m = merge([], [a], { a: fp(a) })
    expect(m.there.remove).toEqual(['a'])
    expect(m.base).toEqual({})
  })

  it('adds here a record that is new in the account', () => {
    const a = rec('a', 'bench 4x8 @60')
    const m = merge([], [a], {})
    expect(m.here.put).toEqual([a])
    expect(m.base.a).toBe(fp(a))
  })

  it('forgets base entries for records that are gone from both sides', () => {
    expect(merge([], [], { a: 'x' }).base).toEqual({})
  })

  it('keeps the union on a first sign-in with different logs on each side', () => {
    const phone = [rec('p1', 'ran 5k'), rec('both', 'badminton 1 hr')]
    const web = [rec('w1', 'yoga 30 min'), rec('both', 'badminton 1 hr')]
    const m = merge(phone, web, {})
    expect(m.there.put.map((r) => r.id)).toEqual(['p1'])
    expect(m.here.put.map((r) => r.id)).toEqual(['w1'])
    expect(Object.keys(m.base).sort()).toEqual(['both', 'p1', 'w1'])
  })

  it('compares the cloud form of records on this device', () => {
    const local = rec('a', 'bench 4x8 @60, left knee twingy')
    const cloud = rec('a', 'bench 4x8 @60')
    const scrub = (r: R): R => ({ ...r, words: r.words.split(',')[0] })
    const m = merge([local], [cloud], {}, scrub)
    expect(m.here.put).toEqual([])
    expect(m.there.put).toEqual([])
  })

  it('settles: a second merge after applying the first has nothing to do', () => {
    const phone = [rec('p1', 'ran 5k'), rec('gone', 'old')]
    const web = [rec('w1', 'yoga 30 min')]
    const base = { gone: fp(rec('gone', 'old')) }
    const m = merge(phone, web, base)
    const here = phone.filter((r) => !m.here.remove.includes(r.id)).concat(m.here.put)
    const there = web.concat(m.there.put).filter((r) => !m.there.remove.includes(r.id))
    const again = merge(here, there, m.base)
    expect(again.here).toEqual({ put: [], remove: [] })
    expect(again.there).toEqual({ put: [], remove: [] })
  })
  it('treats an account that suddenly holds nothing as wiped elsewhere, not as deletions', () => {
    expect(wiped(0, 3)).toBe(true)
    expect(wiped(0, 2)).toBe(false)
    expect(wiped(1, 30)).toBe(false)
  })
})
