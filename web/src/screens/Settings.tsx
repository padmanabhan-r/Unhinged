import { useEffect, useState } from 'react'
import { ask, deviceStatus, prepareDevice, type Answer, type DeviceStatus } from '../lib/ai'
import { firebaseConfigured } from '../lib/firebase'
import { useSettingsInfo, type Mode } from '../lib/settings'
import { setShowWhere, useShowWhere } from '../lib/showWhere'
import { chooseWeightUnit, useWeightUnit } from '../lib/units'
import { useAccount, useBackup, type AccountInfo, type BackupState } from '../lib/sync'
import type { Session } from '../lib/model'
import { ReaderCheck } from './ReaderCheck'

const LINE = 'bench 4x8 @60'
const PROMPT = `A gym-goer typed "${LINE}". In one short sentence, say what they did.`

const STATUS: Record<DeviceStatus, string> = {
  available: 'Ready on this device',
  downloadable: 'Supported here, not downloaded yet',
  downloading: 'Downloading',
  unavailable: 'This machine cannot run it',
  unsupported: 'Not in this browser',
}

const FIRST: Record<Mode, string> = {
  prefer_on_device: 'On this device first',
  only_on_device: 'On this device only',
  prefer_in_cloud: 'In the cloud first',
  only_in_cloud: 'In the cloud only',
}

const COPY: Record<BackupState, string> = {
  unavailable: 'Not set up in this build',
  off: 'Off',
  copying: 'On, copying',
  copied: 'On, up to date',
  waiting: 'On, waiting for a connection',
  erasing: 'Erasing',
  error: 'On, could not reach the cloud',
}

/** How long ago the log was last in step with the account, in words. */
function syncLine(a: AccountInfo, now: number): string {
  const count = `${a.sessions} ${a.sessions === 1 ? 'session' : 'sessions'}`
  if (a.sync === 'waiting') return `Waiting for a connection · ${count}`
  if (a.sync === 'error') return 'Could not sync. It will try again.'
  if (a.sync === 'syncing' || a.syncedAt === null) return `Syncing · ${count}`
  const min = Math.floor((now - a.syncedAt) / 60_000)
  return `Synced ${min < 1 ? 'just now' : min < 60 ? `${min} min ago` : `at ${clock(a.syncedAt)}`} · ${count}`
}

/** Signing in, who is signed in, and how the sync is going. */
function AccountBlock({ onSignIn, onSignOut, onDelete }: { onSignIn: () => void; onSignOut: () => void; onDelete: () => void }) {
  const a = useAccount()
  const [confirm, setConfirm] = useState(false)
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    const t = setInterval(() => setNow(Date.now()), 30_000)
    return () => clearInterval(t)
  }, [])
  if (a.state === 'unavailable') return null
  const signedIn = a.state === 'in' || a.state === 'deleting'
  return (
    <section className="account" aria-label="Account">
      <h3 className="aclabel">Account</h3>
      {signedIn ? (
        <>
          <div className="who">
            <span className="avatar" aria-hidden="true">
              {(a.name || a.email || '?').trim().charAt(0).toUpperCase()}
            </span>
            <div>
              <b>{a.name || a.email}</b>
              {a.name && <span>{a.email}</span>}
            </div>
          </div>
          <p className={`syncline ${a.sync}`} role="status">
            <i aria-hidden="true" />
            {syncLine(a, now)}
          </p>
          {confirm ? (
            <div className="confirm" role="alertdialog" aria-labelledby="del-title" aria-describedby="del-body">
              <h4 id="del-title">Delete your account?</h4>
              <p id="del-body">This deletes your account and everything kept in it. The log on this device stays.</p>
              <div className="confirmacts">
                <button className="btn danger" disabled={a.state === 'deleting'} onClick={onDelete}>
                  {a.state === 'deleting' ? 'Deleting' : 'Delete account'}
                </button>
                <button className="btn" disabled={a.state === 'deleting'} onClick={() => setConfirm(false)}>
                  Cancel
                </button>
              </div>
            </div>
          ) : (
            <div className="accountacts">
              <button className="change" onClick={onSignOut}>
                Sign out
              </button>
              <button className="change" onClick={() => setConfirm(true)}>
                Delete my account
              </button>
            </div>
          )}
        </>
      ) : (
        <>
          <p className="acnote">Sign in to keep your log on your phone and on the web.</p>
          <button className="btn yes wide" disabled={a.state === 'signing-in'} onClick={onSignIn}>
            {a.state === 'signing-in' ? 'Signing in' : 'Continue with Google'}
          </button>
        </>
      )}
      {a.error && (
        <p className="acerror" role="alert">
          {a.error}
        </p>
      )}
    </section>
  )
}

const clock = (ms: number) => new Date(ms).toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' })

/** Rows of a label above its value: they stay readable at any text size. */
function Rows({ rows }: { rows: Array<[string, string]> }) {
  return (
    <dl className="acrows">
      {rows.map(([label, value]) => (
        <div key={label}>
          <dt>{label}</dt>
          <dd>{value}</dd>
        </div>
      ))}
    </dl>
  )
}

/**
 * What a person needs: where their data is kept, the cloud copy, and the terms. How the reading works (models,
 * modes, Remote Config and a one-tap check) is folded away under Developer details at the bottom.
 */
export function Settings({
  onClose,
  onBackupErase,
  onTour,
  onSignIn,
  onSignOut,
  onDelete,
  sessions = [],
}: {
  /** The log, for checking the reader under Developer details. */
  sessions?: Session[]
  onClose: () => void
  onBackupErase?: () => void
  /** Opens the tour again, over the current screen. */
  onTour?: () => void
  onSignIn: () => void
  onSignOut: () => void
  onDelete: () => void
}) {
  const backup = useBackup()
  const account = useAccount()
  const [dev, setDev] = useState(false)
  const unit = useWeightUnit()
  const copy = COPY[backup.state] + (backup.sessions !== null && backup.state !== 'off' ? `, ${backup.sessions} ${backup.sessions === 1 ? 'session' : 'sessions'}` : '')

  return (
    <main className="page aicheck">
      <div className="acbar">
        <h2>Settings</h2>
        <button className="change" onClick={onClose}>
          Close
        </button>
      </div>

      <AccountBlock onSignIn={onSignIn} onSignOut={onSignOut} onDelete={onDelete} />

      <h3 className="aclabel">Your data</h3>
      <Rows
        rows={[
          ['Your log', account.state === 'in' ? 'On this device and in your account' : 'On this device'],
          ['Notes about your body', 'This device only, never sent'],
        ]}
      />
      {account.state !== 'in' && backup.state !== 'off' && backup.state !== 'unavailable' && onBackupErase && (
        <>
          <p className="acnote">An older anonymous cloud copy is on: {copy}.</p>
          <button className="btn wide" disabled={backup.state === 'erasing'} onClick={onBackupErase}>
            {backup.state === 'erasing' ? 'Erasing the cloud copy' : 'Stop and erase the cloud copy'}
          </button>
        </>
      )}

      <h3 className="aclabel">Units</h3>
      <label className="devswitch">
        <span>
          Weights in pounds
          <small>{unit === 'lb' ? 'A number typed with no unit is read as pounds. Type kg to log kilograms.' : 'A number typed with no unit is read as kilograms. Type lb to log pounds.'}</small>
        </span>
        <input type="checkbox" role="switch" checked={unit === 'lb'} onChange={(e) => chooseWeightUnit(e.target.checked ? 'lb' : 'kg')} />
      </label>

      <h3 className="aclabel">About</h3>
      <p className="acfoot">For adults (18+). Unhinged keeps a log of what you tell it and does not give medical advice.</p>
      <p className="acfoot">
        <a href="/privacy">Privacy policy</a>
        <span className="acversion">Version {__APP_VERSION__}</span>
      </p>
      {onTour && (
        <button className="change tourlink" onClick={onTour}>
          Show the tour again
        </button>
      )}

      <button className="change devtoggle" aria-expanded={dev} onClick={() => setDev((v) => !v)}>
        Developer details
      </button>
      {dev && <DeveloperDetails sessions={sessions} />}
    </main>
  )
}

/** Where the reading happens, and a one-tap check through Firebase AI Logic with a badge saying which path answered. */
function DeveloperDetails({ sessions }: { sessions: Session[] }) {
  const [status, setStatus] = useState<DeviceStatus | null>(null)
  const [progress, setProgress] = useState<number | null>(null)
  const [answer, setAnswer] = useState<Answer | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const { settings, remote, fetchedAt } = useSettingsInfo()
  const showWhere = useShowWhere()

  useEffect(() => {
    void deviceStatus().then(setStatus)
  }, [])

  // While the model downloads, keep the status line true; Chrome does not always report progress.
  useEffect(() => {
    if (status !== 'downloading') return
    const t = setInterval(() => void deviceStatus().then(setStatus), 3000)
    return () => clearInterval(t)
  }, [status])

  const run = async () => {
    setBusy(true)
    setError(null)
    // A tap is the only moment Chrome lets a page start the on-device model. The download runs in the
    // background; the question is asked at once and answered by the cloud until the device is ready.
    if (status === 'downloadable' || status === 'downloading') {
      setStatus('downloading')
      void prepareDevice((f) => setProgress(f))
        .then(() => deviceStatus().then(setStatus))
        .catch(() => deviceStatus().then(setStatus))
        .finally(() => setProgress(null))
    } else if (status === 'available') {
      await prepareDevice().catch(() => undefined)
    }
    try {
      setAnswer(await ask(PROMPT))
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="devdetails" aria-label="Developer details">
      <label className="devswitch">
        <span>
          Show where each answer was made
          <small>On this device or in the cloud, on every reading, summary and session</small>
        </span>
        <input type="checkbox" role="switch" checked={showWhere} onChange={(e) => setShowWhere(e.target.checked)} />
      </label>
      <Rows
        rows={[
          ['On this device', status ? STATUS[status] : 'Checking'],
          ['In the cloud', firebaseConfigured ? settings.cloudModel : 'Not set up in this build'],
          ['Words are read', FIRST[settings.readingMode]],
          ['Tomorrow is written', FIRST[settings.planMode]],
          ['These settings', remote ? `From Firebase Remote Config${fetchedAt ? `, fetched ${clock(fetchedAt)}` : ''}` : 'Built in'],
        ]}
      />

      {status === 'downloading' && (progress === null || progress >= 1) && (
        <p className="acnote">Downloading the on-device model in the background. Until it is ready, the cloud answers.</p>
      )}
      {progress !== null && progress > 0 && progress < 1 && (
        <div className="acprog" role="progressbar" aria-valuenow={Math.round(progress * 100)} aria-valuemin={0} aria-valuemax={100} aria-label="Downloading the on-device model">
          <i style={{ width: `${Math.max(2, progress * 100)}%` }} />
          <span>Downloading the on-device model, {Math.round(progress * 100)}%</span>
        </div>
      )}

      <button className="btn yes wide" disabled={busy || !firebaseConfigured} onClick={run}>
        {busy ? 'Asking' : `Try it: read "${LINE}"`}
      </button>

      {answer && (
        <div className="acanswer" role="status">
          <span className={`served ${answer.served}`}>{answer.served === 'on-device' ? 'Read on this device' : 'Read in the cloud'}</span>
          <p>{answer.text}</p>
          <small>{answer.ms} ms</small>
        </div>
      )}
      {error && (
        <p className="acerror" role="alert">
          {error}
        </p>
      )}

      {firebaseConfigured && <ReaderCheck sessions={sessions} device={status} />}
    </section>
  )
}
