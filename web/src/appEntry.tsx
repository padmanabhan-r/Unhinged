import App from './App'
import { startAppCheck } from './lib/firebase'
import { startSettings } from './lib/remoteSettings'

// The app at /app, loaded only when it is opened, so the front page never loads Firebase.

// Before anything can reach Firebase AI Logic. Does nothing when no Firebase config was provided.
startAppCheck()
// The model name, the instructions and where each feature runs first, from Firebase Remote Config.
startSettings()

export default App
