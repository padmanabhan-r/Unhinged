import { lazy, StrictMode, Suspense } from 'react'
import { createRoot } from 'react-dom/client'
import '@fontsource-variable/sofia-sans/wght.css'
import '@fontsource-variable/sofia-sans/wght-italic.css'
import '@fontsource/sofia-sans-condensed/600.css'
import '@fontsource/sofia-sans-condensed/700.css'
import './index.css'
import { Landing } from './Landing'

/** How long after the page starts loading the opening mark is kept, in milliseconds. */
const OPENING_MS = 1000

const App = lazy(() => import('./appEntry'))

/** Whether anything has been logged in this browser: then the front page is skipped for the app. */
function hasLog(): boolean {
  try {
    const saved = JSON.parse(localStorage.getItem('unhinged.sessions.v1') ?? '[]') as unknown
    return Array.isArray(saved) && saved.length > 0
  } catch {
    return false
  }
}

// The front page at / is for someone who has not logged anything here yet; the app itself is at /app.
const path = location.pathname.replace(/\/+$/, '') || '/'
if (path === '/' && hasLog()) history.replaceState(null, '', '/app' + location.search)
const front = path === '/' && !hasLog()

// For checking App Check by hand in development: await __appCheck() in the console.
if (import.meta.env.DEV) {
  void import('./lib/firebase').then((m) => {
    const w = window as unknown as { __appCheck: typeof m.checkAppCheck; __appCheckToken: typeof m.appCheckToken }
    w.__appCheck = m.checkAppCheck
    w.__appCheckToken = m.appCheckToken
  })
  void import('./lib/devEval').then((m) => {
    ;(window as unknown as { __evalReader: typeof m.evalReader }).__evalReader = m.evalReader
  })
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    {front ? (
      <Landing />
    ) : (
      <Suspense fallback={null}>
        <App />
      </Suspense>
    )}
  </StrictMode>,
)

// The opening mark in index.html stays until the first screen is drawn, and long enough to be seen. Then it
// lifts away and is removed.
const opening = document.getElementById('opening')
if (opening) {
  const lift = () => {
    opening.classList.add('done')
    window.setTimeout(() => opening.remove(), 320)
  }
  requestAnimationFrame(() => window.setTimeout(lift, Math.max(0, OPENING_MS - performance.now())))
}
