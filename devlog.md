# Devlog

- **Project:** Unhinged - The Workout Tracker ("Messy workouts in. Clean logs out.")
- **Event:** #BuildHybridAI 2026 (Google / Firebase, on Devpost)
- **Team:** padmanabhan-r and Sharmila
- **What it does:** A workout tracker for people who train however the day allows: type or say what you did in your own words and get it back as structured sets on four lines, with a session for tomorrow written from your log. Notes about your body stay on the device.
- **Problem:** People with no structured workout routine do not fit trackers that assume a programme and a form.
- **Status:** submitted; deployed on the web (0.4.13) and live on Google Play (0.4.12 in production, 0.4.13 on internal testing)
- **Live app:** https://unhinged-log.web.app (web)
- **Demo:** https://www.youtube.com/watch?v=fNDAlHbVpXc (2:54, public, English subtitles)
- **Repo:** https://github.com/padmanabhan-r/Unhinged
- **Stack:** TypeScript, React 19, Vite 8, Vitest (web app in `web/`); Kotlin 2.4, Jetpack Compose, Roborazzi (Android app in `android/`)
- **Hosting:** Firebase Hosting, https://unhinged-log.web.app
- **Auth:** Firebase Authentication, optional: Google sign-in to keep one log on the phone and the web (linking an earlier anonymous ID used for reports)
- **External services:** Firebase: AI Logic, App Check, Hosting, Remote Config, Authentication, Cloud Firestore, Performance Monitoring; Google Play (live)
- **AI models (product):** `gemini-3.5-flash-lite` in the cloud through Firebase AI Logic; the device's built-in model where available (Chrome's built-in model on the web, the phone's AICore model on Android)
- **Platforms:** Web (Chrome) and Android
- **Firebase AI Logic features used:** hybrid inference in four modes (PREFER_ON_DEVICE for reading lines, Home's sentence and the line about a day off the rails, ONLY_ON_DEVICE for notes about the body, PREFER_IN_CLOUD for tomorrow's session, ONLY_IN_CLOUD for voice, plan import and the coach's multi-turn conversation) with audio, image and PDF input, JSON schema output, App Check enforcement
- **On-device and cloud models:** Chrome's built-in model on the web (on our Mac, with the built-in AI flag the event's FAQ names turned on, Chrome's files name it `gemma4-2b-it`; `v3Nano` is also present) and the phone's AICore model on Android; `gemini-3.5-flash-lite` in the cloud (free tier)
- **Started:** 2026-11-18T09:49:15+05:30
- **Last updated:** 2026-11-30T11:20:00+05:30

## Log

### 2026-11-18 - 26e0fb3
Set up the repository for the hackathon. Read the event's rules and the Firebase AI Logic hybrid inference docs and
SDK release notes. Added the Apache-2.0 licence, a `.gitignore` and a placeholder README. No app code yet.

- **Decision:** Apache-2.0, because the rules prefer it and need the licence to be detected on the repository page.
- **Decision:** target Web (Chrome) and Android. Those are the devices on hand, and the rules give multi-platform
  apps strong consideration.
- **Decision:** native Android and a web app on the JavaScript SDK, not a cross-platform framework. The docs show
  hybrid inference only in the Web, Android and Apple SDKs.
- **Decision:** stay on the no-cost plan. The pricing page says linking a billing account makes all Gemini
  Developer API usage pay-as-you-go.
- **Decision:** publish the Android build on Google Play so judges can install it, with a build file on a release
  as the fallback if store review is not through in time.
- **Decision:** an earlier workout-logging prototype of mine is the leading idea candidate. No code from it will
  be reused; if the idea is chosen it is built from scratch here.
- **Next:** check that Chrome on the Mac and the Android phone both serve a prompt on-device; shortlist ideas and
  lock one by 20 Nov; deploy a skeleton with App Check and one prompt through Firebase AI Logic.

### 2026-11-18 - notes
Locked the idea: Unhinged, built from scratch in this repository.

- **Decision:** the name stays Unhinged.
- **Decision:** the design starts from a blank page. The earlier prototype's interface is not reused.
- **Decision:** two priorities above the rest: the Android app live on Google Play, and an interface that is
  polished and fluid on every screen.
- **Next:** design direction, then the device check and the skeleton.

### 2026-11-18 - 620f08e
Chose the look and built the first screen. Four visual directions were rendered as phone screens of the same
moment (a typed line becoming sets); the one chosen is "Line Map": training as a transit network, with push, pull,
legs and core as four coloured lines, each lift a station and each set a tick. Of three layouts in that look, the
one with the week's network on top was chosen.

The web app's Log screen now works (`web/src/App.tsx`, `web/src/index.css`): type gym shorthand and the route
extends station by station as you type; a weight that was not typed is filled from the last time and flagged as a
guess to confirm or change; saving stores the session in the browser and adds a stop to the week strip. History
lists saved sessions. Today and Insights are placeholders.

- **Decision:** a rule-based reader for clean shorthand (`web/src/lib/parse.ts`) runs first and with no model. It
  is the instant path and the fallback; the on-device model through Firebase AI Logic will handle what it cannot
  read. No model is wired in yet.
- **Decision:** no voice input on the web yet. The browser's speech recognition is not part of Firebase AI Logic,
  so it waits until that is checked against the rules.
- **Tests:** `npm test` in `web/` ran, 8 passed (the shorthand reader). `npm run build` succeeded.
- **Next:** Firebase project with App Check; on-device parsing through Firebase AI Logic in Chrome; Today,
  Insights and the confirm states; the Android app.

### 2026-11-20 - notes
The team is now two people, and the accounts are decided: the Firebase project sits under one of our own Google
accounts on the no-cost plan, and the Android app is published from our organisation Play account, package
`site.hammerlimbo.unhinged`. No Firebase project exists yet and no model
is wired in.

- **Decision:** publish from the organisation Play account. Google's Play Console help says a personal account
  created after 13 Nov 2023 must run a 14-day closed test with 12 testers before it can publish.
- **Decision:** one team member's phone is the Android on-device test device, since the other phone has no
  on-device model.
- **Built:** continuous integration for the web app (`.github/workflows/ci.yml`): lint, tests and build on every
  push. First run passed.
- **Built:** removed the unused starter-template files and added our own favicon (`web/public/favicon.svg`).
- **Built:** a shorthand test set of 49 lines with the sets each should be read as
  (`shared/shorthand-cases.json`), written new for this project, and a scorer (`web/src/lib/score.ts`) that any
  reader can be run through: the rules now, the on-device and cloud models later.
- **Measured:** the rule-based reader reads 16 of 49: all 11 clean lines, and none of the per-set, typo, class or
  spoken lines. That gap is the on-device model's job. No model run yet, so no field-notes row.
- **Inference modes:** none added.
- **Tests:** `npm test` in `web/` ran, 11 passed. `npm run build` succeeded.
- **Next:** the data model and storage layer, then the confirm sheet; the Firebase project; the readiness check
  on the Android on-device phone.

### 2026-11-20 - notes (2)
Fixed the data model and put storage behind an interface (`web/src/lib/model.ts`, `web/src/lib/storage.ts`). The
model now covers sessions, lifts with reps or a timed hold, class blocks, plans, tomorrow's suggested session and
body notes. Screens read and write through a small collection interface; the browser implementation is the only
one so far, and a synced one can replace it without touching a screen. The Log screen and History now use it.

- **Decision:** body notes get their own private store under a separate key. They are health-adjacent, so they
  are never part of anything that may later sync to an account.
- **Decision:** every saved session records who read it (the rules, the on-device model, the cloud model, or the
  user by hand), so the on-device or cloud badge can be shown later from stored data.
- **Tests:** `npm test` in `web/` ran, 17 passed (six new for storage, including sessions saved by the first
  build). `npm run build` succeeded. Checked in a phone-sized headless Chrome: a typed session saved and appeared
  in History.
- **Inference modes:** none added.
- **Next:** the confirm sheet with a manual set editor; class logging; History editing.

### 2026-11-20 - notes (3)
Finished the confirm sheet on the web Log screen (`web/src/screens/Log.tsx`, `web/src/lib/sheet.ts`,
`web/src/index.css`). Every value on a station can be tapped to fix it: the station opens in place into an editor
with the lift name, steppers for sets, reps or time, and weight, plus Remove and Done. A lift can be added by hand
with nothing typed, so the app is usable with no model at all.

- Three things now keep a station flagged until it is answered: a weight guessed from last time, no weight typed,
  and a lift the app does not know (the user picks which of the four lines it rides). Bodyweight lifts no longer
  ask for a weight.
- A station changed or added by hand is labelled as such, and a session entered wholly by hand is saved as
  read by hand.
- **Decision:** the route itself is the confirm sheet. A separate modal would add a step between typing and
  saving.
- **Fixed during checking:** a lift added by hand was dropped if Done or Enter was pressed before the name field
  lost focus.
- **Tests:** `npm test` in `web/` ran, 28 passed (11 new for the sheet logic). `npm run build` succeeded. Checked
  in a phone-sized headless Chrome: edit, remove, "None", add by hand and save produced the expected stored
  session; the editor fits with no sideways overflow at 320, 360 and 412 px wide (measured).
- **Not done:** the desktop layout (the app is still one phone-width column on a wide screen), and no check yet on
  a real phone.
- **Inference modes:** none added.
- **Next:** class logging, then History editing.

### 2026-11-20 - notes (4)
Class logging on the web (`web/src/lib/classes.ts`, `web/src/lib/parse.ts`, `web/src/screens/Log.tsx`). A line such
as "pilates 50 min", "yoga 1 hr" or "ran 5k in 28 min" is read as a class: a name and minutes, with no sets. It is
drawn as a long station on the route, can be edited (name, minutes, line) or added by hand, and is listed in
History. Lifts and classes can be mixed in one session.

- **Decision:** every class rides one of the four lines (Pilates on Core, a run on Legs, a swim on Pull), so a
  class-only day still has a place on the week's network. The line can be changed in the editor.
- **Measured:** the rule-based reader now reads 21 of the 49 test lines, up from 16; five of the six class lines.
  No model run yet, so no field-notes row.
- **Device check:** the Android on-device test phone (a Galaxy S25) passed its readiness check over adb: the
  on-device AI service is installed and current with a model downloaded, storage is ample and the bootloader is
  locked. Field-notes row added. No prompt has been run on it yet.
- **Fixed during checking:** a line picked for a hand-added class was lost if the name had not left the field.
- **Tests:** `npm test` in `web/` ran, 37 passed. `npm run build` succeeded. Checked in a phone-sized headless
  Chrome: a mixed session with a hand-added class saved with the expected contents and showed in History.
- **Inference modes:** none added.
- **Next:** History editing and deleting; Insights; Today.

### 2026-11-20 - notes (5)
History on the web (`web/src/screens/History.tsx`). Sessions are grouped by day ("Today", "Yesterday", then the
date), newest first, each with its time, the words as typed, and its lifts and classes. A session can be changed
or deleted.

- **Decision:** changing a saved session reuses the Log screen's confirm sheet. The stored lifts and classes are
  laid on the route, new words typed in the field add to them, and "Save changes" replaces the session under the
  same id and time. One sheet to learn, and no second editor to keep in step.
- **Decision:** delete acts at once and offers Undo for seven seconds, with no confirmation dialog.
- **Fixed during checking:** the "last weight" guess read the stored order of sessions, which an undone delete
  changes. It now goes by when each session was saved.
- **Tests:** `npm test` in `web/` ran, 41 passed (four new: day grouping, day labels, and that the last weight
  and the week strip follow the sessions that remain). `npm run build` succeeded. Checked in a phone-sized headless
  Chrome: a saved session was changed (one more set, one lift added) and kept its id; a delete removed it and Undo
  brought it back.
- **Inference modes:** none added.
- **Next:** Insights, computed in code; then Today and first launch.

### 2026-11-20 - notes (6)
Insights on the web (`web/src/lib/insights.ts`, `web/src/screens/Insights.tsx`). The week is drawn as the four
lines with a station for each muscle: sets this week as a number and as one tick per set, and how long since the
muscle was last trained. Arrows step back through earlier weeks. Below it are the week's classes and the best
logged set of each lift.

- **Decision:** every number is counted in code from saved sessions, and no model is involved. Each lift in the
  table now names the one muscle it mainly trains (`web/src/lib/lifts.ts`); a lift the table does not know is
  counted on its line as "Other lifts" instead of being guessed into a muscle.
- **Decision:** "best" is the heaviest weight logged for a lift, with more reps breaking a tie. A lift never
  logged with weight uses its most reps, and a timed hold its longest.
- **Decision:** days since training are calendar days, so a session at 23:00 yesterday reads "Yesterday".
- **Tests:** `npm test` in `web/` ran, 58 passed (17 new for the Insights numbers: sets per muscle and per line,
  week boundaries including Sunday night, calendar-day counting, best-lift ranking and ties, class totals).
  `npm run build` succeeded. Checked in a phone-sized headless Chrome against a seeded fortnight whose totals I
  counted by hand (34 sets in 5 sessions; chest 7, shoulders 6, back 8, quads 5, hamstrings 3): the screen
  matched, for this week and last.
- **Not done:** no check on a real phone; desktop layout still to come.
- **Inference modes:** none added.
- **Next:** Today, then first launch with sample data.

### 2026-11-20 - notes (7)
Finished the web app's screens without a model: Today, first launch with sample data, and the desktop layout
(`web/src/screens/Today.tsx`, `web/src/screens/Welcome.tsx`, `web/src/lib/today.ts`, `web/src/lib/sample.ts`,
`web/src/App.tsx`).

- **Today** shows the session stored for today as a planned route, why it was chosen, and where it was written
  (cloud, phone, or sample). Once today is logged it moves to tomorrow's, or lists what was done. "Start this
  session" lays the planned lifts on the confirm sheet. Nothing generates a suggestion yet: the screen reads a
  stored one, which today only the sample data provides.
- **First launch** states the stance, shows a typed line becoming two stations, and offers "Start logging" or
  "Try with sample data". Sample records are marked as sample everywhere and removed together in one tap. The
  welcome says the app is for adults and gives no medical advice.
- **Desktop layout** from 1040px: navigation left, the screen in use in the middle, the week's map on the right.
- **Fixed:** the week strip was a scaled picture, so on phones wider than 412px the route drifted off the rail
  below it. It is now drawn in real pixels at the measured width.
- **Tests:** `npm test` in `web/` ran, 69 passed (11 new: which suggestion Today shows, and the sample data).
  `npm run build` succeeded. Checked in headless Chrome: starting a session from a suggestion saved the four
  planned lifts; sample data filled the app in one tap and cleared in one tap; no sideways overflow at 320, 360,
  412, 480, 1100, 1280 and 1440px (measured).
- **Evidence:** `assets/screens/web-desktop-log.png`.
- **Not done:** no check on a real phone. Part B of the plan (web, no model) is complete.
- **Inference modes:** none added.
- **Next:** the Android app (Kotlin, Compose), then the Firebase project.

### 2026-11-20 - notes (8)
Changed the look of the web app after comparing three comps of the Log screen: the Line Map keeps its route,
stations and four line colours, and gains an instrument-panel finish (`web/src/index.css`,
`web/src/screens/Dials.tsx`).

- **Decision:** the week strip of four thin lines is replaced by four dials, one per line in its own colour. The
  number is the sets logged on that line this week. The ring fills by the share of that line's muscles that were
  trained, a real fraction counted in code (`lineDials` in `web/src/lib/insights.ts`), not progress toward an
  invented target.
- **Decision:** near-black ground, charcoal cards with rounded corners, small labels in condensed capitals, key
  numbers in a heavier condensed face. The navigation marks the current screen by brightness alone.
- Today's route now drops out from under its line's dial, with 45 degree elbows when that is not the first dial.
- **Tests:** `npm test` in `web/` ran, 71 passed (one new, for the dial fractions). `npm run build` succeeded.
  Checked in headless Chrome at phone and desktop sizes; the editor still fits at 320 and 360px (measured).
- **Evidence:** `assets/screens/web-log.png`, `assets/screens/web-desktop-log.png`, both retaken.
- **Inference modes:** none added.
- **Next:** the Android screens in the same look.

### 2026-11-20 - notes (9)
Started the Android app (`android/`): native Kotlin with Jetpack Compose, package `site.hammerlimbo.unhinged`,
Android Gradle plugin 9.5.1 on Gradle 9.6.1, Kotlin 2.4.21, Compose BOM 2026.11.01, compiled against API 37.2,
minimum API 26.

- **Ported from the web app** (`android/app/src/main/java/site/hammerlimbo/unhinged/core/`): the rule-based
  reader, lift and class tables, confirm-sheet logic, week helpers, Insights numbers, Today logic and sample
  data, with the same record shapes and field names so a session saved on one platform reads on the other.
- **Decision:** both readers must pass exactly the lines listed in `shared/rules-passing.json` (21 of the 49 in
  the shared test set). A change that makes one platform read a line differently fails that platform's tests.
- **Storage:** records behind an interface, kept as files in the app's own storage, with body notes in a separate
  private store. A test saves a session, reopens from disk and reads it back.
- **Screens** (`ui/`): theme with the bundled fonts, the route rail and dials drawn on a Canvas, the Log screen
  with its confirm sheet and editors, History with change, delete and undo, Today, first launch with sample
  data, and the navigation bar. No Material components; press feedback, cards and buttons are the app's own.
- **Checked without a phone:** screenshot tests render each screen on the JVM to `android/app/build/shots`. The
  renders of Log, the editor, Today, History and the welcome match the web app's look.
- **Not done:** the app has not been installed or run on a phone, so nothing is known yet about frame rate, the
  keyboard, or touch. Insights on Android is not built.
- **Tests:** `./gradlew :app:testDebugUnitTest` ran, 53 passed (the shared test set, the ported logic, storage,
  the Log and app state, and six screen renders). `./gradlew :app:assembleDebug` produced a 13 MB debug app.
  `npm test` in `web/` ran, 71 passed.
- **Evidence:** `assets/screens/android-render-log.png` (a render from code, not a phone capture).
- **Platforms:** Web (Chrome) working without a model; Android building, not yet run on a device.
- **Inference modes:** none added.
- **Next:** run it on the two phones; the Firebase project; the first prompt through Firebase AI Logic.

### 2026-11-20 - notes (10)
First run of the Android app on a real phone (a OnePlus 11R, Android 16, 120 Hz), and a launcher icon.

- **Ran on the phone:** installed over USB. First launch, sample data, Today, starting the suggested session,
  typing more with the keyboard open, History and Insights all worked as on the renders. The dock sits on top of
  the keyboard while typing.
- **Measured, debug build:** 272 frames, 41.9% janky, 50th percentile 20 ms, 90th 65 ms. A debug build of Compose
  is not what users get, so this number is not the app's speed.
- **Measured, release-speed build** (`perf` build type: the release build with R8, signed with the debug key):
  cold start 400 ms; across every screen with scrolling and typing, 836 frames, 2.5% janky, 50th percentile 8 ms,
  90th 10 ms, 95th 13 ms, 99th 27 ms, two missed vsyncs. At 120 Hz a frame is 8.3 ms.
- **Decision:** frame timing is read from the `perf` build, never the debug build.
- **Built:** an adaptive launcher icon from the same mark as the web favicon, with a themed single-colour
  version (`android/app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`). The app had Android's default icon.
- **Not done:** no baseline profile yet; nothing measured on the second phone.
- **Inference modes:** none added.

### 2026-11-20 - notes (11)
Changed what the four lines mean, on both platforms. They were push, pull, legs and core, a lifter's split, in a
product for people with no structured workout: a week of badminton, a run and a class filled nothing on the
dials. The lines are now Strength, Cardio, Sport and Mobility.

- **Decision:** everything logged lands on one of four lines. Strength counts sets; Cardio, Sport and Mobility
  count minutes. Push, pull, legs and core, and each muscle, remain as detail inside Strength on Insights.
- **Decision:** each dial's ring fills by how many of the week's seven days that line was active. That is a
  fraction that means the same thing on every line, and it is not progress toward an invented target.
- **Decision:** a session with lifts rides the Strength line unless time on another line clearly outweighs them
  (more than three minutes per set); with no lifts it rides the line with the most minutes.
- **Built:** sport and cardio are read from plain words by the rule-based reader ("badminton 1 hr", "played
  football for 90 min"), and lifting logged as time ("gym 1 hr") lands on Strength in minutes
  (`web/src/lib/classes.ts`, `android/.../core/Classes.kt`).
- **Built:** an activity the app does not know is flagged and asks once which line it is on; the answer is stored
  on the device and used the next time (`web/src/lib/learned.ts`, `loadLearned` in `core/Storage.kt`). Lifts are
  no longer asked which line they are on.
- **Built:** Insights redrawn around the four lines; sessions saved by earlier web builds are converted when
  loaded (`tidySession` in `web/src/lib/storage.ts`), with a test.
- **Measured:** the shared test set grew to 53 lines with sport and timed strength; the rule-based reader reads
  25. Both platforms pass exactly the same 25.
- **Tests:** `npm test` in `web/` ran, 76 passed. `./gradlew :app:testDebugUnitTest` ran, 60 passed, including
  the screen renders. Checked in headless Chrome: a mixed week filled all four dials; an unknown activity was
  asked about once and not again.
- **Not done:** the reworked Android build has not been installed on a phone yet.
- **Inference modes:** none added.
- **Next:** install the new build on the phones; the Firebase project.

### 2026-11-20 - notes (12)
Ran the four-lines Android build on the OnePlus 11R (release-speed build, fresh data). First launch, the sample
week, Insights, History and typing a mixed session ("badminton 1 hr, curls 3x12 @12, aerial hoop 40 min") all
behaved as on the renders: the route rode the Sport line and the unknown activity asked which line it is on.

- **Measured:** cold start 499 ms; 581 frames across the four screens with scrolling and typing, 3.1% janky,
  50th percentile 8 ms, 90th 16 ms, 99th 26 ms, two missed vsyncs, at 120 Hz. The 90th percentile is up from
  10 ms on the earlier build, on a run that included the heavier Insights screen; it is above one frame (8.3 ms)
  and is work for the fluidity pass.
- **Changed:** the sample week now has its game of badminton two days ago, not six, so the sample fills three of
  the four lines in most weeks.
- **Tests:** `npm test` in `web/` ran, 76 passed. `./gradlew :app:testDebugUnitTest` ran, 60 passed.
- **Not done:** the sample change is not on the phone yet (it locked before the reinstall); nothing run on the
  second phone; no baseline profile.

### 2026-11-20 - notes (13)
Rewrote the README, and made the first changes of the Android fluidity pass.

- **README:** a rendered banner (`assets/src/banner.html`), badges, the key technologies with what each does
  here, screenshots of every web screen, two captures from a phone with the status bar cropped off, a table of
  measured results, the tech part by part, run steps for both apps, limits and next steps. Checked as GitHub
  renders it.
- **Fluidity, Android:** the set ticks on Insights are drawn in one pass instead of up to thirty separate nodes a
  row; History is a lazy list, so only the cards on screen are composed; the app now includes the profile
  installer, which applies the ahead-of-time compile profiles the interface toolkit ships.
- **Not measured yet:** these three changes have not been timed on a phone. The last measurement (90th percentile
  16 ms at 120 Hz) is from the build before them.
- **Tests:** `./gradlew :app:testDebugUnitTest` ran, 60 passed, with fresh renders of History and Insights.

### 2026-11-20 - notes (14)
Created the Firebase project and switched on App Check for both apps.

- **Firebase:** project `unhinged-log` on the no-cost plan with no billing account and Analytics off; a web app and
  an Android app (`site.hammerlimbo.unhinged`) registered; Firebase AI Logic turned on with the Gemini Developer API.
  The config files stay out of git; `web/.env.example` lists what to fill in.
- **App Check, web** (`web/src/lib/firebase.ts`): reCAPTCHA Enterprise with a site key for the hosted domains and
  `localhost`; in local development a debug token registered in the console. Started before anything else loads.
- **App Check, Android** (`android/app/src/main/java/site/hammerlimbo/unhinged/UnhingedApp.kt`): the debug
  provider in builds made on a computer, Play Integrity in the release build. The Firebase plugin is applied only
  when the config file is present, so a fresh clone still builds.
- **Checked:** App Check is enforced for Firebase AI Logic. A request with no App Check token was refused (401,
  "Firebase App Check token is invalid"). Chrome on this Mac obtained a token with its debug token, and a one-word
  request to `gemini-3.5-flash-lite` with that token returned 200 and "OK". The OnePlus 11R obtained a token after
  its debug secret was registered. Play Integrity is not checked yet: it needs the app on Google Play.
- **Tests:** `npm test` in `web/` ran, 76 passed; `npm run build` succeeded. `./gradlew :app:testDebugUnitTest`
  ran, 60 passed; the Android app built with and without the Firebase config file.
- **Firebase products wired in:** App Check. **Inference modes:** none yet in the app.
- **Next:** deploy the web app to Firebase Hosting; the first prompt through Firebase AI Logic on both platforms.

### 2026-11-20 - notes (15)
Deployed the web app to Firebase Hosting on the no-cost plan: https://unhinged-log.web.app (`firebase.json`).

- **Checked:** the production build carries the Firebase config but not the App Check debug token (searched the
  built files). In a fresh headless Chrome at phone size, the hosted app loaded and App Check's reCAPTCHA Enterprise
  exchange returned 200, so a judge's browser gets a valid token with no setup. The same in this Mac's Chrome.
- **Decision:** every page and route is served with `no-cache`, so a new deploy is picked up at once; the hashed
  files under `/assets/` are cached for a year.
- **Firebase products wired in:** App Check, Hosting.
- **Next:** the first prompt through Firebase AI Logic on both platforms, with the on-device or cloud badge.

### 2026-11-20 - notes (16)
First prompts through Firebase AI Logic on both platforms (`web/src/lib/ai.ts`, `web/src/screens/AiCheck.tsx`,
`android/app/src/main/java/site/hammerlimbo/unhinged/ai/ReadingModel.kt`, `ui/AiCheckScreen.kt`).

- **Inference mode:** one reading model per platform, PREFER_ON_DEVICE, with `gemini-3.5-flash-lite` (free tier)
  as the cloud fallback and a 200-token cap. On Android the on-device option is STABLE, with PREVIEW behind a flag
  for phones that offer the newest model.
- **Built:** a "Where the reading happens" check opened from a button in the header: whether this device can read
  on its own, the one-time model download started by a tap (Chrome refuses to start one otherwise), and one prompt
  with a badge saying whether the device or the cloud answered, and the time taken. On the web the download runs
  in the background and the cloud answers meanwhile; the first version waited for the download, which on a
  multi-gigabyte model meant no answer at all.
- **Measured** (field notes): Chrome on the Mac, cloud while the on-device model downloads, 2,285 ms. OnePlus 11R,
  which has no on-device model: the SDK logged "On-device model is not available" and the cloud answered,
  3,395 ms. Both answers correct.
- **Found:** this OnePlus holds every install from a computer on its own "Continue installation" screen, which is
  why earlier installs looked stuck.
- **Not done:** the on-device answer in Chrome; the model was still downloading. Disk space fell to 16 GB during
  the download, under Chrome's 22 GB minimum, and was freed by clearing the build tool's download cache.
- **Tests:** `npm test` in `web/` ran, 76 passed. `./gradlew :app:testDebugUnitTest` ran, 60 passed. The web app was
  redeployed to https://unhinged-log.web.app with the check.

### 2026-11-20 - notes (17)
The same prompt has now been answered on the device as well as in the cloud.

- **Measured:** on https://unhinged-log.web.app in Chrome on the Mac, with Chrome's built-in model downloaded, the
  check was answered on the device in 587 ms, then 985 ms on a second run, with the "Read on this device" badge.
  The cloud took 2,285 ms for the same prompt earlier. Field-notes row added.
- **Found:** Chrome's model download stalled at "downloading" with no progress after free space fell below
  Chrome's minimum. After a Chrome relaunch and a fresh start from a tap, it reported progress and finished in
  about three and a half minutes.

### 2026-11-21 - notes (18)
The core feature: gym shorthand the rules cannot read is now read by a model through Firebase AI Logic, on the
device first (`web/src/lib/modelReader.ts`, `web/src/lib/ai.ts`, `web/src/screens/Log.tsx`;
`android/.../core/ModelReader.kt`, `ai/ReadingModel.kt`, `ui/LogScreen.kt`).

- **Inference mode:** a workout reader per platform, PREFER_ON_DEVICE, answering in a fixed JSON shape (JSON Schema
  on the web for both paths; JSON requested on Android). Its answer is checked in code: names matched to the app's
  own lifts and activities, pounds converted to kilograms, identical sets merged, anything out of range dropped.
- **Decision:** rules first, model second. A line is split into parts; each part the rules read is used at once,
  and only the parts they cannot read (or read as an unknown lift) go to the model, after typing pauses for 650 ms.
  A "Reading" row shows while it works, and each station it read says where it was read.
- **Decision:** a note about the body ("felt heavy, shoulder twingy") is split off each part before reading, and is
  never part of a model prompt, since the prompt may go to the cloud. It stays on the device for the body notes
  feature.
- **Built:** the rules got better on their own: typos match the nearest known lift, pounds, "bench 60 4x8",
  "3 sets of 10 curls with 12s", "20s" for dumbbells, and per-set weights ("bench 60x8, 65x6, 70x4", "squat 100 for
  5, 5, 4", "last set only 6"). Both platforms read the same lines.
- **Measured** (field notes): rules alone 39/53 (from 26). With the model: on the device in Chrome 52/53, in the
  cloud 51/53; median about 2.4 s per model call on both paths; 14 of 53 lines needed the model. The one line both
  miss is "up 2.5 from last time".
- **Found:** the free tier refuses requests sent back to back; the cloud evaluation spaces them out. In the app a
  person types one line at a time, so this is a limit on testing, not on use.
- **Built:** `npm run eval:cloud` scores the cloud path; it calls a live model, so it is not part of `npm test`.
- **Tests:** `npm test` in `web/` ran, 86 passed. `./gradlew :app:testDebugUnitTest` ran, 67 passed.
- **Not done:** the Android reader has not run against a model on a phone yet.

### 2026-11-21 - notes (19)
Tomorrow's session, the reader's states, reporting, and the privacy policy, on both platforms.

- **Tomorrow's session** (`web/src/lib/tomorrow.ts`, `android/.../core/Tomorrow.kt`): PREFER_IN_CLOUD with a JSON
  schema. Code counts the last 28 days (days on each line, sets per part of the body, days since each) and sends
  only those counts: no words as typed, no dates, nothing about the body. The model picks lifts, sets and reps, or an
  activity; each weight is the person's own last weight, filled in code. Written automatically from 5 pm once a day
  while online, or on request from Today, and stored for offline use. Measured: cloud, 3.4 s, a usable session.
- **Every state** (`web/src/lib/readerStatus.ts`, `android/.../core/ReaderStatus.kt`): the Log screen says where
  reading happens now and what still works, for the device model, its download, no device model, offline with and
  without one, the free allowance used up, and the cloud refusing the app. A line that cannot be read yet stays on
  the route and says why.
- **Reporting:** a Report control (Wrong, Inappropriate) on every model-read station and every written session,
  stored with what the model was given and said. Kept on the device until sync arrives.
- **Privacy policy:** https://unhinged-log.web.app/privacy, linked from both apps.
- **Inference modes added:** tomorrow's session, PREFER_IN_CLOUD.
- **Tests:** `npm test` in `web/` ran, 99 passed. `./gradlew :app:testDebugUnitTest` ran, 76 passed.
- **Not done:** none of the Android work since the reading check has run on a phone yet.

### 2026-11-21 - notes (20)
Release signing, the Google Play listing, a guard on the free tier, and timings for every model call.

- **Signing:** an upload key kept outside the repository; release builds are signed with it when it is present and
  left unsigned otherwise, so a fresh clone still builds (`android/app/build.gradle.kts`).
- **Google Play:** the app was created on the organisation account with its store listing, icon, feature graphic,
  screenshots for phone and both tablet sizes (rendered from the app's own code with Roborazzi), every App content
  declaration, and bundle 1 (0.1.0) in a production release. Not yet sent for review.
- **Usage guard** (`web/src/lib/budget.ts`, `android/.../core/Budget.kt`): the project's free-tier limits were read
  from Google AI Studio: 15 requests a minute and 500 a day for `gemini-3.5-flash-lite`, shared by everyone. Each
  device gets 40 cloud calls a day, and a line already read is reused from a cache of 300 instead of being sent again.
- **Latency traces:** Firebase Performance Monitoring around each model call, labelled on-device, cloud or cache
  (`web/src/lib/perf.ts`, `android/.../ai/ReadingModel.kt`). The privacy policy says what this sends.
- **Tests:** `npm test` ran, 103 passed. `./gradlew :app:testDebugUnitTest` ran, 80 passed.

### 2026-11-22 - notes (21)
Five features on both platforms, each measured on the web: settings from Remote Config, notes about the body,
voice, plan import, and an optional cloud copy with reports. Version 0.2.0.

- **Remote Config** (`remoteconfig.template.json`, `web/src/lib/settings.ts`, `android/.../core/Settings.kt`): the
  cloud model, each prompt, where reading and planning run first, and the daily cloud share. Every value is checked
  in code and falls back to the built-in one. Measured: a prompt published while the app was open reached it in
  about 4 s through the real-time listener and changed the planner's answer, with no build and no reload.
- **Notes about the body** (`web/src/lib/bodyNotes.ts`, `android/.../core/BodyNotes.kt`): split off the typed line,
  kept in a private store, read by plain code and then by the on-device model in ONLY_ON_DEVICE mode behind the
  app's own check that the model is present. The model's answer is kept only where it uses the person's own words.
  Today marks the lifts a note from the last week touches and offers a swap from the person's own history.
  Measured: with every request body recorded, no word of a note left the device on either path.
- **Voice** (`web/src/lib/voice.ts`, `android/.../core/Voice.kt`): hold the mic; up to 20 s of 16 kHz mono WAV goes
  to the cloud model to be written down, after asking once. Measured: a 5.3 s clip written down in 3.2 s, then read
  on the device.
- **Plan import** (`web/src/lib/planImport.ts`, `android/.../core/PlanImport.kt`): a photo or a PDF read in the
  cloud, checked in code, confirmed, stored, and given to the planner. Measured: 4 of 4 days and 14 of 14 lifts from
  each; 3.8 s for the photo, 13.9 s for the PDF; tomorrow's session then followed the plan's next day.
- **Cloud copy and reports** (`firestore.rules`, `web/src/lib/backup.ts`, `cloud.ts`, `sync.ts`,
  `android/.../sync/`): anonymous sign-in and Firestore, off until turned on, with anything about the body removed
  before a record is copied, and erased with one tap. Reports are sent when Report is pressed. Measured: a session
  saved with Firestore cut off reached the cloud 0.4 s after reconnecting.
- **Decision:** the log stays on the device and Firestore holds an optional copy, instead of Firestore replacing
  local storage. Consent comes before anything personal is uploaded, and both apps still run with no Firebase.
- **Decision:** voice is cloud only and says so before the first use, because the on-device models take no audio
  through Firebase AI Logic. Typed notes about the body remain the only ones that never leave the device.
- **Failure found and fixed:** two unread parts of one line were sent to the on-device model at once, and Chrome
  destroyed the first ("the model execution session has been destroyed"). Calls that may run on the device now
  wait their turn on both platforms.
- **Inference modes added:** ONLY_ON_DEVICE (notes about the body); cloud only with audio (voice) and with an image
  or a PDF (plan import).
- **Firebase products wired in:** Remote Config, Authentication (anonymous), Cloud Firestore with security rules.
- **Screenshots captured:** `assets/screens/web-notes.jpg`, `web-today-noted.jpg`, `web-plan.jpg`, `web-kept.jpg`,
  from Chrome on a Mac with the built-in model.
- **Tests:** `npm test` ran, 147 passed. `npm run test:rules` ran in the Firestore emulator, 11 passed.
  `./gradlew :app:testDebugUnitTest` ran, 123 passed. `./gradlew :app:bundleRelease :app:assembleRelease` ran and
  produced a signed bundle and APK.
- **Android build:** 0.2.0, a signed APK on the `v0.2.0` release. The new Android screens are rendered to images in
  the tests; none of today's Android work has run on a phone yet.
- **Hosted URL:** https://unhinged-log.web.app, redeployed with each feature.

### 2026-11-22 - notes (22)
The name and tagline, and each station drawn on its own line.

- **Name and tagline:** "Unhinged - The Workout Tracker", then "No plan. Still counts.", then the description, on
  the welcome screen of both apps, the banner, the Play feature graphic, the README and the page title. A QR code
  for the Play listing is drawn (`assets/store/play-qr.png`) for use once the app is live.
- **Failure found and fixed:** the route was drawn in one colour for the whole session, the line with the most on
  it, so a bench press in a session with an hour of badminton sat on the amber Sport line. Each station is now
  drawn on its own line: a lift on Strength, an activity on the line it rides, and the route starts under the dial
  of its first station (`web/src/screens/Log.tsx`, `Today.tsx`, `android/.../ui/LogScreen.kt`, `Screens.kt`).
  History names every line a session touched, each in its colour.
- **Screenshots captured:** every web image in the README was retaken from Chrome on a Mac with the built-in model
  (`assets/screens/web-*.jpg`); the Android Log image and the banner now use a render from the app's own code.
- **Tests:** `npm test` ran, 148 passed. `./gradlew :app:testDebugUnitTest` ran, 125 passed.
- **Android build:** 0.2.2.

### 2026-11-22 - notes (23)
The Play release, the latency traces, the device check in Chrome, and the project page.

- **Google Play:** the production release in Play Console now holds 0.2.2 (version code 4) in place of 0.1.0. The
  listing carries the new name, the tagline in the short and full descriptions, a new feature graphic and store
  screenshots re-rendered from 0.2.2 for phone, 7-inch and 10-inch. The Data safety form now also declares the
  microphone, a plan's photo or PDF, performance timings and device IDs. Not yet sent for review.
- **Android build:** 0.2.2 as a signed APK on the `v0.2.2` release. Still not run on a phone.
- **Measured (Firebase Performance console, web app, 10 samples):** the custom trace `model_read` broken down by
  where it was served: on-device 8, cache 1 (1 ms), cloud 1 (2.18 s). `model_plan` 2.56 s, `model_say` 3.52 s,
  `model_import` 13.8 s, `model_note` 2.15 s. Field-notes row of 22 Nov.
- **Device check, Chrome on the Mac:** Chrome 157.0.8103.79, `LanguageModel.availability()` returns `available`.
  One flag is on, "Gemma 4 for Built-in AI", the one the event's FAQ names. Chrome holds two on-device models,
  `v3Nano` (2025.06.30.1229) and `gemma4-2b-it` (2026.06.10.0000), and its own usage record shows the second one
  serving the Prompt API since both were downloaded on 20 Nov. So the on-device results logged so far on the web
  came from that model. Field-notes row of 22 Nov.
- **Failure found:** free disk on the Mac has fallen to 8.4 GB, below the 22 GB Chrome asks for to download a
  model. Both models are still present; space is to be freed later.
- **Project page:** the Devpost draft now carries the name and the tagline. A 3:2 cover and twelve captioned
  gallery images are drawn from the real screenshots, each saying what it shows and where the reading happened
  (`assets/gallery/`, `assets/src/cover.html`, `gallery.html`, `render-gallery.sh`). A stray mouse cursor was
  painted out of `assets/screens/web-desktop.jpg`.
- **Decision:** the cover leaves a place for the Play QR code and is rendered without it until the listing is live
  (`render-gallery.sh live` adds it).
- **Tests:** none run for this entry; no app code changed.
- **Hosted URL:** https://unhinged-log.web.app, unchanged.

### 2026-11-22 - notes (24)
An opening screen with the mark, and a one-command install for the phones.

- **Opening screen:** a cold start now shows the mark on the app's own ground before the first screen. On Android
  it is the system's opening screen through `androidx.core:core-splashscreen` 1.2.0: the launcher mark, held 550 ms
  after the activity starts, then lifted off the first screen (fade and a slight scale, 240 ms), which is already
  drawn underneath; with animations turned off on the phone it is simply removed (`MainActivity.kt`,
  `res/values/themes.xml`, the manifest's theme). On the web the mark is inline in `web/index.html`, so it shows
  while the bundle loads; its two routes draw in, and `web/src/main.tsx` lifts it once the first screen is drawn
  and 750 ms have passed. Reduced motion shows it still.
- **Decision:** the mark only, no name under it. The system's opening screen takes an icon, and text set in the
  web's own font would not be loaded yet.
- **Measured (web, local preview, Chrome):** the mark was on screen at 750 ms and gone by 2.3 s, with the first
  screen drawn under it. Not yet seen on a phone.
- **Phones:** `android/phone.sh` installs the release-speed test build on every phone attached by USB, starts it,
  and says whether App Check accepted the phone; when it did not, the phone's debug secret goes to the clipboard
  (never printed) with where to paste it.
- **Google Play:** the internal testing track's draft holds the new build with the team's tester list chosen.
  Linking the Cloud project for Play Integrity is still refused by the console until the App Check registration
  is saved in Firebase.
- **Tests:** `npm test` ran, 148 passed. `./gradlew :app:testDebugUnitTest` ran, 125 passed (19 store-image
  renders skipped, as always). `./gradlew :app:assemblePerf :app:bundleRelease :app:assembleRelease` ran.
- **Android build:** 0.2.3 (version code 5), a signed APK on the `v0.2.3` release.
- **Hosted URL:** https://unhinged-log.web.app, redeployed with the opening mark.

### 2026-11-23 - notes (25)
The first test on a phone, and what it showed.

- **Reported from the phone (0.2.3 from Play's internal testing track):** typing into the words box seemed to add
  nothing, the keyboard hid the screen, and saving did not behave as expected. In Play the app shows a temporary
  name and no icon, which is Play's behaviour for an app that has not been through review.
- **Reproduced without a phone:** a new test (`android/.../ui/KeyboardShots.kt`) gives the app the space Android
  reports for a keyboard (320dp) and renders the Log screen. Before the fix the save button sat 82dp above the
  keyboard, with an empty band the height of the navigation under it, and of three things typed only the top edge
  of the first station was on screen. The test failed on the old code with that number.
- **Fixed:** the keyboard is allowed for once, in the app shell (`App.kt`, `Bottom`): the navigation stays where it
  is and the keyboard slides over it, so the words box sits on the keyboard. The route follows what is typed
  (`LogScreen.kt`): its end is kept in view while words go in, unless a station is open for editing. The keyboard's
  Done closes it, and so does a save.
- **Voice:** the mic takes a tap as well as a hold, on both platforms: tap, speak, tap again; a press of 0.4 s or
  more still ends when let go. Agreeing to the mic goes straight on to Android's permission question.
- **Failures say why:** a line the cloud could not read now says whether the cloud refused the app, could not be
  reached, or the day's allowance is used (`ModelState.Failed`), and a reading is given up on after 20 s.
- **Not confirmed:** whether cloud calls from the Play build pass App Check. The App Check page shows 18 requests
  with an invalid token on 22 and 23 Nov, all before or around the time the internal track went live; none in the
  hour of this test. It needs the phone's log, or the result of the app's own "Try it" check.
- **Inference modes:** unchanged.
- **Tests:** `npm test` ran, 148 passed. `./gradlew :app:testDebugUnitTest` ran, 126 passed (19 store-image renders
  skipped, as always). `./gradlew :app:bundleRelease :app:assembleRelease :app:assemblePerf` ran.
- **Android build:** 0.2.4 (version code 6).
- **Checked on the web:** in a separate headless Chrome with its fake microphone, a tap kept the mic listening
  (still listening 2.5 s later), a second tap ended it and the recording was written down in the cloud; a 1.5 s
  hold ended when let go. The fake microphone plays a tone, not speech, and the cloud model still wrote down
  "55 push ups": a transcription can invent words from noise, so what lands in the box is always shown to be
  checked before saving.
- **Hosted URL:** https://unhinged-log.web.app, redeployed with the tap-to-talk mic.
- **GitHub release:** `v0.2.4`, with the signed APK.

### 2026-11-23 - notes (26)
Nothing was being logged from the Play build: App Check, and a reader that ignored most of what was said.

- **App Check refused every Play-installed copy.** The Firebase App Check API showed every Play Integrity exchange
  from the Android app refused (403) at 08:28. Play Console's App signing page showed the app signing key had been
  upgraded to a new "quantum-ready" key on 21 Nov, so Play signs the app with a certificate App Check did not
  know (it had only the first key's fingerprint). The new key's SHA-256 was added in Firebase project settings,
  which App Check reads; both fingerprints are now listed. No new build was needed for this.
- **The reader:** the rules only sent a part to a model when it held a number, so "did chest and triceps for an hour"
  was dropped, and a body part such as "chest" made a whole line a note about the body ("Save note"). Now the whole
  line, with any body note removed, goes to the model once typing pauses, and comes back in one response schema:
  an intent (log, note, question, unclear) and each lift or activity with sets, reps, weight or minutes and an
  activity's line. The cloud enforces the schema (`responseSchema` on Android, `responseJsonSchema` on the web); the
  on-device model is given it in the prompt. The rules still show clean shorthand instantly and stand in when no
  model can be asked. A line with nothing to log says why; an activity with no time ("a 5k run") is asked about.
- **Note splitter:** whole words only ("weighted" is not "weigh"), and a body part on its own is a workout.
- **Checked against the cloud model** (web build in a separate headless Chrome, and the same prompt sent with the
  Android schema shape, which the API accepted with identical answers): "did chest and triceps for an hour" became
  Chest and triceps, 60 min; "four sets of eight on bench at sixty, then 20 min on the bike" became Bench press 4 × 8
  at 60 kg and Cycling 20 min; a question and "chest day felt great" said why nothing was logged. Two faults found and
  fixed: "at 80" came back with unit "none" and was taken for bodyweight (a number is now a weight whatever the unit),
  and "a 5k run" came back with no minutes and was dropped silently (now asked about).
- **Not yet seen on a phone:** 0.2.5 is on the internal testing track; 0.2.6 adds the two fixes above.
- **Tests:** `npm test` ran, 153 passed. `./gradlew :app:testDebugUnitTest` ran, 132 passed (19 skipped).
- **Hosted URL:** https://unhinged-log.web.app, redeployed with the whole-line reader.

### 2026-11-23 - notes (27)
The Play build reads in the cloud; a line is read when it is finished, not at every pause.

- **App Check, the real fix.** At 10:43 the App Check API still showed every Play Integrity exchange from the
  phone refused (9 of 9 between 09:43 and 10:43), while the Play Integrity API showed all 25 token decodes in two
  days succeeding, so the link between Play and the Firebase project worked and App Check was rejecting the verdict.
  Play's App signing page lists three SHA-256 fingerprints for the quantum-ready key: the classical key, a
  post-quantum key and the previous key. Only two were registered. With the post-quantum key's added, 0.2.6
  installed from Google Play on the OnePlus 11R (no on-device model) read "bench 4x8@60, then 20 min on the bike"
  as Bench press 4 × 8 at 60 kg and Cycling 20 min, both marked "Read in the cloud".
- **When a line is read.** First feedback from the phone: the route filled in while typing was still going on.
  The rules still show clean shorthand instantly, but the model now reads the line only once it is finished: the
  keyboard's Done (Enter on the web), the keyboard closed or the field left, the mic's words written in, or two
  seconds without typing (was 0.9 s). A pause mid-sentence no longer sends half a line or spends a cloud read.
  Checked in a separate headless Chrome against the cloud model: half a line and a 1.5 s pause sent nothing; the
  full line left alone was sent 2.0 s after the last keystroke; Enter sent the next line at once.
- **Tests:** `npm test` ran, 153 passed. `./gradlew :app:testDebugUnitTest` ran, 132 passed (19 skipped).

### 2026-11-23 - notes (28)
Sent for review.

- **Google Play:** 9 (0.2.7) published to the internal testing track at 12:47 and put in the production release.
  The app-level trader status was the one item Play said blocked review; it was confirmed (the account is declared
  a trader) and the team submitted 12 changes for review at 12:57.
- **Release:** v0.2.7 on GitHub with `unhinged-0.2.7.apk`, signed with the upload key; README badges point to it.

### 2026-11-23 - notes (29)
The first real test on two phones: Home first, a plan you can change, and a quieter Settings.

- **On the phones:** the Galaxy S25 read lines with its on-device model ("Read on this phone"); the OnePlus 11R,
  with no on-device model, read them in the cloud. Feedback from the test: the app opened on Log rather than on
  how you are doing, tomorrow's session could not be changed, and Settings showed model names and long
  explanations, with rows that collided at the S25's larger text size.
- **Tabs:** Home · Log · Plan · History, opening on Home. Insights is now part of Home; Plan replaces Today.
- **Home:** how you are doing, counted in code (`progress.ts`, `Progress.kt`) and phrased by a model with
  PREFER_ON_DEVICE, marked "Written on this device/phone" or "in the cloud", with a sentence written by code
  until it answers or when no model can. Needs attention, with fixed thresholds tested on both platforms: a
  week over 1.5 times the usual sets or minutes, seven days with no rest, push or pull at least double the other
  (from 8 sets), four or more active days in two weeks on one line only, and a part of the body untrained for
  over a week while lifting goes on. Observations only. The model is given the counted facts and the day of the
  week, never anything about the body: without the day, on a Monday morning it called zero so far "a big drop".
  Checked on the web against the cloud model: after a push-only session it named the lopsided week, as Home did.
- **Plan:** Edit this session, Type your own, Import a plan (photo or PDF) and Write it for me. Editing and typing
  use the Log screen's own sheet and reader, and save as that day's session, marked "Set by you"; the daily
  automatic writing skips a day that already has one.
- **Settings:** Your data, About and a folded "Developer details" holding the models, modes, Remote Config and
  the Try-it check. Every row puts its label above its value; checked at 1.3 times the font size on Android.
- **Built in parallel:** the web half here and the Android half from one written spec, then
  checked against each other (wording, thresholds, screenshots).
- **Tests:** `npm test` ran, 176 passed. `./gradlew :app:testDebugUnitTest` ran, 159 passed (19 skipped).
- **Hosted URL:** https://unhinged-log.web.app, redeployed with Home, Plan and Settings. Android 0.2.8 (10) built.

### 2026-11-23 - notes (30)
Live on Google Play.

- **Google Play:** 9 (0.2.7) passed Google's first review and went live in production at 13:26 IST, about half
  an hour after it was sent: https://play.google.com/store/apps/details?id=site.hammerlimbo.unhinged , listed as
  "Unhinged - The Workout Tracker" by HammerLimbo with its icon and screenshots. 10 (0.2.8) went to the internal
  testing track at 13:59.
- **QR code:** `assets/store/play-qr.png`, decoded to check it opens the listing, is now on the cover image
  (`render-gallery.sh live`) and in the README, with a Google Play button.

### 2026-11-23 - notes (31)
Screenshots retaken for Home, Plan and Settings; two prompt fixes found while taking them.

- **Screenshots captured:** `assets/screens/web-home.jpg`, `web-week.jpg`, `web-plan-next.jpg`, `web-change.jpg`,
  `web-settings.jpg`, `web-dev.jpg` and `web-desktop.jpg`, from Chrome on a Mac with the built-in model, on the
  sample data plus one logged push session. Home's line was written on the device; tomorrow's session was written
  in the cloud; the Try-it check was read on the device in 1,120 ms. `android-log.jpg` and `android-home.jpg` are
  rendered from the app's own code. The gallery (now 14 frames and the cover), the banner and the cover with the
  Play QR code are re-rendered from them; the old Today, Insights and settings images are gone.
- **Failure found and fixed:** Chrome's on-device model, given the facts with what looks off last, restated the
  counts and left out the lopsided week three times. With "Worth a look" moved to the top of the facts, it led
  with it: "Lopsided this week with fourteen sets lifted and zero pull sets recorded." Same order on Android. The
  summary cache key now includes the rules, so a line written under older rules is asked for again.
- **Failure found and fixed:** tomorrow's session, written in the cloud, twice gave its reason as "you did push
  exercises yesterday, focus on pull today", true only when read the next day. The planner is now told the session
  is for tomorrow and to give a reason that names no day; the next answer was "Pull exercises have rested longest
  this week." (both platforms).
- **Tests:** `npm test` ran, 177 passed. `./gradlew :app:testDebugUnitTest` ran, 160 passed (19 skipped).

### 2026-11-23 - notes (32)
Where an answer was made is hidden from users; one switch brings it back for demos.

- **Decision (product):** "Read on this phone", "Written in the cloud" and the reader's state line were there for
  judges, not for people logging a workout. They are now hidden by default on both platforms. Settings, Developer
  details has one switch, "Show where each answer was made", that brings every label back (stations, Home's line,
  tomorrow's session, a plan read from a photo, the mic's "written down in the cloud"). Always said, switch or not:
  notes about the body stay on the device, speaking sends a recording to the cloud, and a reader state that stops a
  line being read (offline with no device model, the cloud allowance used up, the cloud refusing the app). A session
  a model wrote now reads "Suggested"; one the person set still reads "Set by you". The README's screenshots were
  taken with the switch on, and say so.
- **Tests:** `npm test` ran, 177 passed. `./gradlew :app:testDebugUnitTest` ran, 161 passed (19 skipped).
- **Android build:** 0.2.9 (11), with this, the summary facts leading with what looks off, and the planner's reason
  naming no day.


### 2026-11-24 - notes (1)
A plan imported on Android kept 1 lift of 24; fixed on both platforms, with one retry when the cloud is busy.

- **Bug, seen on the OnePlus 11R (0.3.0 from Google Play):** a five-page Push/Pull/Legs PDF showed "Could not read
  that just now" on 23 Nov. Repeated today over USB with the same file, it was read, but as one day with one lift
  (Face pull 3 × 15) out of 24.
- **Cause, measured:** Android asked for the plan's JSON by example only, with no schema. Sent through Firebase AI
  Logic with the same settings, the cloud model (`gemini-3.5-flash-lite`) wrote every rep count as text: `"5-8"`,
  `"6-10"`, even `"15"`. The app takes only whole numbers, so every lift written as a range was dropped, and two whole
  days with them. The web sends a schema; with it the same PDF came back as all 24 lifts in 3 days, each range as its
  top number (5–8 as 8). Five runs without the schema finished normally at 1,177 to 1,186 output tokens (cap 1,500),
  so the length cap was not the cause.
- **The first error:** while testing, the cloud once refused this same request with HTTP 500, "This model is
  currently experiencing high demand"; a few seconds later it worked. Neither app retried, and the refusal fell
  through to the generic message. Most likely what happened on 23 Nov; the phone's log from then was gone, so this
  is not proven.
- **Fix:** Android sends the web's schema for a plan import. Both readers now take a number written as text, and a
  range written any common way (`6–10`, `8 to 12`), as its top, so a lift is not silently lost again. Both platforms
  ask once more, after two seconds, when the cloud says it is busy (500 or 503, "high demand", "overloaded"); a
  used-up allowance, a refused App Check token and a timeout are not repeated. A failed import now leaves its error
  in the phone's log. The model's real answer is kept as `shared/plan-import-ranges.json`, and both platforms' tests
  read it.
- **Tests:** `npm test` ran, 215 passed. `./gradlew :app:testDebugUnitTest` ran, 288 passed (22 skipped).
- **Web:** deployed to https://unhinged-log.web.app.
- **Android build:** 0.3.1 (13), signed bundle built; not yet on Play.

### 2026-11-24 - notes (2)
A first visit and accessibility on the web; the accessibility failures are fixed and deployed.

- **First visit:** in a fresh Chrome profile with no flags, the front page's "Start logging" led to a saved session and
  "Write it for me" to a suggested session with no instructions; the same in Chrome with its on-device model, through
  the five-page tour. A messy line read in about 3 s in the cloud, about 9 s on the device on first use and 3.5 s
  after. Chrome 158 reports its on-device model as "downloadable" even with no flags set.
- **Found, not yet fixed:** tomorrow's session suggested a team sport never logged, twice (the planner reads a line
  never used as the most rested); the rules' fallback reads "on the bike" as "On bike"; a refused App Check shows
  "Could not reach the cloud" and gives no suggestion at all; "Saved. 1 lift and 1 activity on the Cardio line."
- **Accessibility, measured with axe-core 4.10** (WCAG 2.2 AA and best practice) on eight screens at 1280 and 390 px:
  contrast and control labels passed. Fixed: each screen and the desktop side panel were both the page's main
  region (the panel's History and week are now labelled sections), Home skipped a heading level, the tour's
  navigation, small print and the typing box sat outside any region. Now 0 failures on every screen at both sizes.
- **Touch targets:** the front page's and Settings' standalone links were 18 to 22 px tall, now at least 24 px; no
  target is under 24 px. **Text size:** all 219 font sizes were in px, so Chrome's font-size setting did nothing;
  they are now in rem (the same at the default), and at "Very large" body text is 22 to 27 px with nothing scrolling
  sideways. Reflow at 320 px and reduced motion passed (106 moving elements normally, none with reduced motion).
- **Tests:** `npm test` ran, 215 passed. Web deployed to https://unhinged-log.web.app.

### 2026-11-24 - notes (3)
Fixes from a full check of the build: tomorrow's session suggests only what the person does.

- **Fixed, both platforms:** the planner offered "Football" and "Team sport match" to someone who never plays: it now
  sees only the lines the person uses, code drops any activity never logged and takes the heading line from the
  suggestion, and when the cloud cannot answer (offline, refused, allowance used up, no Firebase) a session is written
  in code from the line that has rested longest. Measured on the live site: two cloud runs both "Run 25 min" with a
  sensible reason, 3.0 s and 2.5 s; the fallback in about 1.5 s. Activities are read with the words around them ("on
  the bike", "an easy jog", "vinyasa flow"); the save line names each line; a refused request no longer says the
  cloud could not be reached; Chrome's model starts on the first tap.
- **Public text:** README (both platforms shipping, the JMIR figure, a feature-by-feature table of where each part
  runs and why, four modes, Node 24.12, the eval caveat), the gallery redrawn from current screens, the History
  screenshot retaken.
- **Tests:** `npm test` ran, 225 passed. `./gradlew :app:testDebugUnitTest` ran, 276 passed (22 skipped).
- **Web:** deployed to https://unhinged-log.web.app.
- **Android build:** 0.3.2 (14) on internal testing.

### 2026-11-25 - 6543d3f
Your plan shown a day at a time, and earlier days and rest days logged by saying them, on both platforms.

- **Plan view:** an imported plan was one block of text. Each day is now a row that opens to its lifts, one to a
  row with sets and reps, and the day tomorrow's session follows opens first. Lift names up to 64 characters.
- **Earlier days:** "rested Monday and Tuesday, Saturday bench 4x8 @60, Sunday 5k run in 28 min" is split in code
  into each day's words and the rest days. Saturday is read and saved on its own day, then Sunday's words come back
  for the next save, and Monday and Tuesday are kept as rest days. A weekday means the most recent one, never a day
  still to come. A line with no day has a picker for the last week. Rest days show in History as one muted line and
  are never an active day.
- **Fixed:** the web split "@62.5" at the decimal point, and read "this morning" as a word that is not a day; both
  found by the Android port, now the same on both.
- **Decision:** the build closes at the end of Sat 28 Nov IST, two days before the deadline, so Play review, a full
  check on the Galaxy S25 and the submission fit in Sun and Mon.
- **Tests:** `npm test` ran, 244 passed. `./gradlew :app:testDebugUnitTest` ran, 322 passed (22 skipped).
- **Android build:** 0.3.3 (15) and 0.3.4 (16) on internal testing. **Web:** deployed.

### 2026-11-25 - 610f214
A coach to talk the plan through: it answers, and a change it proposes is a card you apply or ignore.

- **What it does:** Plan's "Talk it through with the coach" opens a conversation. Each answer comes in a fixed JSON
  shape: words, and the whole revised plan when a change is asked for. Code checks that plan like an imported one and
  works out what changed, so the card lists exactly what Apply does. The coach sees the plan, four weeks of counts and
  only the limits the person shares ("Lower back: go easy"), made in code from notes kept on the device, never their
  words. It never diagnoses; a question about pain gets "a physio or a doctor is the one to ask".
- **Measured** (`docs/field-notes.md`, 25 Nov, cloud, `gemini-3.5-flash-lite`): three turns through Firebase AI Logic
  in 3.8 s and 2.4 s; in the app, "I want my legs day to be harder" answered with a card in 4.0 s. The same three
  turns with the schema in the Android SDK's form (a nullable object) in 4.1 s and 2.0 s.
- **Failed:** the first version crashed the screen (an effect returned Chrome's scroll promise to React). With the
  lower-back limit shared it still added Romanian deadlift sets. An answer arriving after Apply or Start over brought
  back the old conversation (found by the Android port).
- **Fixed:** the effects return nothing; the limit now says what it means (no added sets or load on lifts that work
  that part of the body), after which the same question gave leg press and split squats and named the limit; an
  answer joins the conversation as it is when it arrives.
- **Tests:** `npm test` ran, 246 passed. `./gradlew :app:testDebugUnitTest` ran, 341 passed (22 skipped).
- **Android build:** 0.3.5 (17) on internal testing. **Web:** deployed.

### 2026-11-25 - daa1c4e
The opening screen says the name: "Unhinged" rises in under the mark a letter at a time, then the app opens.

- **How:** the letters are outlines of Sofia Sans 800 (`shared/wordmark.json`, made by `assets/src/wordmark.py` with
  HarfBuzz for the kerning), so no font has to load first. On the web it is inline in `web/index.html`; on Android the
  app takes over from the system's opening screen at the same place and size, then draws the letters. About a second
  from start to app; with reduced motion or animations off, nothing extra.
- **Measured:** frames of the web opening at 390 px wide showed no sideways scroll; the word is 1.61 times the
  mark's width on both platforms.
- **Tests:** `./gradlew :app:testDebugUnitTest` ran, 350 passed (22 skipped), including a test that Android's
  outlines match `shared/wordmark.json`.
- **Android build:** 0.3.6 (18) on internal testing. **Web:** deployed.

### 2026-11-25 - d68c43b
Off the rails: anything that is not training goes in the same line, is kept apart, and the app answers back.

- **What it does:** "I drank a beer, then another, then another one, then 10 push-ups" logs Push-ups 1 × 10 and puts
  Beer × 3 on a grey dashed line of its own, never counted as training. After saving, a line written in code shows at
  once ("3 beers against 10 reps. Bold strategy."), then a model's line written from facts made in code, never the
  words as typed, replaces it ("Four beers, one pizza. Points for consumption."). It jokes about the ratio, never the
  person or their body, and says nothing on a touchy day (a hospital, flu, a funeral, medicine) or next to a note
  about the body.
- **Decision:** one read with a third item kind rather than a second pass, so logging between sets is no slower; the
  reading rule is kept in code, not in Remote Config, so installed builds are not told about a kind they lack.
- **Measured** (`docs/field-notes.md`): on the Mac's on-device model the line read in 7.5 s; the cloud reader read
  five test lines in 1.4 to 3.2 s, all correctly, with a plain workout line unchanged; on the live site the beer line
  read as Beer × 3 and Push-ups.
- **Failed, on the on-device model:** it read push-ups as "other", sent a total and then each mention again (Beer × 5),
  invented "Late night" from an example in the rule, and once wrote a line with made-up numbers ("50kg", "10 hours").
- **Fixed:** exercise filed as "other" goes on as a lift to check; a repeated total is counted once; the rule lists no
  examples; a line with a number not in its facts is replaced by the code's.
- **Fixed:** testing found no critical issue and six to fix: a late line could bring back a deleted
  session, "beer, beer, beer" with no numbers went uncounted, exercise filed as "other" was dropped, the touchy word
  list missed common painful days, a body note was hidden on a beers-only History card, and installed Android builds
  counted a web beer day as done. All six fixed, each with a test that failed first except the History one, checked
  in the browser.
- **Tests:** `npm test` ran, 280 passed (after the smaller fixes: plurals, "20 minutes of running", "Beer" and
  "Beers" as one). `./gradlew :app:testDebugUnitTest` ran, 390 passed (22 skipped).
- **Android build:** 0.3.7 (19) on internal testing. **Web:** deployed.
- **Android build:** 0.3.8 (20) with the smaller fixes: 400 Android tests passed (22 skipped).
- **Next:** run Off the rails on the Galaxy S25's on-device model.

### 2026-11-25 - 515173d
New screenshots and gallery for today's features, taken from the dev build with real model answers.

- **Screens:** off the rails on the sheet and the app's answer after saving, earlier days in one line, the coach with
  a change card (it kept the extra work off the shared lower-back limit), and the imported plan a day at a time; the
  coach and off the rails rendered on Android. In the README, and in a gallery of 18 images (three new slides).
- **Decision:** the app stays free until judging ends; afterwards the cloud features (the coach, tomorrow's session,
  plan import and voice) become a subscription with a free trial, and logging on the device stays free.

### 2026-11-25 - 97a141b
An afternoon of fixes from real lines, then a way to check the reader against your own log.

- **Plan import:** a wait you can see, and a long plan is no longer cut off. **Failed:** the 4-day PDF plan failed 3 of
  3 times at the 1,500-token answer cap, cut off mid-answer; **Fixed:** the cap is 4,096 and a rep range keeps its top
  number; live, 5 of 5 runs read all 4 days and 34 lifts in 4.2 to 5.0 s.
- **Reading:** a one-day line is read as typed, and "20x1 pullups" is 20 reps, not 20 kg. A lift named with no amount
  or time ("glute bridges, bird dog, planks") is logged as named but not counted, instead of being dropped.
- **One log per day:** a second save on the same day joins that day's session; days saved twice before are folded into
  one, on the web and Android.
- **Long lines on the phone:** a six-item line ran past the phone model's 256-token answer cap and lost its model
  reading; Android now asks for shorter answers, and an answer that does not parse is read once in the cloud.
- **Reader check** in Settings, Developer details: runs the 54 shared lines, or your own saved sessions, on the device
  or in the cloud and shows how many read exactly as expected.
- **Measured** (`docs/field-notes.md`): the first cloud reader check on the hosted site read **49 of 54** exactly as
  expected, median 2.9 s.
- **Android builds:** 0.3.9 to 0.4.4 (26) on internal testing. **Web:** deployed.

### 2026-11-26 - 235e66a
Pick which day of your plan tomorrow follows, and see the next one on Home.

- **Decision:** the product description no longer says the app writes tomorrow's session "each evening": it is written
  once a day when you are online, from 5 pm, and again after a new log.
- **Android build:** 0.4.5 (27); promoted to production.

### 2026-11-27 - 24cc198
The model's reading is checked against the rules, weights in kilograms or pounds, and a new tagline.

- **Rules check:** every line the model reads is checked against what the rule-based reader can prove from the same
  words (`checkWithRules`, web and Android), and the rules win where they are sure.
- **Measured** (`docs/field-notes.md`): the reader check on Chrome's on-device model, 54 shared lines, all 54 answered on
  the device; **51 of 54** read exactly as expected after the rules check, **37 of 54** before it.
- **Units:** kilograms or pounds in Settings, on both platforms; stored in kilograms.
- **Planner:** tomorrow's session suggests only lifts, lines and activities you have logged or planned; a mixed day is
  named by its lines; the cloud-paused message is plainer.
- **Decision:** the tagline is now "Messy workouts in. Clean logs out." The name comes first, then the tagline, then
  the description, everywhere the product is introduced.
- **Decision:** copyright is held by Padmanabhan and Sharmila (`NOTICE`); HammerLimbo Tech is the name they ship under.
- **Docs:** `SETUP.md`, a step-by-step guide from a fresh clone, with or without your own Firebase project. The
  Google Play QR code and badge sit on the cover.
- **Builds:** web and Android 0.4.6 to 0.4.9 (31); 0.4.8 and 0.4.9 on internal testing.

### 2026-11-28 - bec7ee1
0.4.10 and 0.4.11 from a day of testing on two phones side by side, a Galaxy S25 and a OnePlus 11R.

- **Units by country:** kilograms by default where the phone's SIM or network country uses them (India), and from the
  browser's language and time zone on the web. Before, a new user in India saw pounds.
- **0.4.10:** route rows wrap on narrow phones ("Add an activity" was clipped); tomorrow's session is written again
  after a new log; a rest day is shown as today; a top set with no reps shows its sets, not "× nulls".
- **0.4.11:** the line the app says after a save keeps the phone model's line when a ratio is said as a whole number;
  plan import says it brings in lifts only; goblet squat is its own lift, not folded into Squat.
- **Measured** (`docs/field-notes.md`): the Galaxy S25 read both of its owner's saved sessions **on the phone** with
  Gemini Nano, median **5.9 s**, 1 of 2 exactly as saved; in airplane mode it still read on the phone. The OnePlus, with
  no on-device model, read in the cloud. Sync between the phone and the web worked both ways. Plan import of a 3-day
  plan photographed as a PNG: 3 of 3 days, 10 of 10 lifts, about 10 s.
- **Release:** 0.4.9 sent to Google Play production review with an updated listing. 0.4.11 (34) on internal
  testing; web 0.4.11 deployed. GitHub release v0.4.11 with the signed APK.
- **Screens:** the Android screenshots re-rendered from current code; the README shows the same build on the S25
  offline and the OnePlus reading in the cloud.

### 2026-11-29 - bba536a
The landing page puts "Get it on Google Play" at the top, under Start logging; on a phone the badge alone opens the
listing. The README's Real runs table gains the Galaxy S25 row, and body notes are described as typed, since a spoken
note is written down in the cloud first.

- **Tests** (fresh clone): `npm test` ran, 360 passed; `./gradlew :app:testDebugUnitTest` ran, 445 passed (22
  skipped); `npm run test:rules` ran, 11 passed; `./gradlew :app:assembleDebug` built with no `google-services.json`.
  CI green.
- **Web:** deployed.

### 2026-11-29 - e66bd75
A line with things in it but no workout ("skipped the gym, had 4 beers and a pizza") is no longer read as nothing:
when the model answers such a line with an empty note or log, the answer is asked for once more and never kept, on
the web and Android. "Skipped the gym" on a day that already has training no longer keeps that day as a rest day as
well. A session for tomorrow written in code from your own log says "Written from your log". Sample data, the tour
and Developer details look like buttons. Version 0.4.12 (versionCode 35) in `5da1e35`.

- **Measured:** seven of eight cloud answers for the beer-and-pizza line read Beer x4 and Pizza; the eighth was
  empty, and is now asked again.
- **Tests:** CI green on `e66bd75`.

### 2026-11-29 - cd69894
0.4.12 is released. It is on the web, on Google Play internal testing, and sent for Play production review (0.4.9
stays live in production until it clears), and on GitHub as release v0.4.12 with its APK. The demo video is public
on YouTube and linked from the README (a button and a Watch it section) and the project page. The README's next
steps are the iOS app on the same hybrid SDK, a paid plan for the cloud features while everything on the device stays
free, and refining the app from feedback and our own use. The repository is public, and the project is submitted.

- **Evidence:** https://www.youtube.com/watch?v=fNDAlHbVpXc (2:54, English subtitles);
  https://github.com/padmanabhan-r/Unhinged/releases/tag/v0.4.12
- **Tests:** CI green on `f61b425`, `8ff12bd`, `cfd3595` and `cd69894`.
- **Next:** the Play production review for 0.4.12.

### 2026-11-29 - 8cffe2c
The reader has a held-out test. Sixty new lines in the style of real gym notes (`shared/heldout-cases.json`) were
written after the reader was frozen at 0.4.12, without sight of its prompts, its rules or the 54 shared test lines,
and committed in `f89b62e` before the reader was first run on them. Nothing is tuned on them. The reader check in
Settings > Developer details gains a third choice, "Held-out lines", on the web and Android, and Android gains the 54
shared lines too; the reader itself is unchanged (`17cad92`, 0.4.13, versionCode 36). The README opens with why a
log matters and the design that follows (`8fcda27`), and its Real runs section leads with the held-out results
(`8cffe2c`).

- **Measured:** hosted 0.4.13, Chrome 158 on a Mac, held-out lines: **45 of 60** read exactly right on the device
  (all 60 answered on the device, median 4.9 s) and **51 of 60** in the cloud (`gemini-3.5-flash-lite`, median
  1.5 s); our rules alone read 23 of 60. Six misses on each path kept the person's own activity name with every
  number right ("Pilates reformer"); the others were per-set lists ("bench 70kg: 8, 8, 7"), "one forty kilos" read
  as 40, a Romanian deadlift read as a deadlift, and times written as "14:40" or "3x1min".
- **Failure:** "badminton for an hour and a half" came back empty on both paths. The check that drops what a small
  model made up keeps an answer only when its numbers are in the line, and this line has no number in digits or as
  a number word, so the right answer was dropped. Not fixed yet; the numbers above are from before any fix.
- **Tests:** `npm test` ran, 31 files, 360 passed; `tsc --noEmit` clean; `./gradlew :app:testDebugUnitTest` passed;
  the release bundle carries both test-line files.
- **Web:** deployed (0.4.13). **Android:** 0.4.13 on Google Play internal testing; production stays on 0.4.12, in
  review.
- **Next:** durations written in words, per-set lists and activity names, measured against the held-out lines and
  reported as after the fix.

### 2026-11-30
0.4.12 (versionCode 35) cleared Google Play's production review and is live: the Play Console lists it in Production,
available on Google Play at full roll-out in 178 countries, published on 30 November (sent for review on 29 November,
about 16:15 IST). It replaces 0.4.9 as the build anyone installs from the Play listing, and it matches release v0.4.12
on GitHub. Secret scanning and push protection are now on for the public repository.

- **Android:** 0.4.12 in production, 0.4.13 on internal testing.
- **Web:** 0.4.13, unchanged.
- **Next:** the held-out lines on a Galaxy S25, read by Gemini Nano on the phone.

### 2026-11-30
The held-out and shared lines ran on a Galaxy S25 with Gemini Nano on the phone, in airplane mode, through the
reader check in the Play build (0.4.13). The phone read 92 lines across three runs and 91 were exactly right; nothing
left the phone. A single line sent to the cloud from the same build afterwards was answered, with App Check passing.

- **Measured:** held-out lines, first run: 31 read on the phone, 30 exactly right (the 31st, "bench 70kg: 8, 8, 7",
  read differently), median 2.3 s; second run: 30 read, 30 exactly right, median 2.2 s; shared lines: 31 read, 31
  exactly right, median 2.3 s. The README's Real runs section has the table.
- **Found:** Android's on-device AI service gives one app about 30 requests in quick succession, then refuses the next
  ones for a few minutes with "ErrorCode 9" (out of usage quota), with or without Battery Saver. Each run of the whole
  set back to back stopped there, so the rest of each set has no on-phone result. Logging asks for one line at a time.
- **Android:** 0.4.12 in production, 0.4.13 on internal testing. **Web:** 0.4.13.
