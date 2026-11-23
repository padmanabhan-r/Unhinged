import {
  deleteUser,
  getAuth,
  GoogleAuthProvider,
  linkWithPopup,
  reauthenticateWithPopup,
  signInAnonymously,
  signInWithCredential,
  signInWithPopup,
  signOut,
  type User,
} from 'firebase/auth'
import {
  collection,
  deleteDoc,
  disableNetwork,
  doc,
  enableNetwork,
  getDocs,
  getDocsFromServer,
  getFirestore,
  initializeFirestore,
  onSnapshot,
  persistentLocalCache,
  persistentMultipleTabManager,
  setDoc,
  waitForPendingWrites,
  writeBatch,
  type Firestore,
} from 'firebase/firestore'
import type { Change } from './backup'
import { firebaseApp, startAppCheck } from './firebase'

// The Firebase side of the cloud copy: anonymous sign-in and Firestore. Loaded only when a copy is turned on
// or a report is sent, so nobody who keeps everything on the device ever gets an id. Firestore keeps its own
// cache on the device: a record saved with no signal is queued there and sent when the connection returns,
// even after the app has been closed and opened again.

let db: Firestore | undefined

function store(): Firestore {
  const app = firebaseApp()
  if (!app) throw new Error('Firebase is not configured')
  startAppCheck()
  if (db) return db
  try {
    db = initializeFirestore(app, { localCache: persistentLocalCache({ tabManager: persistentMultipleTabManager() }) })
  } catch {
    // Already set up by an earlier copy of this module (a hot reload in development): use that one.
    db = getFirestore(app)
  }
  return db
}

let signingIn: Promise<string> | undefined

/** This device's id: anonymous, with no name, email or password. Signs in the first time it is needed. */
export function userId(): Promise<string> {
  const app = firebaseApp()
  if (!app) return Promise.reject(new Error('Firebase is not configured'))
  const auth = getAuth(app)
  signingIn ??= auth
    .authStateReady()
    .then(() => auth.currentUser ?? signInAnonymously(auth).then((c) => c.user))
    .then((u) => u.uid)
    .catch((e: unknown) => {
      signingIn = undefined
      throw e
    })
  return signingIn
}

/** Hands a change to Firestore. Offline, it is queued on the device and sent later; this does not wait for that. */
export async function push<T extends { id: string }>(kind: 'sessions' | 'suggestions' | 'plans', change: Change<T>): Promise<void> {
  const uid = await userId()
  const fs = store()
  for (const record of change.put) void setDoc(doc(fs, 'users', uid, kind, record.id), record).catch(() => undefined)
  for (const id of change.remove) void deleteDoc(doc(fs, 'users', uid, kind, id)).catch(() => undefined)
}

/** Sends a flag on something a model wrote. */
export async function sendReport(report: { id: string }): Promise<void> {
  const uid = await userId()
  await setDoc(doc(store(), 'users', uid, 'reports', report.id), report)
}

/** Resolves once everything handed over so far has reached the cloud. */
export async function settled(): Promise<void> {
  await waitForPendingWrites(store())
}

/**
 * How many of each kind of record the cloud copy holds: from the cloud, or from the cache on the device when
 * offline. With `fromServer` it only ever answers from the cloud, and fails when it cannot be reached.
 */
export async function counts(fromServer = false): Promise<{ sessions: number; suggestions: number }> {
  const uid = await userId()
  const fs = store()
  const read = fromServer ? getDocsFromServer : getDocs
  const [a, b] = await Promise.all([read(collection(fs, 'users', uid, 'sessions')), read(collection(fs, 'users', uid, 'suggestions'))])
  return { sessions: a.size, suggestions: b.size }
}

/** Cuts Firestore off from the network and puts it back: for checking the offline queue by hand in development. */
export const network = { off: () => disableNetwork(store()), on: () => enableNetwork(store()) }

/** Deletes the whole cloud copy, reports included, and the anonymous id with it. Needs a connection. */
export async function erase(): Promise<void> {
  const app = firebaseApp()
  if (!app) return
  const uid = await userId()
  const fs = store()
  for (const kind of ['sessions', 'suggestions', 'plans', 'reports']) {
    const all = await getDocs(collection(fs, 'users', uid, kind))
    for (let i = 0; i < all.docs.length; i += 400) {
      const batch = writeBatch(fs)
      for (const d of all.docs.slice(i, i + 400)) batch.delete(d.ref)
      await batch.commit()
    }
  }
  const user = getAuth(app).currentUser
  if (user) await deleteUser(user).catch(() => undefined)
  signingIn = undefined
}

/* --------------------------------------------------------------- the account */

/** Who is signed in, as shown in Settings. */
export interface Account {
  uid: string
  name: string
  email: string
}

const google = () => {
  const p = new GoogleAuthProvider()
  p.setCustomParameters({ prompt: 'select_account' })
  return p
}

function accountOf(user: User): Account {
  const g = user.providerData.find((p) => p.providerId === 'google.com')
  return { uid: user.uid, name: g?.displayName ?? user.displayName ?? '', email: g?.email ?? user.email ?? '' }
}

/** The signed-in Google account, if there is one (an anonymous id is not an account). */
export async function currentAccount(): Promise<Account | null> {
  const app = firebaseApp()
  if (!app) return null
  const auth = getAuth(app)
  await auth.authStateReady()
  const u = auth.currentUser
  return u && !u.isAnonymous ? accountOf(u) : null
}

/** Deletes everything kept under an id: sessions, suggested sessions, plans and reports. */
async function eraseData(uid: string): Promise<void> {
  const fs = store()
  for (const kind of ['sessions', 'suggestions', 'plans', 'reports']) {
    const all = await getDocs(collection(fs, 'users', uid, kind))
    for (let i = 0; i < all.docs.length; i += 400) {
      const batch = writeBatch(fs)
      for (const d of all.docs.slice(i, i + 400)) batch.delete(d.ref)
      await batch.commit()
    }
  }
}

/**
 * Signs in with Google in a popup. Someone with the old anonymous cloud copy keeps their id and its records.
 * If that Google account is already in use (signed in on another device first), the anonymous copy is erased
 * and the account is used; this device's log then joins it on the first sync. Resolves null when the popup
 * was closed without signing in.
 */
export async function signInWithGoogle(): Promise<Account | null> {
  const app = firebaseApp()
  if (!app) throw new Error('Firebase is not configured')
  const auth = getAuth(app)
  await auth.authStateReady()
  const was = auth.currentUser
  try {
    let user: User
    if (was?.isAnonymous) {
      try {
        user = (await linkWithPopup(was, google())).user
      } catch (e) {
        const credential = GoogleAuthProvider.credentialFromError(e as never)
        if ((e as { code?: string }).code !== 'auth/credential-already-in-use' || !credential) throw e
        await eraseData(was.uid).catch(() => undefined)
        await deleteUser(was).catch(() => undefined)
        user = (await signInWithCredential(auth, credential)).user
      }
    } else user = (await signInWithPopup(auth, google())).user
    signingIn = Promise.resolve(user.uid)
    return accountOf(user)
  } catch (e) {
    const code = (e as { code?: string }).code ?? ''
    if (code === 'auth/popup-closed-by-user' || code === 'auth/cancelled-popup-request') return null
    throw e
  }
}

/** Signs out. The log on this device is not touched. */
export async function signOutAccount(): Promise<void> {
  const app = firebaseApp()
  if (!app) return
  await signOut(getAuth(app))
  signingIn = undefined
}

/**
 * Deletes the account and everything kept in it. Firebase asks for a recent sign-in before an account can be
 * deleted, so someone who signed in more than a few minutes ago confirms with Google first.
 */
export async function deleteAccount(): Promise<void> {
  const app = firebaseApp()
  if (!app) return
  const auth = getAuth(app)
  await auth.authStateReady()
  const user = auth.currentUser
  if (!user || user.isAnonymous) return
  const last = Date.parse(user.metadata.lastSignInTime ?? '')
  if (!(Date.now() - last < 4 * 60_000)) await reauthenticateWithPopup(user, google())
  await eraseData(user.uid)
  await deleteUser(user)
  signingIn = undefined
}

/**
 * Calls `fn` with every record of one kind in the account, now and whenever they change (from the cache on the
 * device first, then from the cloud). Returns a function that stops listening.
 */
export async function listen<T>(
  kind: 'sessions' | 'suggestions' | 'plans',
  fn: (records: T[], fromCache: boolean) => void,
  failed: () => void,
): Promise<() => void> {
  const uid = await userId()
  return onSnapshot(
    collection(store(), 'users', uid, kind),
    { includeMetadataChanges: true },
    (snap) => fn(snap.docs.map((d) => d.data() as T), snap.metadata.fromCache),
    () => failed(),
  )
}
