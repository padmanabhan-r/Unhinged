# Unhinged

A workout tracker for those who do not have a structured workout: say what you did in your own words and get
it back as structured sets. An entry for [#BuildHybridAI 2026](https://firebasehybridaihackathon.devpost.com/): a generative AI app built on
the Firebase AI Logic hybrid inference SDK, which runs prompts on-device when a local model is available and falls
back to the cloud when it is not.

**Status:** early build. The Log screen of the web app works, with its confirm sheet; no AI model is wired in yet, and the Android app
has not been started. This README will be replaced with the full project README once the build is further along.

<img src="assets/screens/web-log.png" width="320" alt="The Log screen: a typed line of gym shorthand drawn as a red route dropping from the Push dial, with three stations, Bench press 60 kg, Overhead press 30 kg and Lateral raise with a guessed 8 kg waiting to be confirmed. Each station has a Change control." />

<img src="assets/screens/web-desktop-log.png" width="820" alt="The desktop layout: navigation on the left, a typed session drawn as a route in the middle with a guessed weight waiting to be confirmed and a Pilates class as a long station, four dials across the top for the week, and the map of lines and muscles on the right." />

## What works today

- **Log** (web): type gym shorthand such as `bench 4x8 @60, ohp 3x10 @30, laterals 3x15` and it is drawn as a
  route, one station per lift, while you type. A weight you did not type is filled from your last session and
  flagged as a guess to confirm or change. Saving keeps the session in the browser.
- **Fix anything with a tap** (web): tap a lift's name, its sets and reps or its weight and the station opens into
  an editor in place. A lift can also be added or removed by hand, so logging works with no model at all. A lift
  the app does not know asks which line it belongs on.
- **Classes** (web): `pilates 50 min` or `ran 5k in 28 min` is saved as a timed block with no sets, drawn as a
  long station on the route.
- **History** (web): saved sessions grouped by day, newest first. A session can be changed on the same confirm
  sheet, or deleted with a few seconds to undo.
- **Dials** (web): four rings across the top, one per line in its own colour, show the week: the number is the
  sets logged on that line, and the ring fills by how many of the line's muscles were trained. Today's route
  drops out from under its line's dial.
- **Insights** (web): the week drawn as four lines with a station for each muscle: sets this week, one tick per
  set, and how long since it was last trained. Below it, classes for the week and the best logged set of each
  lift. Every number is counted in code (`web/src/lib/insights.ts`), never by a model.
- **Today** (web): the session suggested for today as a planned route, with why it was chosen and where it was
  written. "Start this session" lays it on the confirm sheet to check and save. The suggestion itself is not
  generated yet; the screen works from a stored one, including the sample.
- **First launch** (web): what the app is, shown by example, and "Try with sample data": eight past sessions and a
  suggested session, marked as sample on every screen and removed in one tap.
- **Desktop layout** (web): on a wide screen, navigation sits on the left, the screen in use in the middle, and
  the week's map on the right, updating as you save.
- The reading is done by a rule-based parser for clean shorthand (`web/src/lib/parse.ts`). It will stay as the
  instant path and the fallback when no model is available.
- A shared test set of 49 shorthand lines (`shared/shorthand-cases.json`) scores any reader. The rule-based parser
  reads 21 of them, including every clean line; the rest is the on-device model's job.

## Not built yet

- On-device and cloud inference through Firebase AI Logic, with App Check.
- Writing tomorrow's session (cloud), voice input and plan import.
- The Android app.

## Run the web app

Needs Node 20 or newer.

```bash
cd web
npm install
npm run dev     # then open the URL it prints
npm test        # unit tests: the reader, the confirm sheet, storage
```

## Licence

[Apache-2.0](LICENSE)
