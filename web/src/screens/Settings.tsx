import { useEffect, useState } from 'react'
import { ask, deviceStatus, prepareDevice, type Answer, type DeviceStatus } from '../lib/ai'
import { firebaseConfigured } from '../lib/firebase'
import { useSettingsInfo, type Mode } from '../lib/settings'
import { setShowWhere, useShowWhere } from '../lib/showWhere'
import { useBackup, type BackupState } from '../lib/sync'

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
export function Settings({ onClose, onBackupOn, onBackupErase }: { onClose: () => void; onBackupOn?: () => void; onBackupErase?: () => void }) {
  const backup = useBackup()
  const [dev, setDev] = useState(false)
  const copy = COPY[backup.state] + (backup.sessions !== null && backup.state !== 'off' ? `, ${backup.sessions} ${backup.sessions === 1 ? 'session' : 'sessions'}` : '')

  return (
    <main className="page aicheck">
      <div className="acbar">
        <h2>Settings</h2>
        <button className="change" onClick={onClose}>
          Close
        </button>
      </div>

      <h3 className="aclabel">Your data</h3>
      <Rows
        rows={[
          ['Your log', 'On this device'],
          ['Notes about your body', 'This device only, never sent'],
          ['Cloud copy', copy],
        ]}
      />
      {backup.state === 'off' && onBackupOn && (
        <>
          <p className="acnote">A private backup of your sessions under an anonymous ID. Notes about your body are never copied.</p>
          <button className="btn wide" onClick={onBackupOn}>
            Keep a cloud copy
          </button>
        </>
      )}
      {backup.state !== 'off' && backup.state !== 'unavailable' && onBackupErase && (
        <button className="btn wide" disabled={backup.state === 'erasing'} onClick={onBackupErase}>
          {backup.state === 'erasing' ? 'Erasing the cloud copy' : 'Stop and erase the cloud copy'}
        </button>
      )}

      <h3 className="aclabel">About</h3>
      <p className="acfoot">For adults (18+). Unhinged keeps a log of what you tell it and does not give medical advice.</p>
      <p className="acfoot">
        <a href="/privacy">Privacy policy</a>
        <span className="acversion">Version {__APP_VERSION__}</span>
      </p>

      <button className="change devtoggle" aria-expanded={dev} onClick={() => setDev((v) => !v)}>
        Developer details
      </button>
      {dev && <DeveloperDetails />}
    </main>
  )
}

/** Where the reading happens, and a one-tap check through Firebase AI Logic with a badge saying which path answered. */
function DeveloperDetails() {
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
    </section>
  )
}
