<div align="center">

<img src="assets/banner.jpg" width="100%" alt="Unhinged: a workout tracker for those with no structured workout. Two phone screens show a typed session drawn as a route under four dials for Strength, Cardio, Sport and Mobility, and the week drawn as four lines." />

# Unhinged

[![Open the web app](https://img.shields.io/badge/Open_the_web_app-unhinged--log.web.app-e23b2e?style=for-the-badge&labelColor=0b0e14)](https://unhinged-log.web.app)
[![Devlog](https://img.shields.io/badge/Devlog-build_history-f4f1e8?style=for-the-badge&labelColor=0b0e14)](devlog.md)
[![Product brief](https://img.shields.io/badge/Product_brief-what_it_is-e23b2e?style=for-the-badge&labelColor=0b0e14)](PRODUCT.md)
[![Privacy](https://img.shields.io/badge/Privacy-what_leaves_the_device-1f9d55?style=for-the-badge&labelColor=0b0e14)](https://unhinged-log.web.app/privacy)

![Event](https://img.shields.io/badge/%23BuildHybridAI-2026-f2a900?style=flat-square&labelColor=0b0e14)
![Platforms](https://img.shields.io/badge/platforms-Web_%7C_Android-2f6bff?style=flat-square&labelColor=0b0e14)
![Status](https://img.shields.io/badge/status-in_development-f2a900?style=flat-square&labelColor=0b0e14)
![Tests](https://img.shields.io/badge/tests-103_web_%7C_80_Android-1f9d55?style=flat-square&labelColor=0b0e14)
[![Live](https://img.shields.io/badge/live-unhinged--log.web.app-2f6bff?style=flat-square&labelColor=0b0e14)](https://unhinged-log.web.app)
![Licence](https://img.shields.io/badge/licence-Apache--2.0-f4f1e8?style=flat-square&labelColor=0b0e14)

<table align="center">
  <tr>
    <td align="center" valign="top" width="230">
      <img src="assets/logos/kotlin.svg" width="56" height="56" alt="Kotlin" /><br />
      <b>Kotlin and Jetpack Compose</b><br />
      <sub>The Android app. Native, with every screen drawn in Compose and no stock components.</sub>
    </td>
    <td align="center" valign="top" width="230">
      <img src="assets/logos/react.svg" width="56" height="56" alt="React" /><br />
      <b>React and TypeScript</b><br />
      <sub>The web app. The same screens for desktop Chrome, sharing one set of test lines with Android.</sub>
    </td>
    <td align="center" valign="top" width="230">
      <img src="assets/logos/firebase.svg" width="56" height="56" alt="Firebase" /><br />
      <b>Firebase AI Logic</b><br />
      <sub>The model layer. Reads messy lines on the device first, with the cloud as fallback.</sub>
    </td>
  </tr>
</table>

![React](https://img.shields.io/badge/React-19-61dafb?style=flat-square&labelColor=0b0e14)
![TypeScript](https://img.shields.io/badge/TypeScript-7-3178c6?style=flat-square&labelColor=0b0e14)
![Vite](https://img.shields.io/badge/Vite-8-f2a900?style=flat-square&labelColor=0b0e14)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7f52ff?style=flat-square&labelColor=0b0e14)
![Compose](https://img.shields.io/badge/Compose_BOM-2026.11-4285f4?style=flat-square&labelColor=0b0e14)
![Android](https://img.shields.io/badge/Android-API_26+-1f9d55?style=flat-square&labelColor=0b0e14)

</div>

Unhinged is a workout tracker for those who do not have a structured workout. Some days you lift, some days it is
a run, a game of badminton or a Pilates class, and no week looks like the last. Other trackers assume a programme
and hand you a form. Here you say what you did in your own words, and it comes back sorted onto four lines and
counted, for you to check before anything is saved.

It is being built for [#BuildHybridAI 2026](https://firebasehybridaihackathon.devpost.com/), where apps run
generative AI on the device and fall back to the cloud through the Firebase AI Logic SDK. This repository holds the
web app and the Android app as they stand today. Clean shorthand is read by plain code with no model; messier lines,
and tomorrow's session, go through Firebase AI Logic, on the device where it can and in the cloud where it cannot.

## The problem

Form-based trackers ask for a plan up front, then a lift picked from a list, then a number in every box, one set at
a time. That suits someone following a programme. It does not suit someone who did whatever the day allowed, and it
has no place at all for the game of football that replaced the gym. So unstructured training goes unlogged, or into
a notes app that cannot add anything up.

## How it works

1. **Say it the way you would text it.** `bench 4x8 @60, laterals 3x15, badminton 1 hr`. As you type, a route
   draws itself: a station for each lift with one tick per set, and a long station for anything measured in time.
2. **It lands on one of four lines.** Strength, Cardio, Sport and Mobility cover everything you might do. Strength
   counts sets; the other three count minutes. A planned session, a random workout and a random game all end up in
   the same place.
3. **Messy lines go to a model.** The rules read clean shorthand instantly. Anything they cannot place, such as
   "four sets of eight on bench at sixty", a typo, or a different weight on each set, goes to a model through Firebase
   AI Logic: on the device where it can run, in the cloud where it cannot. Each station it read says which.
4. **Guesses are shown, never hidden.** A weight you did not type is filled from last time and drawn dashed until
   you confirm it. An activity the app has not seen asks once which line it is on, then remembers.
5. **Fix anything with a tap.** Tap a name, a weight or the sets and the station opens into an editor in place.
   You can add or remove a lift or an activity by hand, so nothing depends on the reader getting it right.

| Typed, read and waiting for one check | A station opened for fixing |
|---|---|
| <img src="assets/screens/web-log.jpg" alt="The Log screen: four dials for the week, then an amber route with Bench press 60 kg, Lateral raise with a guessed 8 kg waiting to be confirmed, and an hour of badminton as a long station." /> | <img src="assets/screens/web-editor.jpg" alt="The same screen with the Bench press station opened into an editor: lift name, steppers for sets, reps and weight, and Remove and Done buttons." /> |

6. **The dials are the week.** One ring per line. The number is what you did on that line; the ring fills by how
   many of the seven days it was active. It is a fraction of the week, not progress toward a target someone else
   set.
7. **Insights is the same four lines, opened up.** Strength carries push, pull, legs and core as stations, with
   each muscle's sets and how long since it was trained. Cardio, Sport and Mobility carry whatever you did on them.
   Below that, the best logged set of every lift.

| The week as four lines | Every session, by day |
|---|---|
| <img src="assets/screens/web-insights.jpg" alt="The Insights screen: this week's dials, then the Strength line with Push, Pull, Legs and Core as stations with set ticks and each muscle's sets listed beneath." /> | <img src="assets/screens/web-history.jpg" alt="The History screen: sessions grouped under Today, Yesterday and earlier dates, each with its line, the words as typed, its lifts and activities, and Change and Delete." /> |

8. **Today holds the next session.** A suggested session is drawn as a planned route with the reason it was
   chosen. One tap lays it on the same sheet to check and save as done. It is written in the cloud from 5 pm, once a
   day while online, or on request: the model sees only counts from the last four weeks (no words as typed, no
   dates, nothing about the body), picks lifts, sets and reps or an activity, and each weight is filled in code from
   your own history. It is stored, so it reads in the gym with no signal.
9. **It always says where reading happens.** On the device, the device model still downloading, no device model,
   offline, the free cloud allowance used up, or the cloud refusing the app: the Log screen says which, and what
   still works. A line that cannot be read yet stays on the route until it can.
10. **Anything a model wrote can be reported.** Every station the model read and every written session has a Report
    control (Wrong or Inappropriate), kept with what the model was given and what it said.

| A suggested session, ready to start | First launch |
|---|---|
| <img src="assets/screens/web-today.jpg" alt="The Today screen showing sample data: a planned route of four lifts on the Strength line with the reason it was chosen, and a Start this session button." /> | <img src="assets/screens/web-welcome.jpg" alt="The first-launch screen: the product's one-line description, an example of a typed line becoming two stations, and buttons to start logging or try with sample data." /> |

On a wide screen the app stops being a phone column: navigation on the left, the screen in use in the middle, and
the week's map on the right, updating as you save.

<img src="assets/screens/web-desktop.jpg" width="100%" alt="The desktop layout: navigation on the left, a typed session drawn as a route under the four dials in the middle, and the map of the four lines on the right." />

### On Android

The Android app is native Kotlin with every screen drawn in Jetpack Compose. These two are captures from a OnePlus
11R, with the system status bar cropped off.

| Log, with an activity the app has not seen | Insights, with sample data |
|---|---|
| <img src="assets/screens/android-phone-log.jpg" alt="The Android Log screen on a phone: an amber route with an hour of badminton, a set of curls, and Aerial hoop as a dashed station asking which line it is on." /> | <img src="assets/screens/android-phone-insights.jpg" alt="The Android Insights screen on a phone: this week's dials, then the Strength line with Push, Pull, Legs and Core and a kettlebell session in minutes." /> |

## Real runs

Measured on 20 and 21 November 2026.

| What | Result | How it was measured |
|---|---|---|
| Lines read correctly, rules then the model | **52 of 53** with the model on the device (Chrome), **51 of 53** with the model in the cloud; the rules alone read **39** | `shared/shorthand-cases.json`; device path in Chrome, cloud path with `npm run eval:cloud` |
| Time for the model to read a line the rules could not | Median **about 2.4 s** on both paths (14 of the 53 lines need it) | Same runs |
| Same reading on both platforms | Web and Android rules read exactly the same 39 lines | `shared/rules-passing.json`, checked by both test suites |
| Unit tests | 103 pass on the web, 80 pass on Android | `npm test`; `./gradlew :app:testDebugUnitTest` |
| Cold start on a phone | 499 ms | OnePlus 11R, Android 16, release-speed build, `adb shell am start -W` |
| Frame time on a phone at 120 Hz | 50th percentile 8 ms, 90th 16 ms, 99th 26 ms; 3.1% of 581 frames slow | Same phone and build, every screen with scrolling and typing, `adb shell dumpsys gfxinfo` |
| One prompt through Firebase AI Logic | Chrome on a Mac, on the device: **587 ms**. Same prompt in the cloud (`gemini-3.5-flash-lite`): 2,285 ms on the Mac, 3,395 ms on a phone with no on-device model | The app's "Where the reading happens" check, on unhinged-log.web.app and the Android debug build |

The rules read clean shorthand instantly with no model. The model takes the rest: other word orders, spoken numbers,
typos the rules cannot place, and anything else, and its answer is checked in code before it reaches the sheet.

## The tech, part by part

| Part | Built with | What it does |
|---|---|---|
| Reader | Plain code, no model: `web/src/lib/parse.ts`, `android/.../core/Parse.kt` | Turns clean shorthand into lifts and timed activities as you type. The instant path, and the fallback when no model is available |
| Model reader | Firebase AI Logic, PREFER_ON_DEVICE: the device's built-in model, else `gemini-3.5-flash-lite`; `web/src/lib/modelReader.ts`, `web/src/lib/ai.ts`, `android/.../core/ModelReader.kt`, `android/.../ai/ReadingModel.kt` | Reads the parts the rules cannot, as JSON in a fixed shape that code checks before use. A note about the body is removed before anything is sent |
| Tomorrow's session | Firebase AI Logic, PREFER_IN_CLOUD, `gemini-3.5-flash-lite`; `web/src/lib/tomorrow.ts`, `android/.../core/Tomorrow.kt` | Counts the last 28 days in code, asks the model for tomorrow from those counts alone, checks its answer and fills weights from history. Measured: 3.4 s in the cloud |
| Reader state | `web/src/lib/readerStatus.ts`, `android/.../core/ReaderStatus.kt` | Works out where reading can happen now from the device model, the connection and the last cloud answer |
| Usage guard | `web/src/lib/budget.ts`, `android/.../core/Budget.kt` | Gives each browser or phone 40 cloud calls a day, a share of the project's free tier (500 requests a day, 15 a minute), and keeps the last 300 lines read so the same line is never sent twice |
| Latency traces | Firebase Performance Monitoring; `web/src/lib/perf.ts`, `android/.../ai/ReadingModel.kt` | Times every model call as `model_read` or `model_plan`, labelled on-device, cloud or cache. No workout text is sent |
| Lift and activity tables | `web/src/lib/lifts.ts`, `classes.ts`; `core/Lifts.kt`, `Classes.kt` | Maps what people type to a lift, its part of the body and muscle, or an activity and its line |
| Confirm sheet | `web/src/lib/sheet.ts`, `web/src/screens/Log.tsx`; `ui/LogState.kt`, `ui/LogScreen.kt` | Lays the user's changes over the reading, flags what still needs a glance, builds the session to save |
| The week's numbers | `web/src/lib/insights.ts`; `core/Insights.kt` | Sets per muscle and part of the body, minutes and active days per line, days since, best lifts. Counted in code, never by a model |
| Storage | `web/src/lib/storage.ts`; `core/Storage.kt` | Records behind an interface: the browser's storage on the web, files in the app's own storage on Android. Body notes have a separate private store |
| Web app | React 19, TypeScript 7, Vite 8, Vitest | Phone and desktop layouts in `web/src/screens/` |
| Android app | Kotlin 2.4, Jetpack Compose (BOM 2026.11.01), Android Gradle plugin 9.5.1, minimum API 26 | Screens in `android/app/src/main/java/site/hammerlimbo/unhinged/ui/`, drawn on a Canvas with no Material components |
| Screen renders | Roborazzi on Robolectric | Renders every Android screen to an image during the unit tests, with no phone attached; with `STORE_SHOTS=1`, the Google Play images at phone and tablet sizes |
| Shared test set | `shared/shorthand-cases.json`, `shared/rules-passing.json` | 53 lines with what each should be read as, and the list both readers must pass |
| Hosting | Firebase Hosting, `firebase.json` | Serves the web app at unhinged-log.web.app |
| Continuous integration | GitHub Actions, `.github/workflows/ci.yml` | Lint, tests and build for the web; unit tests and a debug build for Android |
| App Check | Firebase App Check: reCAPTCHA Enterprise on the web, Play Integrity on Android, debug tokens for development; `web/src/lib/firebase.ts`, `android/.../UnhingedApp.kt` | Proves requests come from these apps, so the Gemini API behind Firebase AI Logic cannot be called with our config by anyone else. Enforced |

Every model call goes through Firebase AI Logic hybrid inference, on the device where a model is available and in the
cloud otherwise, behind Firebase App Check, and each one is timed by where it was served.

## Run it yourself

**Web.** Needs Node 20 or newer.

```bash
git clone https://github.com/padmanabhan-r/Unhinged.git
cd Unhinged/web
npm ci
npm run dev      # then open the URL it prints
npm test         # unit tests
```

The hosted copy is at [unhinged-log.web.app](https://unhinged-log.web.app). To deploy your own, with the Firebase CLI
signed in and `.firebaserc` pointing at your project:

```bash
cd web && npm run build && cd ..
firebase deploy --only hosting
```

**Android.** Needs JDK 17 or newer and the Android SDK (Android Studio provides both).

```bash
cd Unhinged/android
./gradlew :app:testDebugUnitTest   # unit tests, and screen renders into app/build/shots
./gradlew :app:assembleDebug       # the debug app, in app/build/outputs/apk/debug
./gradlew :app:assemblePerf        # the release-speed build used for frame timing
./gradlew :app:bundleRelease       # the Play bundle; signed only where the upload key is present
```

Release builds are signed with an upload key kept outside the repository, read from
`~/.config/hammerlimbo/keys/unhinged-upload.properties` or the file `UNHINGED_SIGNING` points to. Without it the
release build is left unsigned, so a fresh clone still builds.

Both apps run fully without Firebase. To connect your own Firebase project, copy `web/.env.example` to
`web/.env.local` and fill it in, and put your Android app's `google-services.json` in `android/app/`. Neither file
is committed.

| Variable (web) | For |
|---|---|
| `VITE_FIREBASE_API_KEY`, `VITE_FIREBASE_AUTH_DOMAIN`, `VITE_FIREBASE_PROJECT_ID`, `VITE_FIREBASE_STORAGE_BUCKET`, `VITE_FIREBASE_MESSAGING_SENDER_ID`, `VITE_FIREBASE_APP_ID` | Your Firebase web app's config, from Project settings |
| `VITE_RECAPTCHA_SITE_KEY` | The reCAPTCHA Enterprise key registered with App Check for your web app |
| `VITE_APPCHECK_DEBUG_TOKEN` | Optional, local development only: an App Check debug token registered in the console |

On Android, builds made on a computer use the App Check debug provider: the token is printed to the log on first
run, and is registered under App Check > Apps > Manage debug tokens. The release build uses Play Integrity.

## Status and limits

Working on both platforms: typed logging read by rules and then by a model, the confirm sheet with editing by hand,
timed activities, the four lines and their dials, History with change, delete and undo, Insights, tomorrow's session
written in the cloud, the reader's state on the Log screen, reporting a model's answer, and first launch with sample
data that is labelled and removed in one tap. The privacy policy is at
[unhinged-log.web.app/privacy](https://unhinged-log.web.app/privacy).

- The model reader, tomorrow's session and the reader states have been measured on the web. On Android they pass
  their unit tests and have not yet been run on a phone.

- A weight said relative to last time ("up 2.5 from last time") is not read yet; it can be fixed with a tap.
- The model reader needs Chrome's built-in model or a supported phone for the on-device path; elsewhere it reads in
  the cloud, which needs a connection.
- Each browser or phone gets 40 cloud calls a day. After that the rules and the device model still read, and the
  Log screen says the cloud allowance is used up.
- Weights are in kilograms and the reader is English only.
- A session is stored in the browser or on the phone it was logged on. Nothing syncs between devices yet.

## Next steps

- **Body notes.** Weight, niggles and how it felt, read on the device only and never sent anywhere.
- **Voice and plan import.** Hold the mic and say it; import a plan from a photo or a PDF.
- **Sync.** Sign in, and the same sessions on the web and the phone.
- **Google Play.** The app, its store listing, every declaration and the first signed bundle are in Play Console,
  ready for review.
- **Reports collected.** Reports are kept on the device for now; sync will collect them.

## Repository

| Path | What it is |
|---|---|
| `web/` | The web app: React, TypeScript, Vite |
| `android/` | The Android app: Kotlin, Jetpack Compose |
| `shared/` | The test lines both platforms read, and the list each must pass |
| `assets/` | Banner, screenshots and logos used in this README; `assets/src/banner.html` is the banner's source; `assets/store/` holds the Play icon and feature graphic and their HTML |
| `PRODUCT.md` | Who it is for, what it does, and the principles it is built on |
| `devlog.md` | What was built each day, with decisions and measurements |
| `firebase.json`, `.firebaserc` | Firebase Hosting and the project the CLI deploys to |
| `.github/workflows/ci.yml` | Continuous integration for both platforms |

```bash
cd web && npm run lint && npm test && npm run build
cd android && ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

## License

[Apache-2.0](LICENSE)
