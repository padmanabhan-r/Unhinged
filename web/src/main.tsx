import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import '@fontsource-variable/sofia-sans/wght.css'
import '@fontsource-variable/sofia-sans/wght-italic.css'
import '@fontsource/sofia-sans-condensed/600.css'
import '@fontsource/sofia-sans-condensed/700.css'
import './index.css'
import App from './App'
import { startAppCheck } from './lib/firebase'
import { startSettings } from './lib/remoteSettings'

// Before anything can reach Firebase AI Logic. Does nothing when no Firebase config was provided.
startAppCheck()
// The model name, the instructions and where each feature runs first, from Firebase Remote Config.
startSettings()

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
    <App />
  </StrictMode>,
)
