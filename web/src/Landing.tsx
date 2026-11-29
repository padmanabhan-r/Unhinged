import { useEffect, useState } from 'react'
import './landing.css'

// The product's front page on the web: what it is, shown by doing it, and the ways in. The app itself is at /app.
// Nothing here loads Firebase, so the page opens fast.

const PLAY = 'https://play.google.com/store/apps/details?id=site.hammerlimbo.unhinged'

/** The line typed in the hero, and the stations it becomes, exactly as the app reads it. */
const LINE = 'bench 4x8 @60, badminton 1 hr, 5k run in 28 min'
const STATIONS = [
  { name: 'Bench press', line: 'strength', work: '4 × 8', amount: '60', unit: 'kg', kind: 'lift' },
  { name: 'Badminton', line: 'sport', work: 'Sport line', amount: '60', unit: 'min', kind: 'activity' },
  { name: 'Run', line: 'cardio', work: 'Cardio line', amount: '28', unit: 'min', kind: 'activity' },
] as const

const reduced = () => typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches

/** The hero: a line being typed, then read onto its lines, the way the Log screen draws it. Plays once. */
function RouteDemo() {
  const [typed, setTyped] = useState(() => (reduced() ? LINE.length : 0))
  const [shown, setShown] = useState(() => (reduced() ? STATIONS.length : 0))

  useEffect(() => {
    if (reduced()) return
    let i = 0
    let t = window.setTimeout(function type() {
      i++
      setTyped(i)
      if (i < LINE.length) t = window.setTimeout(type, 38)
      else {
        let s = 0
        t = window.setTimeout(function station() {
          s++
          setShown(s)
          if (s < STATIONS.length) t = window.setTimeout(station, 260)
        }, 380)
      }
    }, 900)
    return () => window.clearTimeout(t)
  }, [])

  return (
    <figure className="lp-demo" aria-label={`The line "${LINE}" read as Bench press 4 by 8 at 60 kilograms on the Strength line, Badminton 60 minutes on the Sport line, and a 28 minute run on the Cardio line`}>
      <div className="lp-typed" aria-hidden="true">
        <small>You typed</small>
        <p>
          {LINE.slice(0, typed)}
          <i className={typed < LINE.length ? 'caret on' : 'caret'} />
        </p>
      </div>
      <ol className="lp-route" aria-hidden="true">
        {STATIONS.map((s, i) => (
          <li key={s.name} className={`${s.kind}${i < shown ? ' in' : ''}`} style={{ ['--line' as string]: `var(--${s.line})` }}>
            <span className="stop" />
            <span className="name">{s.name}</span>
            <span className="amount">
              {s.amount}
              <small>{s.unit}</small>
            </span>
            <span className="work">{s.work}</span>
          </li>
        ))}
      </ol>
    </figure>
  )
}

const LINES = [
  { line: 'strength', name: 'Strength', counts: 'sets', examples: ['Bench press', 'Squats', 'Kettlebells', 'Pull-ups'] },
  { line: 'cardio', name: 'Cardio', counts: 'minutes', examples: ['Run', 'Ride', 'Swim', 'Rowing'] },
  { line: 'sport', name: 'Sport', counts: 'minutes', examples: ['Badminton', 'Football', 'Climbing', 'Tennis'] },
  { line: 'mobility', name: 'Mobility', counts: 'minutes', examples: ['Yoga', 'Pilates', 'Stretching', 'Foam roller'] },
] as const

export function Landing() {
  useEffect(() => {
    document.documentElement.classList.add('lp-page')
    return () => document.documentElement.classList.remove('lp-page')
  }, [])

  return (
    <div className="lp">
      <header className="lp-head">
        <a className="lp-mark" href="/" aria-label="Unhinged - The Workout Tracker">
          <b>Unhinged</b>
          <span>The Workout Tracker</span>
        </a>
        <a className="lp-open" href="/app">
          Open the app
        </a>
      </header>

      <main>
        <section className="lp-hero">
          <div className="lp-pitch">
            <h1>
              Messy workouts in.
              <br />
              Clean logs out.
            </h1>
            <p className="lp-lede">
              For people who train however the day allows: lifting, a run, a game of badminton, a class a friend dragged
              you to. Type or say what you did, the way you would text it, and it comes back counted: every set, every
              minute, on one of four lines.
            </p>
            <div className="lp-ctas">
              <a className="lp-primary" href="/app?start=log">
                <span className="roundel" aria-hidden="true" />
                Start logging
              </a>
              <a className="lp-secondary" href="/app?start=sample">
                Try it with sample data
              </a>
            </div>
            <div className="lp-play lp-play-top">
              <a className="lp-qr-link" href={PLAY} rel="noopener">
                <img className="lp-qr" src="/home/play-qr.png" alt="QR code that opens Unhinged on Google Play" width="180" height="180" />
              </a>
              <div className="lp-get">
                <a href={PLAY} rel="noopener">
                  <img className="lp-badge" src="/home/google-play-badge.png" alt="Get it on Google Play" width="646" height="250" />
                </a>
                <small>
                  <span className="lp-scan">Scan to install on Android. </span>Google Play and the Google Play logo are trademarks of
                  Google LLC.
                </small>
              </div>
            </div>
            <p className="lp-note">Free, and no account needed. In Chrome on your computer, and on Android.</p>
          </div>
          <RouteDemo />
        </section>

        <section className="lp-steps" aria-labelledby="steps">
          <h2 id="steps">From one line to your whole week</h2>
          <ol>
            <li>
              <h3>Say what you did</h3>
              <p>Type it the way you would text it, or tap the mic and say it. Sets, reps, weights and minutes, in any order.</p>
              <img src="/home/log.jpg" alt="The Log screen: a typed line read as Bench press 4 by 8 at 60 kilograms and a lateral raise on the red Strength line, then an hour of badminton on the amber Sport line." loading="lazy" width="1074" height="1120" />
            </li>
            <li>
              <h3>Check it, then save</h3>
              <p>Each lift and activity lands as a station you can fix with a tap. A weight you left out is filled from last time and marked until you confirm it.</p>
              <img src="/home/editor.jpg" alt="A station opened for fixing: the lift's name, steppers for sets, reps and weight, and Done." loading="lazy" width="1074" height="1120" />
            </li>
            <li>
              <h3>See your week, and tomorrow</h3>
              <p>Home says how the week is going and what needs attention, like a side you keep skipping or no rest day. Plan holds tomorrow's session, yours to change.</p>
              <img src="/home/home.jpg" alt="Home: a line on how the week is going, four dials, a lopsided week flagged under Needs attention, and tomorrow's session." loading="lazy" width="1074" height="1120" />
            </li>
          </ol>
        </section>

        <section className="lp-lines" aria-labelledby="lines">
          <h2 id="lines">Everything lands on one of four lines</h2>
          <p className="lp-sub">Whatever the day allowed, it counts somewhere. Strength counts sets; the other three count minutes.</p>
          <ul>
            {LINES.map((l) => (
              <li key={l.line} style={{ ['--line' as string]: `var(--${l.line})` }}>
                <h3>
                  {l.name}
                  <small>{l.counts}</small>
                </h3>
                <ol aria-label={`On the ${l.name} line`}>
                  {l.examples.map((e) => (
                    <li key={e}>{e}</li>
                  ))}
                </ol>
              </li>
            ))}
          </ul>
        </section>

        <section className="lp-private" aria-labelledby="private">
          <h2 id="private">Yours, and on your device</h2>
          <dl>
            <div>
              <dt>Notes about your body stay put</dt>
              <dd>"Left knee felt twingy" is split off what you type and kept on your device only. Typed, it never leaves it; spoken, the recording is written down in the cloud first.</dd>
            </div>
            <div>
              <dt>Read on your device when it can</dt>
              <dd>Messy lines are read by the AI model built into Chrome or your Android phone where there is one, and in the cloud where there is not. Clean shorthand needs no signal at all.</dd>
            </div>
            <div>
              <dt>No ads, and an account only if you want one</dt>
              <dd>Your log lives on your device. Sign in with Google to keep it in step between your phone and the web, and delete the account whenever you like.</dd>
            </div>
          </dl>
        </section>

        <section className="lp-android" aria-labelledby="android">
          <div className="lp-android-text">
            <h2 id="android">On your phone too</h2>
            <p>The same app, built natively for Android. On a phone with its own AI model it reads in the gym with no signal.</p>
          </div>
          <div className="lp-phones" aria-hidden="true">
            <img src="/home/android-home.jpg" alt="" loading="lazy" width="540" height="1199" />
            <img src="/home/android-log.jpg" alt="" loading="lazy" width="540" height="1199" />
          </div>
        </section>
      </main>

      <footer className="lp-foot">
        <p>
          <b>Unhinged - The Workout Tracker.</b> For adults (18+). It keeps a log of what you tell it and does not give
          medical advice.
        </p>
        <p className="lp-links">
          <a href="/app">Open the app</a>
          <a href="/privacy">Privacy policy</a>
          <a href={PLAY} rel="noopener">Google Play</a>
        </p>
        <p className="lp-made">Built with Firebase AI Logic for #BuildHybridAI 2026.</p>
      </footer>
    </div>
  )
}
