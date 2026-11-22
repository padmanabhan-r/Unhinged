import { Dials } from './Dials'
import { ArrowIcon, Rail } from './Log'

/** First launch: what the app is, shown by example, and two ways in. */
export function Welcome({ onStart, onSample }: { onStart: () => void; onSample: () => void }) {
  return (
    <>
      <main className="page log welcome" style={{ ['--line' as string]: 'var(--strength)' }}>
        <div className="pitch">
          <small className="kicker">The Workout Tracker</small>
          <h2>No plan. Still counts.</h2>
          <p>A workout tracker for people who train however the day allows. Lifting, a run, a game of badminton, a class: type or say what you did, the way you would text it. It comes back sorted for you to check, and nothing is saved until you have looked.</p>
        </div>

        <Dials sessions={[]} active="strength" />

        <div className="row">
          <Rail kind="origin" />
          <div className="words">
            <small>You type</small>
            <p>bench 4x8 @60, ohp 3x10 @30</p>
          </div>
        </div>
        <div className="row stn">
          <Rail kind="station" ticks={4} />
          <div className="stnbody" style={{ animationDelay: '350ms' }}>
            <div className="r1">
              <h2>Bench press</h2>
              <span className="kg">
                60<span>kg</span>
              </span>
            </div>
            <div className="r2">
              <span className="sr">4 × 8</span>
              <span className="unit">sets × reps</span>
            </div>
          </div>
        </div>
        <div className="row stn">
          <Rail kind="station" ticks={3} />
          <div className="stnbody" style={{ animationDelay: '600ms' }}>
            <div className="r1">
              <h2>Overhead press</h2>
              <span className="kg">
                30<span>kg</span>
              </span>
            </div>
            <div className="r2">
              <span className="sr">3 × 10</span>
              <span className="unit">sets × reps</span>
            </div>
          </div>
        </div>

        <div className="row tail">
          <Rail kind="pass" />
        </div>
      </main>

      <div className="dock">
        <button className="save" onClick={onStart}>
          <span className="roundel" aria-hidden="true" />
          <span>Start logging</span>
          <ArrowIcon />
        </button>
        <button className="btn wide" onClick={onSample}>
          Try with sample data
        </button>
        <p className="smallprint">For adults (18+). Unhinged keeps a log of what you tell it. It does not give medical advice. <a href="/privacy">Privacy</a></p>
      </div>
    </>
  )
}
