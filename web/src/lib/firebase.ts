import { initializeApp, type FirebaseApp } from 'firebase/app'
import { getToken, initializeAppCheck, ReCaptchaEnterpriseProvider, type AppCheck } from 'firebase/app-check'

/**
 * The Firebase project, read from the build's environment (web/.env.local, from web/.env.example).
 * Undefined when no config was provided, so the app still runs fully without Firebase: the
 * rule-based reader and everything stored on the device do not need it.
 */
const config = {
  apiKey: import.meta.env.VITE_FIREBASE_API_KEY,
  authDomain: import.meta.env.VITE_FIREBASE_AUTH_DOMAIN,
  projectId: import.meta.env.VITE_FIREBASE_PROJECT_ID,
  storageBucket: import.meta.env.VITE_FIREBASE_STORAGE_BUCKET,
  messagingSenderId: import.meta.env.VITE_FIREBASE_MESSAGING_SENDER_ID,
  appId: import.meta.env.VITE_FIREBASE_APP_ID,
}

export const firebaseConfigured = Boolean(config.apiKey && config.projectId && config.appId)

let app: FirebaseApp | undefined
let appCheck: AppCheck | undefined

/** The Firebase app, created once. */
export function firebaseApp(): FirebaseApp | undefined {
  if (!firebaseConfigured) return undefined
  app ??= initializeApp(config)
  return app
}

/**
 * App Check proves requests come from this app, so the Gemini API behind Firebase AI Logic cannot be
 * called by anyone else with our config. On the hosted site it uses reCAPTCHA Enterprise. In local
 * development it uses a debug token registered in the Firebase console, never committed.
 * It must be set up before anything calls Firebase AI Logic.
 */
export function startAppCheck(): AppCheck | undefined {
  const fb = firebaseApp()
  if (!fb || appCheck) return appCheck
  const siteKey = import.meta.env.VITE_RECAPTCHA_SITE_KEY
  const debugToken = import.meta.env.DEV ? import.meta.env.VITE_APPCHECK_DEBUG_TOKEN : undefined
  if (debugToken) (self as unknown as { FIREBASE_APPCHECK_DEBUG_TOKEN?: string }).FIREBASE_APPCHECK_DEBUG_TOKEN = debugToken
  if (!siteKey) return undefined
  appCheck = initializeAppCheck(fb, {
    provider: new ReCaptchaEnterpriseProvider(siteKey),
    isTokenAutoRefreshEnabled: true,
  })
  return appCheck
}

/** Whether App Check can produce a valid token here: from the debug token locally, or reCAPTCHA on the site. */
export async function checkAppCheck(): Promise<{ ok: boolean; via: 'debug' | 'recaptcha'; error?: string }> {
  const via = import.meta.env.DEV && import.meta.env.VITE_APPCHECK_DEBUG_TOKEN ? 'debug' : 'recaptcha'
  const ac = startAppCheck()
  if (!ac) return { ok: false, via, error: 'Firebase is not configured' }
  try {
    const { token } = await getToken(ac, false)
    return { ok: token.length > 0, via }
  } catch (e) {
    return { ok: false, via, error: e instanceof Error ? e.message : String(e) }
  }
}

/** A current App Check token and the API key, for checking requests by hand in development. */
export async function appCheckToken(): Promise<{ token: string; apiKey: string } | undefined> {
  const ac = startAppCheck()
  if (!ac || !app) return undefined
  return { token: (await getToken(ac, false)).token, apiKey: app.options.apiKey ?? '' }
}
