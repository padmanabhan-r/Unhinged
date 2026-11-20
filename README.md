# Unhinged

A workout tracker for those who do not have a structured workout: say what you did in your own words, whether
that was lifting, a run, a game of badminton or a class, and get it back sorted and counted. An entry for [#BuildHybridAI 2026](https://firebasehybridaihackathon.devpost.com/): a generative AI app built on
the Firebase AI Logic hybrid inference SDK, which runs prompts on-device when a local model is available and falls
back to the cloud when it is not.

**Status:** early build. The web app's screens work without a model. The Android app builds, with the Log,
Today, History and Insights screens and first launch written in Kotlin and Compose and rendered to images, and it
has run on one phone. No AI model is wired in on either platform. This README will be replaced with the full
project README once the build is further along.

<img src="assets/screens/web-log.png" width="320" alt="The Log screen: a typed line of gym shorthand a typed line of badminton, curls and an activity the app does not know, drawn as an amber route dropping from the Sport dial; the unknown activity asks which of the four lines it is on." />

<img src="assets/screens/web-desktop-log.png" width="820" alt="The desktop layout: navigation on the left, a mixed session drawn as a route in the middle, four dials across the top for the week, and the map of the four lines on the right." />

## What works today

- **Log** (web): type gym shorthand such as `bench 4x8 @60, ohp 3x10 @30, laterals 3x15` and it is drawn as a
  route, one station per lift, while you type. A weight you did not type is filled from your last session and
  flagged as a guess to confirm or change. Saving keeps the session in the browser.
- **Fix anything with a tap** (web): tap a lift's name, its sets and reps or its weight and the station opens into
  an editor in place. A lift can also be added or removed by hand, so logging works with no model at all. A lift
  the app does not know asks which line it belongs on.
- **Time, not only sets** (web): `pilates 50 min` or `gym 1 hr` is saved as a block of time with no sets, drawn
  as a long station on the route. Lifts and timed activities mix in one session.
- **History** (web): saved sessions grouped by day, newest first. A session can be changed on the same confirm
  sheet, or deleted with a few seconds to undo.
- **Four lines for everything you do** (web): Strength, Cardio, Sport and Mobility. A planned session, a random
  workout and a random game all land on one of them. Sport and cardio are read from plain words: `badminton 1 hr`,
  `played football for 90 min`, `ran 5k in 28 min`. An activity the app does not know asks once which line it is
  on, and remembers.
- **Dials** (web): four rings across the top, one per line in its own colour, show the week. Strength counts
  sets; Cardio, Sport and Mobility count minutes. Each ring fills by how many of the week's seven days that line
  was active. Today's route drops out from under its line's dial.
- **Insights** (web): the week as the four lines. Strength carries push, pull, legs and core as stations, one
  tick per set, with each muscle's sets and how long since it was trained listed under its part of the body.
  Cardio, Sport and Mobility carry whatever was done on them, in minutes. Below, the best logged set of each
  lift. Every number is counted in code (`web/src/lib/insights.ts`), never by a model.
- **Today** (web): the session suggested for today as a planned route, with why it was chosen and where it was
  written. "Start this session" lays it on the confirm sheet to check and save. The suggestion itself is not
  generated yet; the screen works from a stored one, including the sample.
- **First launch** (web): what the app is, shown by example, and "Try with sample data": nine past sessions (lifting, a run, a game of badminton,
  two classes) and a suggested session, marked as sample on every screen and removed in one tap.
- **Desktop layout** (web): on a wide screen, navigation sits on the left, the screen in use in the middle, and
  the week's map on the right, updating as you save.
- The reading is done by a rule-based parser for clean shorthand (`web/src/lib/parse.ts`). It will stay as the
  instant path and the fallback when no model is available.
- A shared test set of 53 lines (`shared/shorthand-cases.json`) scores any reader. The rule-based parser
  reads 25 of them, including every clean line; the rest is the on-device model's job.

## Android, so far

The Android app in `android/` is native Kotlin with Jetpack Compose. The reader, the lift and class tables, the
confirm-sheet logic, the week's numbers and the sample data are ported from the web app with the same record
shapes, and both readers are held to one shared list of test lines (`shared/rules-passing.json`, 25 of 53). The Log, Today,
History and Insights screens and first launch are built in the same look.

<img src="assets/screens/android-render-log.png" width="300" alt="The Android Log screen rendered from the Compose code: four dials for the week (Strength, Cardio, Sport, Mobility), an amber route with an hour of badminton, a set of curls, and an activity the app does not know asking which line it is on." />

That image is rendered from the Compose code on a computer by the screenshot tests; it is not a capture from a
phone. The same build has been installed and run on a OnePlus 11R: a release-speed build cold-started in about half a
second and held a 50th percentile frame time of 8 ms and a 90th of 16 ms at 120 Hz.

## Not built yet

- On-device and cloud inference through Firebase AI Logic, with App Check.
- Writing tomorrow's session (cloud), voice input and plan import.
- Everything on Android that needs a real phone to check.

## Run the web app

Needs Node 20 or newer.

```bash
cd web
npm install
npm run dev     # then open the URL it prints
npm test        # unit tests: the reader, the confirm sheet, storage
```

## Build the Android app

Needs a JDK 17 or newer and the Android SDK (Android Studio provides both).

```bash
cd android
./gradlew :app:testDebugUnitTest   # unit tests, and screen renders into app/build/shots
./gradlew :app:assembleDebug       # the debug app, in app/build/outputs/apk/debug
```

## Licence

[Apache-2.0](LICENSE)
