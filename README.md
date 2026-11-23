<div align="center">

<img src="assets/banner.jpg" width="100%" alt="Unhinged, The Workout Tracker. No plan. Still counts. Two phone screens: a typed session drawn as a route under four dials, with the bench press and lateral raise on the red Strength line and badminton on the amber Sport line, and the week drawn as four lines." />

# Unhinged - The Workout Tracker

### No plan. Still counts.

[![Get it on Google Play](https://img.shields.io/badge/Get_it_on-Google_Play-1f9d55?style=for-the-badge&labelColor=0b0e14)](https://play.google.com/store/apps/details?id=site.hammerlimbo.unhinged)
[![Open the web app](https://img.shields.io/badge/Open_the_web_app-unhinged--log.web.app-e23b2e?style=for-the-badge&labelColor=0b0e14)](https://unhinged-log.web.app)
[![Devlog](https://img.shields.io/badge/Devlog-build_history-f4f1e8?style=for-the-badge&labelColor=0b0e14)](devlog.md)
[![Product brief](https://img.shields.io/badge/Product_brief-what_it_is-e23b2e?style=for-the-badge&labelColor=0b0e14)](PRODUCT.md)
[![Privacy](https://img.shields.io/badge/Privacy-what_leaves_the_device-1f9d55?style=for-the-badge&labelColor=0b0e14)](https://unhinged-log.web.app/privacy)
[![Android APK](https://img.shields.io/badge/Android_APK-v0.3.0-f2a900?style=for-the-badge&labelColor=0b0e14)](https://github.com/padmanabhan-r/Unhinged/releases/tag/v0.3.0)

![Event](https://img.shields.io/badge/%23BuildHybridAI-2026-f2a900?style=flat-square&labelColor=0b0e14)
![Platforms](https://img.shields.io/badge/platforms-Web_%7C_Android-2f6bff?style=flat-square&labelColor=0b0e14)
![Status](https://img.shields.io/badge/status-live_on_Google_Play-1f9d55?style=flat-square&labelColor=0b0e14)
![Tests](https://img.shields.io/badge/tests-209_web_%7C_282_Android_%7C_11_rules-1f9d55?style=flat-square&labelColor=0b0e14)
[![Release](https://img.shields.io/badge/release-v0.3.0-f4f1e8?style=flat-square&labelColor=0b0e14)](https://github.com/padmanabhan-r/Unhinged/releases/tag/v0.3.0)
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

<a href="https://play.google.com/store/apps/details?id=site.hammerlimbo.unhinged"><img src="assets/store/play-qr.png" width="132" alt="QR code that opens Unhinged - The Workout Tracker on Google Play" /></a><br />
<sub>Scan to install on Android, from Google Play</sub>

![React](https://img.shields.io/badge/React-19-61dafb?style=flat-square&labelColor=0b0e14)
![TypeScript](https://img.shields.io/badge/TypeScript-7-3178c6?style=flat-square&labelColor=0b0e14)
![Vite](https://img.shields.io/badge/Vite-8-f2a900?style=flat-square&labelColor=0b0e14)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7f52ff?style=flat-square&labelColor=0b0e14)
![Compose](https://img.shields.io/badge/Compose_BOM-2026.11-4285f4?style=flat-square&labelColor=0b0e14)
![Android](https://img.shields.io/badge/Android-API_26+-1f9d55?style=flat-square&labelColor=0b0e14)

</div>

Unhinged is a workout tracker for people who train however the day allows. Some days you lift, some days it is
a run, a game of badminton or a Pilates class, and no week looks like the last. Other trackers assume a programme
and hand you a form. Here you say what you did in your own words, and it comes back sorted onto four lines and
counted, for you to check before anything is saved.

It is being built for [#BuildHybridAI 2026](https://firebasehybridaihackathon.devpost.com/), where apps run
generative AI on the device and fall back to the cloud through the Firebase AI Logic SDK. This repository holds the
web app and the Android app as they stand today. Every line goes through Firebase AI Logic and comes back in one fixed
schema, on the device where it can and in the cloud where it cannot; plain code reads clean shorthand instantly while
it does, and stands in when no model can be asked. What you say about your
body is read on the device only and never leaves it. Tomorrow's session, a spoken line and a photographed plan are
read in the cloud. Where each answer was made is plumbing a person logging a workout does not need, so it is
hidden; one switch under Settings, Developer details, labels every answer with it, for a demo or a judge. Signing in
with Google is offered, never required, and keeps one log in step between the phone and the web.

## The problem

Form-based trackers ask for a plan up front, then a lift picked from a list, then a number in every box, one set at
a time. That suits someone following a programme. It does not suit someone who did whatever the day allowed, and it
has no place at all for the game of football that replaced the gym. So unstructured training goes unlogged, or into
a notes app that cannot add anything up.

## How it works

1. **Say it the way you would text it.** `bench 4x8 @60, laterals 3x15, badminton 1 hr`. As you type, a route
   draws itself: a station for each lift with one tick per set, and a long station for anything measured in time.
2. **Or say it out loud.** Tap the mic, speak, tap again (or hold it and let go). The recording is written down in the cloud and the words land in
   the box to be checked like typed ones. The app asks once first, because speaking sends everything said off the
   device.
3. **It lands on one of four lines.** Strength, Cardio, Sport and Mobility cover everything you might do. Strength
   counts sets; the other three count minutes. Every station is drawn in its own line's colour, so a session that
   mixes a bench press, a game of badminton and a run changes colour along the route. A planned session, a random
   workout and a random game all end up in the same place.
4. **The whole line goes to a model, and comes back structured.** "did chest and triceps for an hour", "four sets of
   eight on bench at sixty, then 20 min on the bike": once the line is finished (Done or Enter, the keyboard closed,
   the mic stopped, or two seconds without typing), it goes through Firebase AI Logic (on
   the device where it can run, in the cloud where it cannot) and comes back in one fixed schema: what the line is for
   (logging, a note, a question) and each lift or activity with its sets, reps, weight or minutes. With "Show where
   each answer was made" on, each station says where it was read. The rules show clean shorthand instantly meanwhile, and a line with nothing to log says why.
5. **What you say about your body stays on the device.** "left knee felt twingy", "weighed 72.4" and "felt heavy"
   are split off the line before anything is read, shown apart with a lock, and kept in their own store. Only the
   on-device model ever reads them, and only when the app's own check finds one. The cloud never sees them.
6. **Guesses are shown, never hidden.** A weight you did not type is filled from last time and drawn dashed until
   you confirm it. An activity the app has not seen asks once which line it is on, then remembers.
7. **Fix anything with a tap.** Tap a name, a weight or the sets and the station opens into an editor in place.
   You can add or remove a lift or an activity by hand, so nothing depends on the reader getting it right.

| A station opened for fixing |
|---|
| <img width="50%" src="assets/screens/web-editor.jpg" alt="The Log screen with the Bench press station opened into an editor in place: lift name, steppers for sets, reps and weight, a reps or time switch, and Remove and Done buttons." /> |

| A messy line read on the device, and a note kept apart | A lift marked from that note the next day |
|---|---|
| <img src="assets/screens/web-notes.jpg" alt="The Log screen in Chrome on a Mac: Squat read by the rules and Bench press tagged Read on this device, both on the red Strength line, an hour of badminton on the amber Sport line, and a dashed card with a lock reading Note about your body, kept on this device: left knee felt twingy on the way down." /> | <img src="assets/screens/web-today-noted.jpg" alt="The Plan screen: tomorrow's session written in the cloud. Under Squat a line with a lock says You noted your left knee today, with Swap for Lateral raise and Leave it out. Below, a card lists what is remembered on this device, with Gone now." /> |

8. **The dials are the week.** One ring per line. The number is what you did on that line; the ring fills by how
   many of the seven days it was active. It is a fraction of the week, not progress toward a target someone else
   set. Under each dial is your usual: the average of the four complete weeks before this one, with an arrow when
   this week is well above or below it. Under the dials, the week is drawn as seven stations, each filled in the
   colours of the lines trained that day, with rest drawn as a station too.
9. **Home opens on how you are doing.** A sentence on the week so far: the facts are counted in code (active days
   against last week, sets and minutes against a usual week), and a model phrases them, on the device where it can
   and in the cloud where it cannot (labelled as such when the switch is on). With no model to ask, a sentence written by code
   stands. Under it, the dials, then **Needs attention**: a part of the body left more than a week, push far ahead
   of pull, a week well above your usual, seven days with no rest, or two weeks on one line only. These are
   observations, never advice. Then the next session, and the week map: Strength carries push, pull, legs and core
   as stations, with each muscle's sets and how long since it was trained, and the best logged set of every lift.

| Home on a Monday, with eight weeks of sample data | Further down: what needs attention, and tomorrow |
|---|---|
| <img src="assets/screens/web-home.jpg" alt="Home in Chrome on a Mac: How you're doing, one active day so far this week against five last week, pull last trained ten days ago; the four dials with this morning's 27 minute run on Cardio and the usual under each dial, such as Usual 33 with a down arrow on Strength; the week as seven stations with Monday filled blue; and Needs attention." /> | <img src="assets/screens/web-week.jpg" alt="Further down Home: Needs attention, Pull last trained 10 days ago and Core last trained 17 days ago; Next session, Tomorrow, back and biceps last trained over a week ago, with Barbell row 4 x 10 at 50 kg, Lat pulldown and Pull-ups; and the week map's header, This week." /> |

**Every number opens.** Tap a dial and its line opens: a large dial, your usual, a sentence counted in code, the
parts of the body (or, on the other lines, each activity with its minutes), push against pull on a bar centred on
even, and eight weeks of bars over your usual range, with a stepper to look at earlier weeks. Every lift on the line
opens its own page: the best set, an estimated one-rep max (from sets of ten or fewer, labelled as an estimate), the
top set over time with the estimate dashed above it, the three best sets, and every session with the change since the
time before. A lift that beats everything before it gets a "New best" plate on the Log screen and in History. All of
it is counted in code; nothing here is asked of a model.

| Strength, opened from its dial (last week, early on a Monday) | Eight weeks over your usual range, and every lift |
|---|---|
| <img src="assets/screens/web-strength.jpg" alt="The Strength page: a large red dial reading 31 sets with Usual 32, active 3 of 7 days, the sentence 31 sets last week, about your usual 32, then by part of the body Push 20 sets with Usual 10 and an up arrow, Pull 0, Legs 11, with how long since each, along a red line down the left with a station for each section." /> | <img src="assets/screens/web-strength-chart.jpg" alt="Further down the Strength page: push against pull on a bar centred on even, Push 20 and Pull 0; sets per week for eight weeks as red bars over a pale band for the usual range with a dashed line at the usual week, the latest bar brightest; then the lifts, Bench press with top 62.5 kg x 5 over 7 times and Overhead press." /> |

| Bench press, opened from Strength | A new best, on the Log screen |
|---|---|
| <img src="assets/screens/web-bench.jpg" alt="The Bench press page: best 62.5 kg x 5 and an estimated one-rep max of 76 kg; every time, the top set as a red line of stations rising to 62.5 with the estimated one-rep max dashed above it at 73, and a tick per set under each session; then best sets, 62.5 kg x 5, 60 kg x 8 and 57.5 kg x 8 with their dates." /> | <img src="assets/screens/web-log.jpg" alt="The Log screen: bench 5x5 at 65 kg read as Bench press with a New best plate on the red Strength line, then Lateral raise with a guessed 8 kg waiting to be confirmed, under the four dials, with the line as typed in the box and the mic beside it." /> |

10. **Plan holds the next session, and it is yours to change.** A suggested session is drawn as a planned route with
    the reason it was chosen. One tap lays it on the same sheet to check and save as done. It is written in the cloud
    from 5 pm, once a day while online, or on request ("Write it for me"): the model sees only counts from the last
    four weeks (no words as typed, no dates, nothing about the body), picks lifts, sets and reps or an activity, and
    each weight is filled in code from your own history. It is stored, so it reads in the gym with no signal. "Edit
    this session" and "Type your own" open the same sheet as the Log screen, read the same way, and save it as that
    day's session, marked "Set by you"; the evening's writing never overwrites it.
11. **A sore knee is remembered, not judged.** After the session arrives from the cloud, the device marks the lifts
    a note from the last week touches and offers a swap from your own history, or to leave the lift out. It says
    what you noted and when. It does not diagnose and does not advise, and "Gone now" stops it.
12. **Bring your own plan.** Import a training plan from a photo or a PDF. It is read in the cloud, shown for you
    to check, and saved only when you say so. Each evening's session then picks the day of it that suits.
13. **It says what a person needs to know, and keeps the plumbing folded away.** Offline with no device model, the
    free cloud allowance used up, or the cloud refusing the app: the Log screen says so, and what still works. A line
    that cannot be read yet stays on the route until it can. That notes about the body stay on the device, and that
    speaking sends a recording to the cloud, are always said. Settings keeps to where data is kept, the cloud copy and
    the terms; the model names, inference modes, Remote Config, a one-tap check and the switch that labels every
    answer with where it was made sit under a small "Developer details" at the bottom.
14. **Anything a model wrote can be reported.** Every station the model read, every written session and every
    imported plan has a Report control (Wrong or Inappropriate). The report reaches us with what the model was
    given and what it said.
15. **Your log lives on your device, and on every device you sign in on.** Signing in with Google is offered at the
    end of the first-run tour and in Settings, never required. Once signed in, the log syncs both ways between the
    phone and the web through Firestore, under your own account: each device keeps what both sides last agreed on, so
    a deletion on one device is a deletion on the other, and a change made on two is settled by the later one. Notes
    about the body never leave the device they were written on. Sign out keeps the log on the device; Delete my
    account erases the account and everything in it, and an account emptied elsewhere stops syncing rather than
    emptying this device.
16. **The first run explains itself.** The web address opens on a front page that shows a line becoming stations;
    the app itself is at `/app`, and anyone with workouts already saved goes straight there. The first open is a
    five-page tour drawn from the app's own pieces, ending with the offer to sign in. An empty Home offers two ways
    in (log a workout, plan a session), example lines to tap, and eight weeks of labelled sample data.

| Tomorrow, written in the cloud for the week you had | Yours to change |
|---|---|
| <img src="assets/screens/web-plan-next.jpg" alt="The Plan screen: Tomorrow on the Strength line, Pull exercises have rested longest this week, written in the cloud on Mon 23 Nov at 14:08 with a Report control, then Barbell row 3 x 8 at 47.5 kg, Lat pulldown 3 x 10 and Face pull marked Your call, and a Do it now instead button." /> | <img src="assets/screens/web-change.jpg" alt="Further down the Plan screen: 3 lifts, 9 sets, then Change the plan with four buttons, Edit this session, Type your own, Import a plan (photo or PDF) with a line saying the file is sent to the cloud to be read and not kept, and Write it for me." /> |

| A plan read from a photo | Every session, by day |
|---|---|
| <img src="assets/screens/web-plan.jpg" alt="An imported plan on the Plan screen: Upper / Lower, 4 days, each day listed with its lifts, sets and reps, with Replace it and Remove it, and a line saying the photo or PDF is sent to the cloud to be read and is not kept." /> | <img src="assets/screens/web-history.jpg" alt="The History screen: sessions grouped under Yesterday and earlier dates, each with the line it is on in that line's colour, the words as typed, its lifts and activities, and Change and Delete." /> |

| Settings: the account, your data and the terms | Developer details, opened |
|---|---|
| <img src="assets/screens/web-settings.jpg" alt="Settings: Account, with Sign in to keep your log on your phone and on the web and a Continue with Google button; Your data, with Your log on this device and Notes about your body on this device only, never sent; About with the adults-only and no-medical-advice line, a Privacy policy link and Version 0.3.0; Show the tour again." /> | <img src="assets/screens/web-dev.jpg" alt="Developer details at the bottom of Settings: Ready on this device, gemini-3.5-flash-lite in the cloud, words read on this device first, tomorrow written in the cloud first, settings from Firebase Remote Config fetched at 2:05 PM, and the Try it check answered Read on this device in 1120 ms." /> |

The web address opens on a front page; the app is one tap away at `/app`, and opens with a short tour.

<img src="assets/screens/web-landing.jpg" width="100%" alt="The front page at unhinged-log.web.app: No plan. Still counts. in large type, a line on what the app does, Start logging and Try it with sample data buttons, and beside them a card where bench 4x8 @60, badminton 1 hr, 5k run in 28 min becomes three stations: Bench press 60 kg on red, Badminton 60 min on amber and Run 28 min on blue." />

<img src="assets/screens/web-tour.jpg" width="100%" alt="The first page of the tour on a wide screen: Unhinged, The Workout Tracker, No plan. Still counts. on the left with Next and four page dots, and on the right a panel where a typed line becomes Bench press and Badminton stations." />

On a wide screen the app fills the window: navigation and Settings on the left, the screen in use in the middle, and
on the right every session by day while Home is open, or the week's map. Most web screenshots here are from Chrome on
a Mac with the sample data and the where-it-was-made switch off, as a person sees the app; the ones that say where an
answer was made were taken with it on.

<img src="assets/screens/web-desktop.jpg" width="100%" alt="The desktop layout in Chrome on a Mac: navigation and Settings on the left; in the middle Home, with how you're doing, the four dials with your usual under each, the week as seven stations, Needs attention and tomorrow's session; on the right the sessions by day, yesterday's bench press and overhead press each marked New best." />

### On Android

The Android app is native Kotlin with every screen drawn in Jetpack Compose. The screens below are rendered from the
app's own code by its tests, on a Friday with the sample data and no model attached, so Home's line is the one
written by code.

| Home, with your usual and the week as stations | Strength, opened from its dial |
|---|---|
| <img src="assets/screens/android-home.jpg" alt="Android Home: 4 active days so far this week against 6 last week, Push 20 sets, pull 0 this week: lopsided; the four dials with Usual under each; the week as seven stations, Monday a rest day and Tuesday to Friday filled in red and blue; Needs attention; and Next session, Tomorrow." /> | <img src="assets/screens/android-strength.jpg" alt="The Android Strength page: a large red dial reading 20 sets with Usual 35 and a down arrow, active 2 of 7 days, a sentence saying pull and core were last trained over a week ago, the parts of the body with their usual, and push against pull on a bar centred on even." /> |

| Bench press, opened from Strength | A new best, on the Log screen |
|---|---|
| <img src="assets/screens/android-bench.jpg" alt="The Android Bench press page: best 62.5 kg x 5 and an estimated one-rep max of 76 kg, the top set over time as a red line of stations with the estimate dashed above, the best sets and every session with the change since the time before." /> | <img src="assets/screens/android-log.jpg" alt="The Android Log screen: bench 5x5 at 65 kg read as Bench press with a New best plate, and Barbell row 4 x 10 at 50 kg, on the red Strength line under the four dials." /> |

## Real runs

Measured between 20 and 22 November 2026.

| What | Result | How it was measured |
|---|---|---|
| Lines read correctly, rules then the model | **52 of 53** with the model on the device (Chrome), **51 of 53** with the model in the cloud; the rules alone read **39** | `shared/shorthand-cases.json`; device path in Chrome, cloud path with `npm run eval:cloud` |
| Time for the model to read a line the rules could not | Median **about 2.4 s** on both paths (14 of the 53 lines need it) | Same runs |
| Same reading on both platforms | Web and Android rules read exactly the same 39 lines | `shared/rules-passing.json`, checked by both test suites |
| A note about the body never leaves the device | With every request body recorded, **none** carried a word of the note, on the device path or the cloud path; the cloud prompt ended at the workout | Chrome on a Mac, `fetch`, XHR and beacon bodies recorded while a line with a note was read and saved |
| A spoken line | Written down in the cloud in **3.2 s**, then read on the device as Bench press 4 × 8 at 60 and Squat 5 × 5 at 80 | A 5.3 s clip played into the recorder in place of the microphone |
| A plan from a photo, and from a PDF | **4 of 4 days, 14 of 14 lifts** with the right sets and reps from each; **3.8 s** for the photo, 13.9 s for the PDF | A four-day plan with a rest day, through the file picker |
| Tomorrow's session with that plan | Came back as the plan's next day, with the person's own weights, in 2.4 s | Sample week, plan stored |
| A setting changed in the Firebase console | Reached the open app in about **4 s** and changed the planner's answer, with no build and no reload | A prompt published with `firebase deploy --only remoteconfig` while the app was open |
| A session saved with the cloud copy cut off | Waited in the queue on the device and reached Firestore **0.4 s** after reconnecting | Firestore's network switched off, a session saved, switched back on |
| Tests | 209 pass on the web, 282 on Android, 11 on the Firestore rules in the emulator | `npm test`; `./gradlew :app:testDebugUnitTest`; `npm run test:rules` |
| Cold start on a phone | 499 ms | OnePlus 11R, Android 16, release-speed build, `adb shell am start -W` |
| Frame time on a phone at 120 Hz | 50th percentile 8 ms, 90th 16 ms, 99th 26 ms; 3.1% of 581 frames slow | Same phone and build, every screen with scrolling and typing, `adb shell dumpsys gfxinfo` |
| One prompt through Firebase AI Logic | Chrome on a Mac, on the device: **587 ms**. Same prompt in the cloud (`gemini-3.5-flash-lite`): 2,285 ms on the Mac, 3,395 ms on a phone with no on-device model | The app's one-tap check (Settings, Developer details), on unhinged-log.web.app and the Android debug build |

The rules read clean shorthand instantly with no model. The model then reads the whole line into a fixed schema
(enforced in the cloud, given in the prompt on the device) and its answer is checked in code before it replaces what
the rules read. The figures below were measured when the model read only the parts the rules could not.

## The tech, part by part

| Part | Built with | What it does |
|---|---|---|
| Reader | Plain code, no model: `web/src/lib/parse.ts`, `android/.../core/Parse.kt` | Turns clean shorthand into lifts and timed activities as you type. The instant path, and the fallback when no model is available |
| Model reader | Firebase AI Logic, PREFER_ON_DEVICE: the device's built-in model, else `gemini-3.5-flash-lite`; `web/src/lib/modelReader.ts`, `web/src/lib/ai.ts`, `android/.../core/ModelReader.kt`, `android/.../ai/ReadingModel.kt` | Reads the whole line into a response schema: an intent (log, note, question, unclear) and each lift or activity, with an activity's line. Code checks it before use; a missing weight is offered from last time as a guess. A note about the body is removed before anything is sent |
| Tomorrow's session | Firebase AI Logic, PREFER_IN_CLOUD, `gemini-3.5-flash-lite`; `web/src/lib/tomorrow.ts`, `android/.../core/Tomorrow.kt` | Counts the last 28 days in code, asks the model for tomorrow from those counts alone, checks its answer and fills weights from history. Measured: 3.4 s in the cloud |
| Body notes | Firebase AI Logic, ONLY_ON_DEVICE, behind our own check that the model is there; `web/src/lib/bodyNotes.ts`, `notes.ts`, `android/.../core/BodyNotes.kt`, `Notes.kt` | Splits what is said about the body off the line, reads it with plain code and then the on-device model, keeps only the person's own words, and marks the lifts a note touches in tomorrow's session. A private store on the device; never in a cloud prompt, never copied |
| Voice | Firebase AI Logic, ONLY_IN_CLOUD, `gemini-3.5-flash-lite` with audio; `web/src/lib/voice.ts`, `android/.../core/Voice.kt`, `ai/VoiceRecorder.kt`, `ui/Voice.kt` | Records up to 20 seconds as 16 kHz mono WAV, sends it to be written down, and puts the words in the box. Silence is not sent |
| Plan import | Firebase AI Logic, ONLY_IN_CLOUD, `gemini-3.5-flash-lite` with an image or a PDF; `web/src/lib/planImport.ts`, `android/.../core/PlanImport.kt`, `ui/PlanImport.kt` | Reads a training plan into days and lifts, checks it in code, shows it to be confirmed, and gives it to the planner |
| Reader state | `web/src/lib/readerStatus.ts`, `android/.../core/ReaderStatus.kt` | Works out where reading can happen now from the device model, the connection and the last cloud answer |
| Settings | Firebase Remote Config, `remoteconfig.template.json`; `web/src/lib/settings.ts`, `remoteSettings.ts`, `android/.../core/Settings.kt`, `ai/RemoteSettings.kt` | The cloud model, each prompt, where reading and planning run first, and the daily cloud share come from the console, checked in code, with the built-in values as defaults. A change reaches an open app through the real-time listener. Body notes are not configurable |
| Sign-in, sync and reports | Firebase Authentication (Google, through a popup on the web and Credential Manager on Android, linking an earlier anonymous ID) and Cloud Firestore, `firestore.rules`; `web/src/lib/merge.ts`, `sync.ts`, `cloud.ts`, `android/.../core/Merge.kt`, `sync/` | Optional sign-in; the log syncs both ways by a three-way merge against what each device last saw both sides agree on, with Firestore's own offline queue. Reports sent when Report is pressed. The rules keep each person to their own records and have no path for a body note |
| Line and lift pages | Code only: `web/src/lib/depth.ts`, `android/.../core/Depth.kt` | Your usual (the four complete weeks before this one), weeks on a line, lift history, best sets, estimated one-rep max (Epley, sets of ten or fewer) and new bests, the same on both platforms |
| Usage guard | `web/src/lib/budget.ts`, `android/.../core/Budget.kt` | Gives each browser or phone 40 cloud calls a day, a share of the project's free tier (500 requests a day, 15 a minute), and keeps the last 300 lines read so the same line is never sent twice. Remote Config can change the share |
| Latency traces | Firebase Performance Monitoring; `web/src/lib/perf.ts`, `android/.../ai/ReadingModel.kt` | Times every model call (`model_read`, `model_plan`, `model_note`, `model_say`, `model_import`), labelled on-device, cloud or cache. No workout text is sent |
| Lift and activity tables | `web/src/lib/lifts.ts`, `classes.ts`; `core/Lifts.kt`, `Classes.kt` | Maps what people type to a lift, its part of the body and muscle, or an activity and its line |
| Opening screen | `androidx.core:core-splashscreen` in `android/.../MainActivity.kt` and `res/values/themes.xml`; inline in `web/index.html`, lifted by `web/src/main.tsx` | The mark on the app's own ground from the first frame of a cold start, held about half a second, then lifted off the first screen, which is already drawn underneath |
| Confirm sheet | `web/src/lib/sheet.ts`, `web/src/screens/Log.tsx`; `ui/LogState.kt`, `ui/LogScreen.kt` | Lays the user's changes over the reading, flags what still needs a glance, builds the session to save |
| The week's numbers | `web/src/lib/insights.ts`; `core/Insights.kt` | Sets per muscle and part of the body, minutes and active days per line, days since, best lifts. Counted in code, never by a model |
| How you are doing | `web/src/lib/progress.ts`; `core/Progress.kt` | This week against last week and a usual week, and what needs attention (lopsided, far above usual, no rest day, one line only, a part of the body left behind), with fixed thresholds. A model only phrases the counted facts, on the device first |
| Storage | `web/src/lib/storage.ts`; `core/Storage.kt` | Records behind an interface: the browser's storage on the web, files in the app's own storage on Android. Body notes have a separate private store |
| Web app | React 19, TypeScript 7, Vite 8, Vitest | Phone and desktop layouts in `web/src/screens/` |
| Android app | Kotlin 2.4, Jetpack Compose (BOM 2026.11.01), Android Gradle plugin 9.5.1, minimum API 26 | Screens in `android/app/src/main/java/site/hammerlimbo/unhinged/ui/`, drawn on a Canvas with no Material components |
| Screen renders | Roborazzi on Robolectric | Renders every Android screen to an image during the unit tests, with no phone attached; with `STORE_SHOTS=1`, the Google Play images at phone and tablet sizes |
| Shared test set | `shared/shorthand-cases.json`, `shared/rules-passing.json` | 53 lines with what each should be read as, and the list both readers must pass |
| Hosting | Firebase Hosting, `firebase.json` | Serves the web app at unhinged-log.web.app |
| Continuous integration | GitHub Actions, `.github/workflows/ci.yml` | Lint, tests and build for the web; unit tests and a debug build for Android |
| App Check | Firebase App Check: reCAPTCHA Enterprise on the web, Play Integrity on Android, debug tokens for development; `web/src/lib/firebase.ts`, `android/.../UnhingedApp.kt` | Proves requests come from these apps, so the Gemini API behind Firebase AI Logic cannot be called with our config by anyone else. Enforced |

Every model call goes through Firebase AI Logic, behind Firebase App Check, and each one is timed by where it was
served. Three inference modes are in use: PREFER_ON_DEVICE for reading shorthand, ONLY_ON_DEVICE for notes about the
body, and the cloud for tomorrow's session, voice and plan import. On-device calls wait their turn, since the
on-device model answers one question at a time.

## Run it yourself

**Web.** Needs Node 20 or newer.

```bash
git clone https://github.com/padmanabhan-r/Unhinged.git
cd Unhinged/web
npm ci
npm run dev      # then open the URL it prints
npm test         # unit tests
npm run test:rules   # the Firestore rules, in the emulator (needs Java and the Firebase CLI)
```

The hosted copy is at [unhinged-log.web.app](https://unhinged-log.web.app). To deploy your own, with the Firebase CLI
signed in and `.firebaserc` pointing at your project:

```bash
cd web && npm run build && cd ..
firebase deploy --only hosting,firestore,remoteconfig,auth
```

That publishes the site, the Firestore rules, the Remote Config template and anonymous sign-in, all from
`firebase.json`.

**Android.** Needs JDK 17 or newer and the Android SDK (Android Studio provides both). Gradle finds the SDK through
`ANDROID_HOME`, or a `local.properties` in `android/` with `sdk.dir=` pointing at it (Android Studio writes one when
it opens the project).

```bash
cd Unhinged/android      # from the folder the clone was made in
./gradlew :app:testDebugUnitTest   # unit tests, and screen renders into app/build/shots
./gradlew :app:assembleDebug       # the debug app, in app/build/outputs/apk/debug
./gradlew :app:assemblePerf        # the release-speed build used for frame timing
sh phone.sh                        # that build onto every phone attached by USB, started
./gradlew :app:bundleRelease       # the Play bundle; signed only where the upload key is present
```

Release builds are signed with an upload key kept outside the repository, read from
`~/.config/hammerlimbo/keys/unhinged-upload.properties` or the file `UNHINGED_SIGNING` points to. Without it the
release build is left unsigned, so a fresh clone still builds.

Both apps run fully without Firebase: no sign-in, no cloud reading, and everything else works. To connect your own
Firebase project, copy `web/.env.example` to `web/.env.local` and fill it in, and put your Android app's
`google-services.json` in `android/app/`. Neither file is committed. For sign-in, turn on Google under
Authentication > Sign-in method, add the SHA-1 of each key that signs your Android builds (debug, upload and Play
app signing) under Project settings > Your apps, and download `google-services.json` after that, so it carries the
OAuth clients.

| Variable (web) | For |
|---|---|
| `VITE_FIREBASE_API_KEY`, `VITE_FIREBASE_AUTH_DOMAIN`, `VITE_FIREBASE_PROJECT_ID`, `VITE_FIREBASE_STORAGE_BUCKET`, `VITE_FIREBASE_MESSAGING_SENDER_ID`, `VITE_FIREBASE_APP_ID` | Your Firebase web app's config, from Project settings |
| `VITE_RECAPTCHA_SITE_KEY` | The reCAPTCHA Enterprise key registered with App Check for your web app |
| `VITE_APPCHECK_DEBUG_TOKEN` | Optional, local development only: an App Check debug token registered in the console |

On Android, builds made on a computer use the App Check debug provider: the token is printed to the log on first
run, and is registered under App Check > Apps > Manage debug tokens. The release build uses Play Integrity.

## Status and limits

Working on both platforms: typed logging read by rules and then by a model, notes about the body kept on the device,
voice, the confirm sheet with editing by hand, timed activities, the four lines and their dials, History with
change, delete and undo, Home with how you are doing and what needs attention, the week map, tomorrow's session
written in the cloud and marked from your notes, editing or typing your own, plan import,
the reader's state on the Log screen, reporting a model's answer, settings from Remote Config, optional sign-in with
Google and two-way sync, a page for every line and every lift with your usual, new bests, the first-run tour, and
eight weeks of sample data that is labelled and removed in one tap. The privacy policy is at
[unhinged-log.web.app/privacy](https://unhinged-log.web.app/privacy).

- A weight said relative to last time ("up 2.5 from last time") is not read yet; it can be fixed with a tap.
- The on-device path needs Chrome's built-in model or a supported phone; elsewhere reading happens in the cloud,
  which needs a connection. Voice and plan import are cloud only, since the on-device models take neither audio nor
  a PDF through Firebase AI Logic.
- Each browser or phone gets 40 cloud calls a day. After that the rules and the device model still read, and the
  Log screen says the cloud allowance is used up.
- Weights are in kilograms and the reader is English only.
- Sync settles a record changed on two devices by the later change; edits to the same session on two devices
  before either syncs keep only the later one.
- The APK from the release page is signed with a different key from the Google Play version, so App Check may
  refuse its cloud calls; the app then says so, and everything on the device keeps working.

## Next steps

- **Phone runs.** Every feature on the OnePlus 11R and the Galaxy S25, with the on-device model on the S25, logged
  with path, latency and quality.
- **Google Play.** Live since 23 Nov 2026 (0.2.7, reviewed the same day). Newer builds go to the internal testing
  track first, then out as updates.
- **A weekly report.** Last week, closed, each Monday: the week against your usual, new bests and the parts of the
  body left behind.
- **Tomorrow's session read aloud.** Cloud text to speech through Firebase AI Logic.

## Repository

| Path | What it is |
|---|---|
| `web/` | The web app: React, TypeScript, Vite |
| `android/` | The Android app: Kotlin, Jetpack Compose |
| `shared/` | The test lines both platforms read, and the list each must pass |
| `assets/` | Banner, screenshots and logos used in this README; `assets/src/banner.html` is the banner's source; `assets/store/` holds the Play icon and feature graphic and their HTML; `assets/gallery/` holds the cover and the captioned 3:2 images for the project page, drawn by `assets/src/render-gallery.sh` |
| `PRODUCT.md` | Who it is for, what it does, and the principles it is built on |
| `devlog.md` | What was built each day, with decisions and measurements |
| `firebase.json`, `.firebaserc` | Hosting, Firestore, Remote Config and sign-in as the CLI deploys them, and the project it deploys to |
| `firestore.rules`, `web/rules/` | The Firestore security rules, and their tests for the emulator |
| `remoteconfig.template.json` | The settings published to Firebase Remote Config; both apps' tests hold their defaults to it |
| `.github/workflows/ci.yml` | Continuous integration: web, Android and the Firestore rules |

```bash
cd web && npm run lint && npm test && npm run build
cd android && ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

## License

[Apache-2.0](LICENSE)
