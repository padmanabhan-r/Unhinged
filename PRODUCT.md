# Product


## Platform

android

## Stack

Native Android in Kotlin with Jetpack Compose (primary; published on Google Play). A companion web app for
desktop Chrome on the Firebase JavaScript SDK. All AI inference goes through Firebase AI Logic hybrid inference:
an on-device model where available, cloud Gemini otherwise. Firebase App Check, Authentication, Firestore and
Remote Config. No cross-platform framework. Web framework: delegated, not chosen yet.

## Users

Adults who train without a structured workout routine: they lift, take classes, do whatever the day allows, and
do not follow a programme. They log one-handed on a gym floor between sets or straight after a class, with a
sweaty thumb, bright overhead light and sometimes no signal. In the evening, on the sofa, they look at what
tomorrow could be. The first two users are the builder and his wife.

## Product Purpose

**Unhinged - The Workout Tracker. No plan. Still counts.**

Unhinged is a workout tracker for people who train however the day allows. You type or say what you did in
your own words; it turns that into structured sets while you are still typing; you glance at a confirm sheet and
save with one tap. Each evening it writes a suggested session for tomorrow from what you have logged.

Success: logging is faster than any form-based tracker, correcting a misread is faster than retyping, and the
evening suggestion is something you actually follow.

## Positioning

Other trackers assume a programme and make you fill in their form. Unhinged takes whatever you did, in your own
shorthand, and gives you the structure afterwards. The reading of your words happens on your phone: instant,
free, private, and working with no signal. Only the larger planning job goes to the cloud.

Tagline: "No plan. Still counts."

## Operating Context

- The core loop: type or say it, watch the sets build live, check the confirm sheet, save.
- Guesses are flagged, never hidden. Nothing is saved without a glance.
- Every AI response says whether it ran on the device or in the cloud.
- Tomorrow's session is prepared while online in the evening and kept on the phone, so the gym session works
  offline.
- Numbers (sets per muscle, days since a muscle was trained, best lifts) are computed in code, not by the model.
- A first launch offers "Try with sample data": clearly labelled, removable in one tap.
- The on-device model may need a one-time download; the app says so and shows progress.

## Capabilities and Constraints

In the first version (to Google Play review by 25 Nov 2026):

- Typed logging with live parsing; the confirm sheet; save.
- Voice input: tap the mic, say it, tap again (or hold and let go); the words land in the box for checking.
- Home, opened first: how you are doing this week (counted in code, phrased by a model on the device first), what
  needs attention (lopsided, far above usual, no rest day, one line only, a part of the body left behind), the
  next session, and the week on the four lines: sets per muscle per week, days since each muscle was trained,
  minutes of cardio, sport and mobility, best lifts.
- Plan, with tomorrow's suggested session: edit it, type your own, import a plan, or have it written.
- History.
- Plan import from a photo or PDF (cloud only).
- Anything timed (a run, a game of badminton, a Pilates class) logged as a block of time with no sets.
- Four lines hold everything that is logged: Strength (sets), Cardio, Sport and Mobility (minutes). Push, pull,
  legs and core, and each muscle, are detail inside Strength.

Constraints:

- Weights in kg.
- English only. The on-device model handles short, single-turn, structured tasks.
- Adults only (18+).
- It logs and remembers injuries and plans around them. It never diagnoses, treats or gives medical advice.
- Body notes and injuries are read on the device only and never sent to the cloud.
- Free. No paywall, no ads.
- It must remain useful when the on-device model is missing (cloud fallback) and when the cloud is unavailable
  or over quota (on-device only), and it must say which state it is in.
- No third-party logos or trademarks anywhere in the interface.

## Brand Commitments

- The name is **Unhinged**.
- The interface must be as polished as possible and absolutely fluid: motion and responsiveness are part of
  every screen.
- Nothing from the earlier prototype's look is reused.

## Evidence on Hand

- No screenshots, testimonials, usage numbers or measurements exist yet. Do not invent any.
- Two real users will log in the app from the first working build; their sessions are the only real data.
- Sample data shown in the app is labelled as sample data.

## Product Principles

0. Everything counts. A planned session, a random workout and a random game all land in the same place; the app
   never assumes a programme or a lifting split.
1. Your words first. The raw text is kept beside what it was read as.
2. Structure afterwards, never demanded up front.
3. Show the guess. An uncertain reading is flagged and fixed with a tap.
4. The phone does the reading; the cloud does the planning. Always say which one answered.
5. It works in the gym with no signal.

## Accessibility & Inclusion

One-handed use with a thumb; large touch targets; readable under bright overhead light and in a dim room;
respects the system's reduced-motion and font-size settings.
