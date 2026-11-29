# Set up and run Unhinged

Everything needed to get Unhinged running from a fresh clone, on the web and on Android. Pick the level you need:

| Level | Time | What you get |
|---|---|---|
| **A. Just use it** | 1 min | The hosted app and the Play listing. No setup |
| **B. Run it from a clone, without Firebase** | 5–10 min | The whole app runs: logging, the rule reader for clean shorthand, the week, history, tomorrow's session written from your own log. No model runs |
| **C. Run it on your own Firebase project** | 30–45 min | Everything: lines and notes read by the model on the device, cloud fallback, voice, plan import, the coach, sync |

## A. Just use it

- **Web:** open [unhinged-log.web.app](https://unhinged-log.web.app) in Chrome on a desktop or laptop. Choose
  "Start logging" or "Try it with sample data". No sign-in.
- **Android:** install from [Google Play](https://play.google.com/store/apps/details?id=site.hammerlimbo.unhinged).

## What you need

| Tool | Version | For | Check |
|---|---|---|---|
| Git | any recent | the clone | `git --version` |
| Node.js and npm | Node **24.12 or newer** (the Firebase SDK requires it) | the web app | `node -v` |
| Google Chrome | **148 or newer**, desktop | the web app, and its on-device model | `chrome://version` |
| JDK | **17 or newer** | Android builds, and the Firestore rules tests | `java -version` |
| Android SDK | Platform **37.2** (Android Studio installs it) | Android builds | Android Studio > SDK Manager |
| Firebase CLI | any recent | level C: deploying, and the rules tests | `firebase --version` (`npm i -g firebase-tools`) |

Android Studio ships its own JDK. To use it from a terminal on a Mac:
`export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`.

## B. Run it from a clone, without Firebase

### 1. Clone

```bash
git clone https://github.com/padmanabhan-r/Unhinged.git
cd Unhinged
```

### 2. Web

```bash
cd web
npm ci            # installs exactly the locked versions
npm test          # 360 unit tests; all should pass
npm run dev       # prints a local URL, usually http://localhost:5173
```

Open the URL in Chrome. With no `web/.env.local` the app runs without a model: type
`bench 4x8 @60, laterals 3x15, badminton 1 hr` on the Log screen and the rules read it at once.

### 3. Android

Open the `android/` folder in Android Studio (File > Open) and let it sync; it writes `android/local.properties`
with the SDK's location. Or, from a terminal, set `ANDROID_HOME` to your SDK folder. Then:

```bash
cd android
./gradlew :app:testDebugUnitTest   # unit tests, plus screen renders in app/build/shots
./gradlew :app:assembleDebug       # the app, at app/build/outputs/apk/debug/app-debug.apk
sh phone.sh                        # installs and starts it on every phone attached by USB (USB debugging on)
```

Or press Run in Android Studio with a phone or an emulator selected. Without `android/app/google-services.json`
the build still succeeds and the app runs without Firebase, as on the web.

## C. Run it on your own Firebase project

Every model call goes through Firebase AI Logic, protected by App Check, so the model features need a Firebase
project of your own. The free Spark plan is enough.

### 1. Create the project

1. [console.firebase.google.com](https://console.firebase.google.com) > **Create a project**. Google Analytics is
   not needed.
2. **Build > AI Logic > Get started**, and choose the **Gemini Developer API**. The cloud model's name
   (`gemini-3.5-flash-lite`) and every prompt come from the Remote Config template in this repo (step 6).
3. **Build > Firestore Database > Create database.** `firebase.json` says `asia-south1`; if you pick another
   location, change `"location"` in `firebase.json` to match.
4. **Build > Authentication > Get started.** Anonymous sign-in is turned on by the deploy in step 6. For the
   optional Google sign-in (sync between phone and web), enable **Google** under Sign-in method.

### 2. Register the web app

1. **Project settings > Your apps > Add app > Web.** Copy the config it shows.
2. In the repo: `cp web/.env.example web/.env.local`, then fill in the six `VITE_FIREBASE_*` values from that
   config. `.env.local` is gitignored; never commit it.

### 3. App Check for the web

1. Create a **reCAPTCHA Enterprise** key in the Google Cloud console for the same project
   (**Security > reCAPTCHA > Create key**, type Website). Add the domains you will use: `localhost`, and
   `<your-project-id>.web.app` and `<your-project-id>.firebaseapp.com` if you deploy.
2. In Firebase: **App Check > Apps >** your web app **> reCAPTCHA Enterprise**, and paste the key.
3. Put the same key in `web/.env.local` as `VITE_RECAPTCHA_SITE_KEY`.
4. For `npm run dev` on your own computer: **App Check > Apps >** your web app **> ⋮ > Manage debug tokens > Add
   debug token**, and put it in `web/.env.local` as `VITE_APPCHECK_DEBUG_TOKEN`. It is only used by the dev server,
   never in a build. Treat it like a password.
5. Optional but recommended once it works: **App Check > APIs > Firebase AI Logic > Enforce**.

Restart `npm run dev` after any change to `web/.env.local`.

### 4. Register the Android app

1. **Project settings > Your apps > Add app > Android.** Package name: `site.hammerlimbo.unhinged` (or change
   `applicationId` in `android/app/build.gradle.kts` to your own and use that).
2. Add the **SHA-1** of each key that signs your builds. For the debug key:
   `keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android | grep SHA1`.
3. Download `google-services.json` **after** adding the SHA-1s (so it carries the sign-in clients) into
   `android/app/`. It is gitignored.
4. **App Check > Apps >** your Android app **> Play Integrity** (used by release builds from Google Play).
5. Debug builds use the App Check debug provider instead. Run the debug app once, then find its token in the log:
   `adb logcat | grep -i "debug secret"`. Register it under **App Check > Apps >** your Android app **> Manage debug
   tokens**.

### 5. Point the Firebase CLI at your project

```bash
firebase login
firebase use --add          # choose your project; this edits .firebaserc locally, don't commit that change
```

### 6. Deploy

```bash
cd web && npm run build && cd ..
firebase deploy --only hosting,firestore,remoteconfig,auth
```

That publishes the site, the Firestore rules, the Remote Config template (model name, prompts, each feature's
inference mode, the daily share of cloud calls) and anonymous sign-in. The site is then at
`https://<your-project-id>.web.app`.

## The on-device model

**Chrome.** Needs a desktop or laptop: macOS 13+, Windows 10/11 or Linux, at least **22 GB free** on the disk
that holds the Chrome profile, and a GPU with more than 4 GB of VRAM or 16 GB of RAM with 4+ cores. If Settings >
Developer details says the model is not available:

1. Open `chrome://flags`, turn on **"Gemma 4 for Built-in AI"**, and restart Chrome.
2. Open the app and read one messy line (`four sets of eight on bench at sixty`). The first use starts the download;
   Developer details shows its state, and so does `chrome://on-device-internals`.

Until the model is ready, the same line is read in the cloud.

**Android.** The phone's own Gemini Nano (through AICore) is used on phones that have it, for example the Galaxy
S25 or the Pixel 10. On other phones every line is read in the cloud. Settings > Developer details says which.

## Check that it works

1. Settings > Developer details: turn on **"Show where each answer was made"**.
2. On Log, type `four sets of eight on bench at sixty, then 20 min on the bike`. Once the line is finished it shows
   **"Read on this device"** (on-device model) or **"Read in the cloud"**.
3. Type `squat 5x5 @80 left knee felt twingy`. The note is split off with a lock; it is only ever read on the device.
4. Developer details > **Check the reader** reads the 54 shared test lines on the device or in the cloud and counts
   exact matches.

## Tests

```bash
cd web && npm test                          # web unit tests
cd web && npm run test:rules                # Firestore rules, in the emulator (JDK + Firebase CLI)
cd android && ./gradlew :app:testDebugUnitTest   # Android unit tests and screen renders
```

None of the tests calls a live model, and none needs a Firebase project. GitHub Actions runs all three on every push.

## When something goes wrong

| What you see | Why, and what to do |
|---|---|
| `npm ci` prints `EBADENGINE` warnings | Node is older than 24.12. It still installs and runs, but install Node 24.12 or newer to match |
| "Reading in the cloud is paused for now" | App Check refused the request. Check the reCAPTCHA key's domains, and for `npm run dev` that `VITE_APPCHECK_DEBUG_TOKEN` is registered. Automated (headless) browsers are refused by reCAPTCHA; use a normal Chrome window |
| "SDK location not found" (Android) | Open `android/` once in Android Studio, or set `ANDROID_HOME`: `~/Library/Android/sdk` on macOS, `~/Android/Sdk` on Linux, `%LOCALAPPDATA%\Android\Sdk` on Windows |
| "Unable to locate a Java Runtime" | Install a JDK 17+, or point `JAVA_HOME` at Android Studio's (see "What you need") |
| The Chrome model stays at "downloading" | Chrome needs 22 GB free; it stalls without an error when the disk is nearly full |
| Cloud answers stop for the day | Each device gets 40 cloud calls a day, to stay inside the free tier. Change `cloud_calls_per_day` in Remote Config |
| Google sign-in fails on Android | The SHA-1 of the key that signed the build is missing in Project settings, or `google-services.json` was downloaded before it was added |
