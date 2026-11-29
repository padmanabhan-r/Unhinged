# Product


## Platforms

Android (native) and the web (Chrome).

## Stack

Native Android in Kotlin with Jetpack Compose (primary; published on Google Play). A companion web app for
desktop Chrome on the Firebase JavaScript SDK. All AI inference goes through Firebase AI Logic hybrid inference:
an on-device model where available, cloud Gemini otherwise. Firebase App Check, Authentication (optional sign-in
with Google), Firestore and Remote Config. No cross-platform framework. The web app is React and TypeScript on Vite.

## Users

Adults who train without a structured workout routine: they lift, take classes, do whatever the day allows, and
do not follow a programme. They log one-handed on a gym floor between sets or straight after a class, with a
sweaty thumb, bright overhead light and sometimes no signal. Later, on the sofa, they look at what
tomorrow could be. The first two users are the two of us who made it.

## Product Purpose

**Unhinged - The Workout Tracker. Messy workouts in. Clean logs out.**

Unhinged is a workout tracker for people who train however the day allows. You type or say what you did in
your own words; it turns that into structured sets while you are still typing; you glance at a confirm sheet and
save with one tap.

Success: logging a session takes seconds, correcting a misread is faster than retyping, and the
suggestion for tomorrow is something you actually follow.

## Positioning

Other trackers assume a programme and make you fill in their form. Unhinged takes whatever you did, in your own
shorthand, and gives you the structure afterwards. Your words are read on the device where it can: free,
private, and working with no signal; the cloud reads them where it cannot. The larger planning job goes to the
cloud. Every number behind the week (your usual, the push and pull balance, a lift's best and its estimated one-rep
max) is counted in code and opens into detail.

Tagline: "Messy workouts in. Clean logs out." (from 27 Nov 2026; before that "No plan. Still counts.", now a brand line only)

## Operating Context

- The core loop: type or say it, watch the sets build live, check the confirm sheet, save.
- Guesses are flagged, never hidden. Nothing is saved without a glance.
- Where each answer was made is plumbing a person logging a workout does not need, so it is hidden; one switch
  under Settings, Developer details, labels every answer with it, for a demo or a judge.
- Tomorrow's session is prepared once a day while online and kept on the phone, so the gym session works
  offline.
- Numbers (sets per muscle, days since a muscle was trained, best lifts) are computed in code, not by the model.
- The first open is a short tour, ending with the offer to sign in. An empty Home offers two ways in, lines to tap,
  and eight weeks of sample data: clearly labelled, removable in one tap.
- Signing in with Google is offered, never required. Signed in, the log syncs both ways between the phone and the
  web; notes about the body never leave the device they were written on.
- The on-device model may need a one-time download; the app says so and shows progress.

## Capabilities and Constraints

Shipped (0.4.11; on Google Play since 23 Nov 2026, and on the web):

- Typed logging with live parsing; the confirm sheet; save.
- Voice input: tap the mic, say it, tap again (or hold and let go); the words land in the box for checking.
- Home, opened first: how you are doing this week (counted in code, phrased by a model on the device first), what
  needs attention (lopsided, far above usual, no rest day, one line only, a part of the body left behind), the
  next session, and the week on the four lines: sets per muscle per week, days since each muscle was trained,
  minutes of cardio, sport and mobility, best lifts.
- Plan, with tomorrow's suggested session: edit it, type your own, import a plan, or have it written.
- A page for every line, opened from its dial (your usual, the parts of the body or each activity, push against
  pull, eight weeks of bars), and for every lift (best set, estimated one-rep max, the top set over time, every
  session against the time before). New bests are marked.
- History.
- Optional sign-in with Google, two-way sync, sign out, and account deletion.
- Plan import from a photo or PDF (cloud only).
- Anything timed (a run, a game of badminton, a Pilates class) logged as a block of time with no sets.
- Four lines hold everything that is logged: Strength (sets), Cardio, Sport and Mobility (minutes). Push, pull,
  legs and core, and each muscle, are detail inside Strength.
- The coach: talk a plan through in the cloud and apply its changes as a card.
- "Off the rails": anything that is not a workout (a beer, a cake) kept on its own grey line, with a word back.
- Earlier days and rest days said in words ("rested Monday, Saturday bench 4x8"); one log per day.
- A model's reading is checked against the rules before it is shown; the reader check under Developer details runs
  the shared test lines on this device or in the cloud.
- Kilograms or pounds, chosen from the region and changeable in Settings.

Constraints:

- Weights stored in kg; shown and typed in kg or lb.
- English only. The on-device model handles short, single-turn, structured tasks.
- Adults only (18+).
- It logs and remembers injuries and plans around them. It never diagnoses, treats or gives medical advice.
- Typed body notes and injuries are read on the device only and never sent to the cloud; a spoken one is written down in the cloud first.
- Free. No paywall, no ads.
- It must remain useful when the on-device model is missing (cloud fallback) and when the cloud is unavailable
  or over quota (on-device only), and it must say so when that limits what works.
- No third-party logos or trademarks anywhere in the interface.

## Brand Commitments

- The name is **Unhinged**.
- The interface must be as polished as possible and absolutely fluid: motion and responsiveness are part of
  every screen.
- Nothing from the earlier prototype's look is reused.

## Evidence on Hand

- Real runs and timings are measured and logged as they happen (the README's Real runs table). Every number
  quoted traces to one of those runs.
- Two real users log in the app; their sessions are the only real data.
- Sample data shown in the app is labelled as sample data.

## Product Principles

0. Everything counts. A planned session, a random workout and a random game all land in the same place; the app
   never assumes a programme or a lifting split.
1. Your words first. The raw text is kept beside what it was read as.
2. Structure afterwards, never demanded up front.
3. Show the guess. An uncertain reading is flagged and fixed with a tap.
4. The device reads where it can; the cloud plans. Where an answer was made is one switch away.
5. It works in the gym with no signal.

## Accessibility & Inclusion

One-handed use with a thumb; large touch targets; readable under bright overhead light and in a dim room;
respects the system's reduced-motion and font-size settings.
