<div align="center">

<img src="assets/banner.jpg" width="100%" alt="Unhinged, The Workout Tracker. Messy workouts in. Clean logs out. A large QR code that opens the app on Google Play beside the Get it on Google Play badge and Scan to install on Android, and two phone screens: Home with four dials and the week drawn as seven stations, and the Log screen where bench 5x5 at 65 kg is read as Bench press marked New best on the red Strength line." />

# Unhinged - The Workout Tracker

### Messy workouts in. Clean logs out.

<a href="https://play.google.com/store/apps/details?id=site.hammerlimbo.unhinged"><img src="assets/store/install.png" width="500" alt="QR code that opens Unhinged - The Workout Tracker on Google Play, beside the Get it on Google Play badge" /></a><br />
<sub>Scan to install on Android. Google Play and the Google Play logo are trademarks of Google LLC.</sub>

[![Watch the demo, 2:54](assets/badges/watch-the-demo.svg)](https://www.youtube.com/watch?v=fNDAlHbVpXc)
[![Open the web app](assets/badges/open-the-web-app.svg)](https://unhinged-log.web.app)
[![Setup guide](assets/badges/setup-guide.svg)](SETUP.md)
[![Devlog](assets/badges/devlog.svg)](devlog.md)
[![Product brief](assets/badges/product-brief.svg)](PRODUCT.md)
[![Privacy](assets/badges/privacy.svg)](https://unhinged-log.web.app/privacy)
[![Android APK](assets/badges/android-apk.svg)](https://github.com/padmanabhan-r/Unhinged/releases/tag/v0.4.12)

![Event](assets/badges/event.svg)
![Platforms](assets/badges/platforms.svg)
![Status](assets/badges/status.svg)
![Tests](assets/badges/tests.svg)
[![Release](assets/badges/release.svg)](https://github.com/padmanabhan-r/Unhinged/releases/tag/v0.4.12)
[![Live](assets/badges/live.svg)](https://unhinged-log.web.app)
![Licence](assets/badges/licence.svg)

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
      <sub>The model layer. Every line read on the device first; the heavy, once-a-day jobs in the cloud.</sub>
    </td>
  </tr>
</table>

![React](assets/badges/react.svg)
![TypeScript](assets/badges/typescript.svg)
![Vite](assets/badges/vite.svg)
![Kotlin](assets/badges/kotlin.svg)
![Compose](assets/badges/compose.svg)
![Android](assets/badges/android.svg)

</div>

Keeping a record of what you did is what works. Across 122 studies of activity and diet programmes (44,747 people),
self-monitoring explained more of why some worked better than others than any other technique ([Michie et al., *Health Psychology*, 2009](https://pubmed.ncbi.nlm.nih.gov/19916637/)).
Yet most people stop: in most studies of health apps, more than half of users quit within 100 days, and burdensome
data entry is one of the reasons ([JMIR, 2024](https://www.jmir.org/2024/1/e56897/)). And the body keeps count: US emergency departments treated an estimated
970,801 weight-training injuries from 1990 to 2007 ([Kerr et al., *American Journal of Sports Medicine*, 2010](https://pubmed.ncbi.nlm.nih.gov/20139328/)).

So Unhinged takes the day as it came. Type or say what you did, the way you'd text a friend; it comes back as clean
sets to check and save in one tap. Every number behind your week then opens into detail: your usual, push against
pull, a lift's best and its estimated one-rep max. It ships on **Web (Chrome)** at
[unhinged-log.web.app](https://unhinged-log.web.app) and natively on **Android** (Kotlin and Jetpack Compose), live on
[Google Play](https://play.google.com/store/apps/details?id=site.hammerlimbo.unhinged).

Built for [#BuildHybridAI 2026](https://firebasehybridaihackathon.devpost.com/), and the design follows from the problem,
through **Firebase AI Logic hybrid inference**. The job you do every time you log, reading a line into sets, runs on
**Gemini Nano on your own device** (built into Chrome and Android): free, no quota, no signal needed. The cloud
(`gemini-3.5-flash-lite`) does what a phone can't, and the two hand work to each other without your words leaving:

- **Your words stay on the device; the cloud sees counts.** Tomorrow's session is written in the cloud from four weeks
  of set counts, never from what you typed, and stored for the gym.
- **Your body stays on the device.** "Left knee felt twingy" is split off before anything else is read, read only by
  the on-device model, and used on the phone to mark the lifts in tomorrow's session that it touches. It never
  diagnoses.
- **Code owns the facts.** Every answer is checked against our rules before you see it. On 54 shared test lines, Gemini
  Nano in Chrome reads 37 exactly right on its own and **51 of 54** with the check; the cloud reads 49 of 54. On **60
  held-out lines** it had never seen, written after the reader was frozen and committed before the first run, it reads
  **45 of 60** on the device and **51 of 60** in the cloud.

| Feature | Mode | Why |
|---|---|---|
| Reading a line | `PREFER_ON_DEVICE` | The most frequent job: free, private, works with no signal |
| Notes about the body | `ONLY_ON_DEVICE`, enforced in code | Health notes never leave the phone |
| Tomorrow's session | `PREFER_IN_CLOUD` | Needs four weeks of counts; stored for the gym |
| Voice, plan import, the coach | `ONLY_IN_CLOUD` | Audio, images, PDFs and conversation |

A device with no model reads in the cloud instead; with no signal, the device carries on. Signing in with Google is
optional and keeps one log in step between the phone and the web. [Why it is hybrid](#why-it-is-hybrid) has the
reasons and answers the obvious questions.

## The problem

Form-based trackers ask for a plan up front, then a lift picked from a list, then a number in every box, one set at
a time. That suits someone following a programme. It does not suit someone who did whatever the day allowed, and it
has no place at all for the game of football that replaced the gym. So unstructured training goes unlogged, or into
a notes app that cannot add anything up.

It is not only us. A 2024 review in the Journal of Medical Internet Research found that in most of the studies it
covered, more than half of the people using a health app had stopped within 100 days (a median of about 70%), and
burdensome data entry is among the reasons it discusses ([Kidman and colleagues, JMIR 2024](https://www.jmir.org/2024/1/e56897/)).

## Watch it

<a href="https://www.youtube.com/watch?v=fNDAlHbVpXc"><img src="assets/video-thumbnail.jpg" width="100%" alt="The Unhinged demo on YouTube, 2:54: Unhinged, The Workout Tracker. Messy workouts in. Clean logs out. A QR code to install from Google Play beside the Get it on Google Play badge, and the Log screen where bench 4x8 at 60, ohp 3x10 at 30, then badminton 1 hr comes back as Bench press, Overhead press and Badminton." /></a>

<sub>2:54 on YouTube, with English subtitles: logging in your own words, the same line read on a phone with AI and on one without, no signal, the coach, the web app in Chrome, how your week is going, and how Firebase AI Logic splits the work.</sub>

## How it works

1. **Say it the way you would text it.** `bench 4x8 @60, laterals 3x15, badminton 1 hr`. As you type, a route
   draws itself: a station for each lift with one tick per set, and a long station for anything measured in time.
   Name a day and it lands on that day: "rested Monday and Tuesday, Saturday bench 4x8 @60, Sunday 5k run in 28
   min" saves Saturday's and Sunday's sessions on their own days and keeps Monday and Tuesday as rest days, one day
   at a time on the same sheet. A weekday means the most recent one, never a day still to come; a line with no day
   has a picker for the last week.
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
   The model's answer is then checked against what the rules read in the same words: where the line states a number
   the rules are sure of ("1 hr", "3x10 @30", "5 by 5"), theirs is used, and anything a small model made up from a line
   with no workout in it is dropped.
   Anything that is not training goes in the same line. "I drank a beer, then another, then another, then 10
   push-ups" logs the push-ups and puts Beer × 3 on a grey line of its own, "Off the rails", never counted as training.
   After saving, the app answers in its own voice ("3 beers against 10 reps. Bold strategy."): a line written in code
   at once, then one written on the device (or in the cloud) from facts made in code, never your words. It jokes about
   the ratio, never about you or your body, and says nothing at all about a touchy day.
5. **What you type about your body stays on the device.** "left knee felt twingy", "weighed 72.4" and "felt heavy"
   are split off the line before anything is read, shown apart with a lock, and kept in their own store. Only the
   on-device model ever reads them, and only when the app's own check finds one. The cloud never sees them.
6. **Guesses are shown, never hidden.** A weight you did not type is filled from last time and drawn dashed until
   you confirm it. Something named with no numbers ("glute bridges, bird dog", "a 5k run") is still logged, as "Amount not
   known" or "Time not known": it counts as training and adds nothing to the totals until you add the numbers. An activity the app has not seen asks once which line it is on, then remembers.
7. **Kilograms or pounds.** Settings > Units: weights in kilograms or pounds, starting in pounds in the United States
   and Canada (on Android from the SIM's country, on the web from the language and time zone together, so a phone in
   India set to English (US) starts in kilograms). A number typed with no unit is read in that unit, "kg" or "lb" typed with it always wins, and every
   weight on every screen is shown in it. Weights are stored in kilograms to the gram, so 135 lb is still 135 lb.
8. **Fix anything with a tap.** Tap a name, a weight or the sets and the station opens into an editor in place.
   You can add or remove a lift or an activity by hand, so nothing depends on the reader getting it right. One day is one
   log: anything saved later the same day joins that day's session, and a day saved twice before that rule is folded into one when the app opens.

| A station opened for fixing |
|---|
| <img width="50%" src="assets/screens/web-editor.jpg" alt="The Log screen with the Bench press station opened into an editor in place: lift name, steppers for sets, reps and weight, a reps or time switch, and Remove and Done buttons." /> |

| A messy line read on the device, and a note kept apart | A lift marked from that note the next day |
|---|---|
| <img src="assets/screens/web-notes.jpg" alt="The Log screen in Chrome on a Mac: Squat read by the rules and Bench press tagged Read on this device, both on the red Strength line, an hour of badminton on the amber Sport line, and a dashed card with a lock reading Note about your body, kept on this device: left knee felt twingy on the way down." /> | <img src="assets/screens/web-today-noted.jpg" alt="The Plan screen: tomorrow's session written in the cloud. Under Squat a line with a lock says You noted your left knee today, with Swap for Lateral raise and Leave it out. Below, a card lists what is remembered on this device, with Gone now." /> |

| Anything that is not training, on a grey line of its own | After saving, the app answers back |
|---|---|
| <img src="assets/screens/web-offrails.jpg" alt="The Log screen: I drank a beer, and then I drank another beer, and then I drank another one, and then I did 10 push-ups. Push-ups 1 x 10 on the red Strength line, then, below the route, a grey dashed line headed Off the rails with Beer x 3 and Remove" /> | <img src="assets/screens/web-offrails-saved.jpg" alt="After saving: Saved. 1 lift on the Strength line. Under it, the app's line: Ten push-ups, three beers. The beers clearly dominated the workout." /> |

| Earlier days and rest days, said in one line |
|---|
| <img width="50%" src="assets/screens/web-days.jpg" alt="The Log screen for rested Monday and Tuesday, Saturday bench 4x8 @60, Sunday 5k run in 28 min: Bench press 4 x 8 at 60 kg for Saturday, with the day line Saturday 21 Nov, then Sun 22, Rest: Mon 23, Tue 24, and the button Save Saturday" /> |

9. **The dials are the week.** One ring per line. The number is what you did on that line; the ring fills by how
   many of the seven days it was active. It is a fraction of the week, not progress toward a target someone else
   set. Under each dial is your usual: the average of the four complete weeks before this one, with an arrow when
   this week is well above or below it. Under the dials, the week is drawn as seven stations, each filled in the
   colours of the lines trained that day, with rest drawn as a station too.
10. **Home opens on how you are doing.** A sentence on the week so far: the facts are counted in code (active days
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

11. **Plan holds the next session, and it is yours to change.** A suggested session is drawn as a planned route with
    the reason it was chosen. One tap lays it on the same sheet to check and save as done. It is written in the cloud
    from 5 pm, once a day while online, again when something is logged after it was written (never over a session
    you set or changed), or on request ("Write it for me"): the model sees only counts from the last
    four weeks (no words as typed, no dates, nothing about the body), picks lifts, sets and reps or an activity, and
    each weight is filled in code from your own history. It is stored, so it reads in the gym with no signal. "Edit
    this session" and "Type your own" open the same sheet as the Log screen, read the same way, and save it as that
    day's session, marked "Set by you"; the daily writing never overwrites it.
12. **A sore knee is remembered, not judged.** After the session arrives from the cloud, the device marks the lifts
    a note from the last week touches and offers a swap from your own history, or to leave the lift out. It says
    what you noted and when. It does not diagnose and does not advise, and "Gone now" stops it.
13. **Bring your own plan, and talk it through.** Import a training plan from a photo or a PDF. It is read in the
    cloud, shown a day at a time for you to check, and saved only when you say so; tomorrow's session then picks
    the day of it that suits, and that day opens first. Or pick a day yourself: "Do this tomorrow" on any day of the
    plan sets it as the next session as written, with your own last weights and no model, so it works offline; with
    nothing planned, Home offers the day after the one you last did. "Talk it through with the coach" opens a conversation about
    it: ask why an exercise is there, ask for a harder legs day or what to do today, and when you ask for a change, a
    card shows exactly what changes; nothing changes until you tap Apply. The coach sees your plan and four weeks of
    counts, and only the limits you choose to share: a part of the body and a side ("Lower back: go easy"), made on
    the device from your notes, never your words. It never diagnoses and never gives medical advice.
14. **It says what a person needs to know, and keeps the plumbing folded away.** Offline with no device model, the
    free cloud allowance used up, or the cloud refusing the app: the Log screen says so, and what still works. A line
    that cannot be read yet stays on the route until it can. That notes about the body stay on the device, and that
    speaking sends a recording to the cloud, are always said. Settings keeps to where data is kept, the cloud copy and
    the terms; the model names, inference modes, Remote Config, a one-tap check, a check that reads your own saved
    sessions again on the device or in the cloud and counts how many come back exactly as you saved them, and the
    switch that labels every answer with where it was made sit under a small "Developer details" at the bottom.
15. **Anything a model wrote can be reported.** Every station the model read, every written session and every
    imported plan has a Report control (Wrong or Inappropriate). The report reaches us with what the model was
    given and what it said.
16. **Your log lives on your device, and on every device you sign in on.** Signing in with Google is offered at the
    end of the first-run tour and in Settings, never required. Once signed in, the log syncs both ways between the
    phone and the web through Firestore, under your own account: each device keeps what both sides last agreed on, so
    a deletion on one device is a deletion on the other, and a change made on two is settled by the later one. Notes
    about the body never leave the device they were written on. Sign out keeps the log on the device; Delete my
    account erases the account and everything in it, and an account emptied elsewhere stops syncing rather than
    emptying this device.
17. **The first run explains itself.** The web address opens on a front page that shows a line becoming stations;
    the app itself is at `/app`, and anyone with workouts already saved goes straight there. The first open is a
    five-page tour drawn from the app's own pieces, ending with the offer to sign in. An empty Home offers two ways
    in (log a workout, plan a session), example lines to tap, and eight weeks of labelled sample data.

| Tomorrow, written in the cloud for the week you had | Yours to change |
|---|---|
| <img src="assets/screens/web-plan-next.jpg" alt="The Plan screen: Tomorrow on the Strength line, Pull exercises have rested longest this week, written in the cloud on Mon 23 Nov at 14:08 with a Report control, then Barbell row 3 x 8 at 47.5 kg, Lat pulldown 3 x 10 and Face pull marked Your call, and a Do it now instead button." /> | <img src="assets/screens/web-change.jpg" alt="Further down the Plan screen: Face pull 3 x 15 at 20 kg, 4 lifts and 13 sets, then Change the plan: Talk it through with the coach, Edit this session, Type your own, and Import a plan (photo or PDF), with a note that the photo or PDF is sent to the cloud to be read and is not kept." /> |

| Your plan, a day at a time | Every session, by day |
|---|---|
| <img src="assets/screens/web-plan.jpg" alt="Your plan on the Plan screen, read from a PDF: Weekly PPL + Quad plan, a day to a row: Tuesday Push, 8 lifts, closed; Thursday Pull open, with each lift and its sets and reps and Do this tomorrow under them; Saturday Legs, closed; and Tomorrow’s session follows it, or pick a day yourself" /> | <img src="assets/screens/web-history.jpg" alt="The History screen with sample data: sessions grouped under Today and Yesterday, each with the line it is on in that line's colour, the words as typed, its lifts and activities with New best plates on Bench press and Overhead press, and Change and Delete." /> |

| Talking the plan through with the coach | The coach on Android |
|---|---|
| <img src="assets/screens/web-coach.jpg" alt="The coach, with Shared: Lower back: go easy. Asked I want my legs day to be harder, it answers: Let's add some more volume to the leg press and leg extension to ramp up the leg day. That keeps the extra work off your lower back since we are keeping the hinge movement the same. A card, Change to your plan: Saturday Legs: Leg press 3 x 15 to 4 x 15; Leg extension 3 x 15 to 4 x 15, and Apply to my plan" /> | <img src="assets/screens/android-coach.jpg" alt="The coach on Android: a card already applied, then And my core? I never get to it, answered with a plank to finish Saturday Legs and a second card, Saturday Legs: Plank 3 x 45s added, with Apply to my plan" /> |

| Settings: the account, your data and the terms | Developer details, opened |
|---|---|
| <img src="assets/screens/web-settings.jpg" alt="Settings: Account, with Sign in to keep your log on your phone and on the web and a Continue with Google button; Your data, with Your log on this device and Notes about your body on this device only, never sent; Units, with a Weights in pounds switch: a number typed with no unit is read as kilograms, type lb to log pounds." /> | <img src="assets/screens/web-dev.jpg" alt="Developer details at the bottom of Settings: Ready on this device, gemini-3.5-flash-lite in the cloud, words read on this device first, tomorrow written in the cloud first, settings from Firebase Remote Config fetched at 2:05 PM, and the Try it check answered Read on this device in 1120 ms." /> |

The web address opens on a front page; the app is one tap away at `/app`, and opens with a short tour.

<img src="assets/screens/web-landing.jpg" width="100%" alt="The front page at unhinged-log.web.app: Messy workouts in. Clean logs out. in large type, a line on what the app does, Start logging and Try it with sample data buttons, and beside them a card where bench 4x8 @60, badminton 1 hr, 5k run in 28 min becomes three stations: Bench press 60 kg on red, Badminton 60 min on amber and Run 28 min on blue." />

<img src="assets/screens/web-tour.jpg" width="100%" alt="The first page of the tour on a wide screen: Unhinged, The Workout Tracker, Messy workouts in. Clean logs out. on the left with Next and four page dots, and on the right a panel where a typed line becomes Bench press and Badminton stations." />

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

| Off the rails, on Android |
|---|
| <img width="50%" src="assets/screens/android-offrails.jpg" alt="The Android Log screen: Push-ups 1 x 10 on the red Strength line, and below it the grey Off the rails line with Beer x 3 and Remove" /> |

## Real runs

**Held-out lines, 29 November 2026.** 60 new lines in the style of real gym notes
([`shared/heldout-cases.json`](shared/heldout-cases.json)), written after the reader was frozen at 0.4.12, without
sight of its prompts, its rules or the 54 shared lines, and committed before the first run. Nothing is tuned on them.
Run with the reader check (Settings › Developer details › Check the reader › Held-out lines) on the hosted 0.4.13.

| Held-out lines (60) | Read exactly right | Median | Misses |
|---|---|---|---|
| Gemini Nano in Chrome, on a Mac (on the device only) | **45 of 60** | 4.9 s | 6 kept the person's own activity name with every number right ("Pilates reformer"); 4 per-set lists ("bench 70kg: 8, 8, 7"); "one forty kilos" as 40; Romanian deadlift as deadlift; "14:40" and "3x1min" times; "an hour and a half" dropped by our own guard |
| `gemini-3.5-flash-lite`, in the cloud only | **51 of 60** | 1.5 s | The same 6 activity names; "14:40" as 14 minutes; the class's "40" taken as the plank's weight; "an hour and a half" dropped by our own guard |
| Our rules alone, no model | 23 of 60 | instant | Clean shorthand only |

Every miss lands on the confirm sheet before anything is saved. "An hour and a half" has no number written in digits
or as a number word, so the check that drops what a small model made up dropped the right answer on both paths; it is
the next fix, and the numbers above are from before it.

**On a Galaxy S25, 30 November 2026.** The Play build (0.4.13) in airplane mode, with Gemini Nano on the phone through
Firebase AI Logic: the reader check, on this phone only.

| Lines | Read on the phone | Exactly right | Median |
|---|---|---|---|
| Held-out lines (60), first run | 31 | **30** (the 31st, "bench 70kg: 8, 8, 7", read differently) | 2.3 s |
| Held-out lines (60), second run | 30 | **30 of 30** | 2.2 s |
| Shared test lines (54) | 31 | **31 of 31** | 2.3 s |

92 lines read on the phone, 91 exactly right, none sent anywhere. Android's on-device AI service gives one app about
30 requests in quick succession and then refuses the next ones for a few minutes ("ErrorCode 9"), so each run of the
whole set back to back stopped there; the rest of each set has no on-phone result. Logging asks for one line at a time.

Measured between 20 and 28 November 2026. The first two rows below are today's reader, which sends the model the whole
line, run on our 54 shared test lines (`shared/shorthand-cases.json`) with the reader check in Settings, Developer
details. The two "earlier reader" rows used 53 of those lines and sent the model only the parts the rules could not
read.

| What | Result | How it was measured |
|---|---|---|
| Lines read, whole line to the model **on the device** (Chrome on a Mac) | **51 of 54** read exactly as expected, all 54 answered on the device; median **4.0 to 6.8 s**. Before its answer was checked against the rules: **37 of 54** | The same reader check, on this device only, 27 November. The model's answer is checked against what the rules read in the same words: their numbers win where the line states them ("1 hr" is 60 minutes, a weight after "@"), and items the small model made up are dropped (`checkWithRules`, web and Android) |
| Lines read, whole line to the model in the cloud | **49 of 54** read exactly as expected; 3 read differently, 2 not answered (network errors); median **2.9 s** | The reader check in Settings, Developer details, on unhinged-log.web.app with the 54 shared lines, cloud only, 25 November |
| Lines read **on an Android phone** (Galaxy S25, Gemini Nano through Firebase AI Logic) | **2 of 2** saved sessions read on the phone, none sent to the cloud; median **5.9 s**; 1 of 2 read exactly as saved (a long four-part line was split differently) | The reader check in Settings, Developer details, in the Play build (0.4.9), on its owner's own log, 28 November |
| Earlier reader (21 Nov), rules then the model on the parts they could not read | **52 of 53** with the model on the device (Chrome), **51 of 53** with the model in the cloud; the rules alone read **39** | `shared/shorthand-cases.json`; device path in Chrome, cloud path with `npm run eval:cloud` |
| Earlier reader: time for the model to read a line the rules could not | Median **about 2.4 s** on both paths (14 of the 53 lines need it) | Same runs |
| Same reading on both platforms | Web and Android rules read exactly the same 39 lines | `shared/rules-passing.json`, checked by both test suites |
| A note about the body never leaves the device | With every request body recorded, **none** carried a word of the note, on the device path or the cloud path; the cloud prompt ended at the workout | Chrome on a Mac, `fetch`, XHR and beacon bodies recorded while a line with a note was read and saved |
| A spoken line | Written down in the cloud in **3.2 s**, then read on the device as Bench press 4 × 8 at 60 and Squat 5 × 5 at 80 | A 5.3 s clip played into the recorder in place of the microphone |
| A plan from a photo, and from a PDF | **4 of 4 days, 14 of 14 lifts** with the right sets and reps from each; **3.8 s** for the photo, 13.9 s for the PDF | A four-day plan with a rest day, through the file picker |
| Tomorrow's session with that plan | Came back as the plan's next day, with the person's own weights, in 2.4 s | Sample week, plan stored |
| A setting changed in the Firebase console | Reached the open app in about **4 s** and changed the planner's answer, with no build and no reload | A prompt published with `firebase deploy --only remoteconfig` while the app was open |
| A session saved with the cloud copy cut off | Waited in the queue on the device and reached Firestore **0.4 s** after reconnecting | Firestore's network switched off, a session saved, switched back on |
| Accessibility of the web app | **0 failures** from axe-core 4.10 (WCAG 2.2 AA and best practice) on eight screens at desktop and phone width; no touch target under 24 px; text follows the browser's font size; nothing moves with reduced motion on | The front page, tour, Home, Log, Plan, History and Settings, at 1280 and 390 px in Chrome |
| Tests | 360 pass on the web, 445 on Android (plus 22 store screenshot renders run on request), 11 on the Firestore rules in the emulator | `npm test`; `./gradlew :app:testDebugUnitTest`; `npm run test:rules` |
| Cold start on a phone | 499 ms | OnePlus 11R, Android 16, release-speed build, `adb shell am start -W` |
| Frame time on a phone at 120 Hz | 50th percentile 8 ms, 90th 16 ms, 99th 26 ms; 3.1% of 581 frames slow | Same phone and build, every screen with scrolling and typing, `adb shell dumpsys gfxinfo` |
| One prompt through Firebase AI Logic | Chrome on a Mac, on the device: **587 ms**. Same prompt in the cloud (`gemini-3.5-flash-lite`): 2,285 ms on the Mac, 3,395 ms on a phone with no on-device model | The app's one-tap check (Settings, Developer details), on unhinged-log.web.app and the Android debug build |

The rules read clean shorthand instantly with no model. The model then reads the whole line into a fixed schema
(enforced in the cloud, given in the prompt on the device) and its answer is checked in code before it replaces what
the rules read.

## Why it is hybrid

The split follows one rule: **the job you do every time you log runs on your own device; the jobs you do once a day
run in the cloud.**

Reading a line is the job a workout tracker does most: every session, usually several times a session, for every
person who uses it. It is also a small, fixed job, a few words turned into sets, reps, weight and minutes in one
schema, which is what a small on-device model does well. So it runs on the device's own model first, through
Firebase AI Logic, and the cloud is kept for the jobs that need more than a phone has.

**What the device brings**

- **The most frequent call costs nothing.** No bill grows with every set logged and every new person, so the core
  of the app can stay free for people who are only just starting, which is who it is for.
- **No quota and no queue.** A phone's model is not shared with anyone. In the cloud we hit both limits while
  building: the free tier refusing back-to-back requests ("exceeded your current quota"), and the model answering
  that it was "currently experiencing high demand". Logging a set should never wait for either.
- **It works wherever you train.** A basement gym, a park, an indoor turf: no signal does not stop a line being read.
- **What you type about your body stays with you.** Notes like "left knee felt twingy" are read on the device only.

**What the cloud brings**

- **Tomorrow's session** weighs four weeks of your counts. It is written once a day while you are online, then
  stored on the device for the gym.
- **Voice, plans from a photo or a PDF, and the coach.** Audio, images, PDFs and conversations are things the
  on-device models do not take through Firebase AI Logic.
- **Every device without a model.** A phone with no Gemini Nano (our OnePlus 11R) reads the same line in the cloud,
  in the same schema, so nobody is locked out.

**When one side is missing**

| Situation | Reading a line | Tomorrow's session |
|---|---|---|
| Model on the device, online | On the device | Written in the cloud, stored on the device |
| No model on the device (like our OnePlus 11R, or Chrome on a phone) | In the cloud | Written in the cloud |
| Model on the device, no signal | On the device | The stored one; if there is none, written on the device |
| No model and no signal | The rules read clean shorthand in code | Written in code from your own log |

**The same build on two real phones** (0.4.10 from Google Play internal testing, 28 November):

| Galaxy S25 in airplane mode: read on the phone | OnePlus 11R, no on-device model: read in the cloud |
|---|---|
| <img src="assets/screens/android-s25-offline.jpg" alt="Unhinged on a Galaxy S25 with the airplane icon in the status bar: bench 3x8 @25kg, then 20 min on the bike, read as Bench press 3 x 8 at 25 kg and Cycling 20 min, each marked Read on this phone." /> | <img src="assets/screens/android-oneplus-cloud.jpg" alt="Unhinged on a OnePlus 11R: No model on this phone; messy lines are read in the cloud. Bench press 4 x 8 at 60 kg and Overhead press 3 x 10 at 30 kg, each marked New best and Read in the cloud, and Badminton 60 min, Read in the cloud." /> |

**One inference mode per feature**, the same on the web and on Android:

| Feature | Mode | Why there |
|---|---|---|
| Reading a line | `PREFER_ON_DEVICE` | It happens between sets, often with no signal, many times a session: on the device it is free and needs no network. A phone or browser with no model reads it in the cloud, so nobody is locked out |
| Notes about the body | `ONLY_ON_DEVICE` | Private by design: no cloud path exists, the answer is kept only if `inferenceSource` says on-device, and the note is removed from the line before any cloud prompt is built |
| How you are doing (Home's sentence) | `PREFER_ON_DEVICE` | Phrases facts already counted in code; short, and fine on the device |
| Tomorrow's session | `PREFER_IN_CLOUD` | Weighs four weeks of counts, so it runs in the cloud once a day while online and is stored for the gym; on the device when offline; written in code from your own log when neither can answer |
| Voice | `ONLY_IN_CLOUD` | The on-device models take no audio through Firebase AI Logic. The app asks once first, because speaking sends everything said |
| Plan import | `ONLY_IN_CLOUD` | A photo or a PDF of a page of small type; the on-device models take neither |
| The coach | `ONLY_IN_CLOUD` | A conversation over the plan and four weeks of counts; Firebase AI Logic holds a conversation only in the cloud. Notes about the body never go: only limits the person shares, made in code from the part of the body and the side |

**Questions you may have**

- **Most people have internet at the gym. Why run anything on the device?** Offline is the smallest reason. Reading
  lines is the call made most, so on the device it is the call that costs nothing and never meets a quota or a busy
  cloud model. That is what lets the everyday part of the app stay free and always answer. The cloud does the jobs
  that are worth a network round trip.
- **Is a small on-device model accurate enough?** On our 54 shared test lines, Chrome's on-device model reads
  **51 of 54** exactly as expected, against **49 of 54** for the cloud model (see [Real runs](#real-runs)). Its
  answer is checked against the rules in code first: where a line states a number the rules are sure of, theirs
  wins, and anything the model made up is dropped. Before that check it was 37 of 54. On 60 held-out lines it had
  never seen, it reads 45 of 60 on the device and 51 of 60 in the cloud.
- **Is it slower?** Yes, a little: a median of about 4 to 7 s on the device against about 3 s in the cloud. The
  rules show clean shorthand instantly while the model reads, the read happens while you rest between sets, and
  everything lands on a confirm sheet before it is saved. We do not claim speed; we claim cost, limits and reach.
- **What happens on a phone without Gemini Nano?** The same line goes to `gemini-3.5-flash-lite` in the cloud and
  comes back in the same schema. Our second phone, a OnePlus 11R, has no on-device model and uses the app this way.
- **Why not run everything on the device?** The on-device models take no audio, images or PDFs and hold no
  conversation through Firebase AI Logic, and planning from four weeks of history is a bigger job than a line.
- **How do I know where an answer was made?** Settings > Developer details > "Show where each answer was made"
  labels every answer from the SDK's `inferenceSource`. Performance Monitoring times each call as on-device, cloud
  or cache.
- **Can the split change without a new release?** Yes. Remote Config holds each feature's inference mode and
  prompts; a change reached the open app in about 4 s with no build and no reload.

## The tech, part by part

| Part | Built with | What it does |
|---|---|---|
| Reader | Plain code, no model: `web/src/lib/parse.ts`, `android/.../core/Parse.kt` | Turns clean shorthand into lifts and timed activities as you type. The instant path, and the fallback when no model is available |
| Model reader | Firebase AI Logic, PREFER_ON_DEVICE: the device's built-in model, else `gemini-3.5-flash-lite`; `web/src/lib/modelReader.ts`, `web/src/lib/ai.ts`, `android/.../core/ModelReader.kt`, `android/.../ai/ReadingModel.kt` | Reads the whole line into a response schema: an intent (log, note, question, unclear) and each lift or activity, with an activity's line. Code checks it before use; a missing weight is offered from last time as a guess. A note about the body is removed before anything is sent |
| Tomorrow's session | Firebase AI Logic, PREFER_IN_CLOUD, `gemini-3.5-flash-lite`; `web/src/lib/tomorrow.ts`, `android/.../core/Tomorrow.kt` | Counts the last 28 days in code, asks the model for tomorrow from those counts alone, checks its answer (only lifts, lines and activities the person has logged or planned) and fills weights from history; when the cloud cannot answer, writes a session in code from the line that has rested longest. Measured: 2.5 to 3.4 s in the cloud |
| Body notes | Firebase AI Logic, ONLY_ON_DEVICE, behind our own check that the model is there; `web/src/lib/bodyNotes.ts`, `notes.ts`, `android/.../core/BodyNotes.kt`, `Notes.kt` | Splits what is said about the body off the line, reads it with plain code and then the on-device model, keeps only the person's own words, and marks the lifts a note touches in tomorrow's session. A private store on the device; never in a cloud prompt, never copied |
| Voice | Firebase AI Logic, ONLY_IN_CLOUD, `gemini-3.5-flash-lite` with audio; `web/src/lib/voice.ts`, `android/.../core/Voice.kt`, `ai/VoiceRecorder.kt`, `ui/Voice.kt` | Records up to 20 seconds as 16 kHz mono WAV, sends it to be written down, and puts the words in the box. Silence is not sent |
| Plan import | Firebase AI Logic, ONLY_IN_CLOUD, `gemini-3.5-flash-lite` with an image or a PDF; `web/src/lib/planImport.ts`, `android/.../core/PlanImport.kt`, `ui/PlanImport.kt` | Reads a training plan into days and lifts, checks it in code, shows it to be confirmed, and gives it to the planner. A range ("8–10") is kept as its top number; a four-day, 34-lift PDF read in full in 5 runs of 5, in 4 to 5 seconds |
| Off the rails | Firebase AI Logic: the reader's third item kind; the line PREFER_ON_DEVICE from code-made facts; `web/src/lib/quip.ts` | A drink or food is read in the same call as the lifts; exercise filed there by mistake goes on as a lift to check, a repeated total is counted once, a line with a number the facts do not have is refused for the one written in code, and a line that lands late only touches the session as it is now |
| Days said in words | Code only: `web/src/lib/days.ts`, `android/.../core/Days.kt` | Splits a line into each day's words and the rest days ("rested Monday, Saturday bench 4x8 @60"); a weekday is the most recent one, never a day to come |
| Coach | Firebase AI Logic, ONLY_IN_CLOUD, `gemini-3.5-flash-lite` with a JSON schema; `web/src/lib/coach.ts`, `web/src/screens/Coach.tsx`, `android/.../core/Coach.kt`, `android/.../ui/Coach.kt` | Each answer is words and, when a change is asked for, the whole revised plan; code checks it like an imported plan and works out what changed for the card. Context: the plan, four weeks of counts, shared limits |
| Reader state | `web/src/lib/readerStatus.ts`, `android/.../core/ReaderStatus.kt` | Works out where reading can happen now from the device model, the connection and the last cloud answer |
| Settings | Firebase Remote Config, `remoteconfig.template.json`; `web/src/lib/settings.ts`, `remoteSettings.ts`, `android/.../core/Settings.kt`, `ai/RemoteSettings.kt` | The cloud model, each prompt, where reading and planning run first, and the daily cloud share come from the console, checked in code, with the built-in values as defaults. A change reaches an open app through the real-time listener. Body notes are not configurable |
| Sign-in, sync and reports | Firebase Authentication (Google, through a popup on the web and Credential Manager on Android, linking an earlier anonymous ID) and Cloud Firestore, `firestore.rules`; `web/src/lib/merge.ts`, `sync.ts`, `cloud.ts`, `android/.../core/Merge.kt`, `sync/` | Optional sign-in; the log syncs both ways by a three-way merge against what each device last saw both sides agree on, with Firestore's own offline queue. Reports sent when Report is pressed. The rules keep each person to their own records and have no path for a body note |
| Line and lift pages | Code only: `web/src/lib/depth.ts`, `android/.../core/Depth.kt` | Your usual (the four complete weeks before this one), weeks on a line, lift history, best sets, estimated one-rep max (Epley, sets of ten or fewer) and new bests, the same on both platforms |
| Usage guard | `web/src/lib/budget.ts`, `android/.../core/Budget.kt` | Gives each browser or phone 40 cloud calls a day, a share of the project's free tier (500 requests a day, 15 a minute), and keeps the last 300 lines read so the same line is never sent twice. Remote Config can change the share |
| Latency traces | Firebase Performance Monitoring; `web/src/lib/perf.ts`, `android/.../ai/ReadingModel.kt` | Times every model call (`model_read`, `model_plan`, `model_note`, `model_say`, `model_import`), labelled on-device, cloud or cache. No workout text is sent |
| Lift and activity tables | `web/src/lib/lifts.ts`, `classes.ts`; `core/Lifts.kt`, `Classes.kt` | Maps what people type to a lift, its part of the body and muscle, or an activity and its line |
| Opening screen | `androidx.core:core-splashscreen` in `android/.../MainActivity.kt` and `res/values/themes.xml`; inline in `web/index.html`, lifted by `web/src/main.tsx`; the name from `shared/wordmark.json` | The mark on the app's own ground from the first frame of a cold start; on the web the name then rises in under it a letter at a time (outlines of Sofia Sans 800 made by `assets/src/wordmark.py`, so no font has to load), holds whole for 1.2 s, and the first screen, already drawn underneath, opens at about 2 s |
| Confirm sheet | `web/src/lib/sheet.ts`, `web/src/screens/Log.tsx`; `ui/LogState.kt`, `ui/LogScreen.kt` | Lays the user's changes over the reading, flags what still needs a glance, builds the session to save |
| The week's numbers | `web/src/lib/insights.ts`; `core/Insights.kt` | Sets per muscle and part of the body, minutes and active days per line, days since, best lifts. Counted in code, never by a model |
| How you are doing | `web/src/lib/progress.ts`; `core/Progress.kt` | This week against last week and a usual week, and what needs attention (lopsided, far above usual, no rest day, one line only, a part of the body left behind), with fixed thresholds. A model only phrases the counted facts, on the device first |
| Storage | `web/src/lib/storage.ts`; `core/Storage.kt` | Records behind an interface: the browser's storage on the web, files in the app's own storage on Android. Body notes have a separate private store |
| Web app | React 19, TypeScript 7, Vite 8, Vitest | Phone and desktop layouts in `web/src/screens/` |
| Android app | Kotlin 2.4, Jetpack Compose (BOM 2026.11.01), Android Gradle plugin 9.5.1, minimum API 26 | Screens in `android/app/src/main/java/site/hammerlimbo/unhinged/ui/`, drawn on a Canvas with no Material components |
| Screen renders | Roborazzi on Robolectric | Renders every Android screen to an image during the unit tests, with no phone attached; with `STORE_SHOTS=1`, the Google Play images at phone and tablet sizes |
| Shared test set | `shared/shorthand-cases.json`, `shared/rules-passing.json`, `shared/plan-import-ranges.json`, `shared/model-misses.json` | 54 lines with what each should be read as, the list both readers must pass, a real plan answer with reps written as ranges that both apps must read in full, and answers the on-device model really gave that both apps must put right or drop |
| Hosting | Firebase Hosting, `firebase.json` | Serves the web app at unhinged-log.web.app |
| Continuous integration | GitHub Actions, `.github/workflows/ci.yml` | Lint, tests and build for the web; unit tests and a debug build for Android |
| App Check | Firebase App Check: reCAPTCHA Enterprise on the web, Play Integrity on Android, debug tokens for development; `web/src/lib/firebase.ts`, `android/.../UnhingedApp.kt` | Proves requests come from these apps, so the Gemini API behind Firebase AI Logic cannot be called with our config by anyone else. Enforced |

Every model call goes through Firebase AI Logic, behind Firebase App Check, and each one is timed by where it was
served. Four inference modes are in use: PREFER_ON_DEVICE for reading lines and phrasing Home's sentence,
ONLY_ON_DEVICE for notes about the body, PREFER_IN_CLOUD for tomorrow's session, and ONLY_IN_CLOUD for voice, plan
import and the coach. On-device calls wait their turn, since the on-device model answers one question at a time.

## Run it yourself

**The full guide is [SETUP.md](SETUP.md):** prerequisites with versions, running from a clone with or without Firebase, setting up your own Firebase project (AI Logic, App Check, Firestore, Remote Config) step by step, turning on the on-device model in Chrome, checking it works, and what to do when something goes wrong. The short version:

**Web.** Needs Node 24.12 or newer (the Firebase SDK's own requirement).

```bash
git clone https://github.com/padmanabhan-r/Unhinged.git
cd Unhinged/web
npm ci
npm test             # unit tests
npm run test:rules   # the Firestore rules, in the emulator (needs a JDK and the Firebase CLI)
npm run dev          # then open the URL it prints
```

The hosted copy is at [unhinged-log.web.app](https://unhinged-log.web.app). To deploy your own, with the Firebase CLI
signed in and `.firebaserc` pointing at your project:

```bash
cd web && npm run build && cd ..
firebase deploy --only hosting,firestore,remoteconfig,auth
```

That publishes the site, the Firestore rules, the Remote Config template and anonymous sign-in, all from
`firebase.json`.

**Android.** Needs JDK 17 or newer and the Android SDK with Platform 37.2 (Android Studio provides both). Gradle finds the SDK through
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

Without Firebase both apps still log, read clean shorthand with the rules, count the week and write tomorrow's
session from your own log; no model runs, on the device or in the cloud, so reading messy lines, notes about the body,
voice and plan import need a Firebase project with AI Logic and App Check. To connect your own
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

Working on both platforms: typed logging read by rules and then by a model, with the model's reading checked
against the rules before it is shown, notes about the body kept on the device, earlier days and rest days said in
words ("rested Monday, Saturday bench 4x8"), one log per day, the "Off the rails" line, kilograms or pounds,
voice, the confirm sheet with editing by hand, timed activities, the four lines and their dials, History with
change, delete and undo, Home with how you are doing and what needs attention, the week map, tomorrow's session
written in the cloud and marked from your notes, editing or typing your own, plan import, the coach to talk a plan through, "Do this tomorrow" from any plan day,
the reader check under Developer details, the reader's state on the Log screen, reporting a model's answer, settings from Remote Config, optional sign-in with
Google and two-way sync, a page for every line and every lift with your usual, new bests, the first-run tour, and
eight weeks of sample data that is labelled and removed in one tap. The privacy policy is at
[unhinged-log.web.app/privacy](https://unhinged-log.web.app/privacy).

- A weight said relative to last time ("up 2.5 from last time") is not read yet; it can be fixed with a tap.
- The on-device path needs Chrome's built-in model or a supported phone; elsewhere reading happens in the cloud,
  which needs a connection. Voice and plan import are cloud only, since the on-device models take neither audio nor
  a PDF through Firebase AI Logic.
- Each browser or phone gets 40 cloud calls a day. After that the rules and the device model still read, and the
  Log screen says the cloud allowance is used up.
- The reader is English only.
- Sync settles a record changed on two devices by the later change; edits to the same session on two devices
  before either syncs keep only the later one.
- The APK from the release page is signed with a different key from the Google Play version, so App Check may
  refuse its cloud calls; the app then says so, and everything on the device keeps working.

## Next steps

- **The iOS app**, on the same Firebase AI Logic hybrid SDK, so the same split runs on an iPhone.
- **A paid plan for the cloud features.** Logging, the week and History stay free, since they run on the device; the
  cloud features (the coach, tomorrow's session, plan import and voice) become a subscription with a free trial,
  after judging.
- **Refining the app** from feedback and from our own use.

## Repository

| Path | What it is |
|---|---|
| `web/` | The web app: React, TypeScript, Vite |
| `android/` | The Android app: Kotlin, Jetpack Compose |
| `shared/` | The test lines both platforms read, the list each must pass, the 60 held-out lines, and a model's answer to a plan both must read in full |
| `SETUP.md` | Step-by-step guide to run the project from a fresh clone, with or without your own Firebase project |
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

Apache-2.0. See [LICENSE](LICENSE) and [NOTICE](NOTICE).

Copyright 2026 Padmanabhan and Sharmila, who ship apps as HammerLimbo Tech. The idea is theirs together; built by Padmanabhan (lead developer), with Sharmila testing every build and suggesting refinements.
