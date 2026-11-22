import { useEffect, useState } from 'react'
import { ask, deviceStatus, prepareDevice, type Answer, type DeviceStatus } from '../lib/ai'
import { firebaseConfigured } from '../lib/firebase'
import { useSettingsInfo, type Mode } from '../lib/settings'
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

/**
 * Where the reading happens, and a one-tap check. Shows whether this browser can read on the device,
 * starts the one-time model download when the person asks for it, and runs one prompt through
 * Firebase AI Logic with a badge saying which path answered.
 */
export function AiCheck({ onClose, onBackupOn, onBackupErase }: { onClose: () => void; onBackupOn?: () => void; onBackupErase?: () => void }) {
  const [status, setStatus] = useState<DeviceStatus | null>(null)
  const [progress, setProgress] = useState<number | null>(null)
  const [answer, setAnswer] = useState<Answer | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const { settings, remote, fetchedAt } = useSettingsInfo()
  const backup = useBackup()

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
    <main className="page aicheck">
      <div className="acbar">
        <h2>Where the reading happens</h2>
        <button className="change" onClick={onClose}>
          Close
        </button>
      </div>
      <p className="acintro">
        Your words are read on this device when it can, so it is instant, private and works with no signal. When it
        cannot, they go to the cloud. Every answer says which.
      </p>

      <dl className="acrows">
        <div>
          <dt>On this device</dt>
          <dd>{status ? STATUS[status] : 'Checking'}</dd>
        </div>
        <div>
          <dt>In the cloud</dt>
          <dd>{firebaseConfigured ? settings.cloudModel : 'Not set up in this build'}</dd>
        </div>
        <div>
          <dt>Your words are read</dt>
          <dd>{FIRST[settings.readingMode]}</dd>
        </div>
        <div>
          <dt>Tomorrow is written</dt>
          <dd>{FIRST[settings.planMode]}</dd>
        </div>
        <div>
          <dt>These settings</dt>
          <dd>{remote ? `From Firebase Remote Config${fetchedAt ? `, fetched ${clock(fetchedAt)}` : ''}` : 'Built in'}</dd>
        </div>
      </dl>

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
          <span className={`served ${answer.served}`}>
            {answer.served === 'on-device' ? 'Read on this device' : 'Read in the cloud'}
          </span>
          <p>{answer.text}</p>
          <small>{answer.ms} ms</small>
        </div>
      )}
      {error && (
        <p className="acerror" role="alert">
          {error}
        </p>
      )}

      <h2 className="achead">Where your log is kept</h2>
      <dl className="acrows">
        <div>
          <dt>On this device</dt>
          <dd>Always</dd>
        </div>
        <div>
          <dt>Notes about your body</dt>
          <dd>This device only</dd>
        </div>
        <div>
          <dt>Cloud copy</dt>
          <dd>
            {COPY[backup.state]}
            {backup.sessions !== null && backup.state !== 'off' ? `, ${backup.sessions} ${backup.sessions === 1 ? 'session' : 'sessions'}` : ''}
          </dd>
        </div>
      </dl>
      {backup.state === 'off' && onBackupOn && (
        <>
          <p className="acnote">
            A cloud copy keeps your sessions and suggested sessions in your own private space in Firebase, under an anonymous
            ID with no name or email, so they are not lost with this browser. Notes about your body are never copied.
          </p>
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

      <p className="acfoot">
        For adults (18+). Unhinged keeps a log of what you tell it and does not give medical advice. Notes you type about your
        body never leave this device; anything you say into the mic is sent to the cloud to be written down. <a href="/privacy">How your data is handled</a>
      </p>
    </main>
  )
}
