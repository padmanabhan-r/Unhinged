import { useState } from 'react'
import type { Report } from '../lib/model'

/**
 * A way to flag anything a model wrote as wrong or inappropriate. One tap opens two choices; the flag is
 * stored and the person is told it was received.
 */
export function ReportButton({ onReport }: { onReport: (reason: Report['reason']) => void }) {
  const [open, setOpen] = useState(false)
  const [done, setDone] = useState(false)
  if (done)
    return (
      <span className="reported" role="status">
        Reported. Thank you.
      </span>
    )
  if (!open)
    return (
      <button className="change report" onClick={() => setOpen(true)} aria-label="Report this answer">
        Report
      </button>
    )
  const pick = (reason: Report['reason']) => {
    onReport(reason)
    setDone(true)
  }
  return (
    <span className="reportpick" role="group" aria-label="Why report this">
      <button className="change" onClick={() => pick('wrong')}>
        Wrong
      </button>
      <button className="change" onClick={() => pick('inappropriate')}>
        Inappropriate
      </button>
    </span>
  )
}
