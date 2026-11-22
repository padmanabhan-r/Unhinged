import { readFileSync } from 'node:fs'
import { assertFails, assertSucceeds, initializeTestEnvironment, type RulesTestEnvironment } from '@firebase/rules-unit-testing'
import { deleteDoc, doc, getDoc, getDocs, collection, setDoc, updateDoc } from 'firebase/firestore'
import { afterAll, beforeAll, beforeEach, describe, it } from 'vitest'

// Runs against the Firestore emulator: `npm run test:rules`.

let env: RulesTestEnvironment

beforeAll(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-unhinged',
    firestore: { rules: readFileSync('../firestore.rules', 'utf8'), host: '127.0.0.1', port: 8085 },
  })
})
afterAll(() => env.cleanup())
beforeEach(() => env.clearFirestore())

const session = (id: string) => ({
  id,
  at: '2026-11-22T10:00:00.000Z',
  words: 'bench 4x8 @60',
  line: 'strength',
  stations: [{ source: 'bench 4x8 @60', name: 'Bench press', group: 'push', sets: 4, reps: 8, seconds: null, kg: 60, guess: [] }],
  classes: [],
  readBy: 'rules',
})

const report = (id: string) => ({ id, at: '2026-11-22T10:00:00.000Z', kind: 'reading', reason: 'wrong', input: 'bench four by eight', output: 'Bench press 4 × 8', served: 'cloud' })

const asha = () => env.authenticatedContext('asha').firestore()
const ben = () => env.authenticatedContext('ben').firestore()
const nobody = () => env.unauthenticatedContext().firestore()

describe('a person’s own records', () => {
  it('can be written, read, changed and deleted by them', async () => {
    const ref = doc(asha(), 'users/asha/sessions/s1')
    await assertSucceeds(setDoc(ref, session('s1')))
    await assertSucceeds(getDoc(ref))
    await assertSucceeds(updateDoc(ref, { words: 'bench 4x8 @62.5' }))
    await assertSucceeds(getDocs(collection(asha(), 'users/asha/sessions')))
    await assertSucceeds(deleteDoc(ref))
  })

  it('cannot be read or written by anyone else', async () => {
    await setDoc(doc(asha(), 'users/asha/sessions/s1'), session('s1'))
    await assertFails(getDoc(doc(ben(), 'users/asha/sessions/s1')))
    await assertFails(getDocs(collection(ben(), 'users/asha/sessions')))
    await assertFails(setDoc(doc(ben(), 'users/asha/sessions/s2'), session('s2')))
    await assertFails(deleteDoc(doc(ben(), 'users/asha/sessions/s1')))
  })

  it('cannot be read or written without signing in', async () => {
    await setDoc(doc(asha(), 'users/asha/sessions/s1'), session('s1'))
    await assertFails(getDoc(doc(nobody(), 'users/asha/sessions/s1')))
    await assertFails(setDoc(doc(nobody(), 'users/asha/sessions/s2'), session('s2')))
  })

  it('must be in shape: its own id, a known line, and not oversized', async () => {
    const db = asha()
    await assertFails(setDoc(doc(db, 'users/asha/sessions/s1'), session('other')))
    await assertFails(setDoc(doc(db, 'users/asha/sessions/s1'), { ...session('s1'), line: 'napping' }))
    await assertFails(setDoc(doc(db, 'users/asha/sessions/s1'), { ...session('s1'), words: 'x'.repeat(2001) }))
    await assertFails(setDoc(doc(db, 'users/asha/sessions/s1'), { ...session('s1'), stations: 'none' }))
    await assertFails(setDoc(doc(db, 'users/asha/sessions/s1'), { id: 's1' }))
  })

  it('covers suggested sessions and imported plans the same way', async () => {
    const db = asha()
    await assertSucceeds(setDoc(doc(db, 'users/asha/suggestions/g1'), { id: 'g1', at: '2026-11-22T10:00:00.000Z', forDay: '2026-11-23', servedBy: 'cloud', line: 'strength', lifts: [], why: 'Legs have rested longest.' }))
    await assertSucceeds(setDoc(doc(db, 'users/asha/plans/p1'), { id: 'p1', at: '2026-11-22T10:00:00.000Z', title: 'Push pull legs', from: 'photo', days: [] }))
    await assertFails(getDoc(doc(ben(), 'users/asha/suggestions/g1')))
    await assertFails(getDoc(doc(ben(), 'users/asha/plans/p1')))
  })
})

describe('a report on something a model wrote', () => {
  it('can be sent once by the person, and read back by them', async () => {
    const ref = doc(asha(), 'users/asha/reports/r1')
    await assertSucceeds(setDoc(ref, report('r1')))
    await assertSucceeds(getDoc(ref))
  })

  it('cannot be changed, or sent or erased for someone else', async () => {
    const ref = doc(asha(), 'users/asha/reports/r1')
    await setDoc(ref, report('r1'))
    await assertFails(updateDoc(ref, { reason: 'inappropriate' }))
    await assertFails(setDoc(doc(ben(), 'users/asha/reports/r2'), report('r2')))
    await assertFails(getDoc(doc(ben(), 'users/asha/reports/r1')))
    await assertFails(deleteDoc(doc(ben(), 'users/asha/reports/r1')))
  })

  it('can be erased by the person who sent it', async () => {
    const ref = doc(asha(), 'users/asha/reports/r1')
    await setDoc(ref, report('r1'))
    await assertSucceeds(deleteDoc(ref))
  })

  it('must give a known kind and reason', async () => {
    await assertFails(setDoc(doc(asha(), 'users/asha/reports/r1'), { ...report('r1'), reason: 'boring' }))
    await assertFails(setDoc(doc(asha(), 'users/asha/reports/r1'), { ...report('r1'), kind: 'weather' }))
  })
})

describe('everything else', () => {
  it('has no place for a note about the body, even for its owner', async () => {
    const note = { id: 'n1', at: '2026-11-22T10:00:00.000Z', words: 'left knee twingy', niggles: [] }
    await assertFails(setDoc(doc(asha(), 'users/asha/bodyNotes/n1'), note))
    await assertFails(setDoc(doc(asha(), 'users/asha/private/n1'), note))
    await assertFails(getDocs(collection(asha(), 'users/asha/bodyNotes')))
  })

  it('does not exist: no other path can be read or written', async () => {
    await assertFails(setDoc(doc(asha(), 'users/asha'), { name: 'Asha' }))
    await assertFails(getDoc(doc(asha(), 'users/asha')))
    await assertFails(setDoc(doc(asha(), 'settings/app'), { open: true }))
    await assertFails(getDocs(collection(asha(), 'users')))
  })
})
