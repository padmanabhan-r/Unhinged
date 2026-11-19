# Unhinged

A workout tracker for those who do not have a structured workout: say what you did in your own words and get
it back as structured sets. An entry for [#BuildHybridAI 2026](https://firebasehybridaihackathon.devpost.com/): a generative AI app built on
the Firebase AI Logic hybrid inference SDK, which runs prompts on-device when a local model is available and falls
back to the cloud when it is not.

**Status:** early build. The first screen of the web app works; no AI model is wired in yet, and the Android app
has not been started. This README will be replaced with the full project README once the build is further along.

<img src="assets/screens/web-log.png" width="320" alt="The Log screen: a typed line of gym shorthand drawn as a red route with three stations, Bench press 60 kg, Overhead press 30 kg and Lateral raise with a guessed 8 kg waiting to be confirmed." />

## What works today

- **Log** (web): type gym shorthand such as `bench 4x8 @60, ohp 3x10 @30, laterals 3x15` and it is drawn as a
  route, one station per lift, while you type. A weight you did not type is filled from your last session and
  flagged as a guess to confirm or change. Saving keeps the session in the browser.
- **History** (web): saved sessions, newest first.
- The reading is done by a rule-based parser for clean shorthand (`web/src/lib/parse.ts`). It will stay as the
  instant path and the fallback when no model is available.

## Not built yet

- On-device and cloud inference through Firebase AI Logic, with App Check.
- The Today and Insights screens, voice input, plan import and classes.
- The Android app.

## Run the web app

Needs Node 20 or newer.

```bash
cd web
npm install
npm run dev     # then open the URL it prints
npm test        # the shorthand reader's tests
```

## Licence

[Apache-2.0](LICENSE)
