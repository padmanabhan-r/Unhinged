// Scores the model reader's cloud path on the shared test lines. Calls a live model, so it is not part
// of `npm test`; run it with `npm run eval:cloud`. Needs web/.env.local with the Firebase config and an
// App Check debug token registered in the console.
import { readFileSync, writeFileSync } from 'node:fs'
import { loadEnv } from 'vite'
import { it } from 'vitest'
import doc from '../../shared/shorthand-cases.json'
import { CLOUD_MODEL } from '../src/lib/ai'
import { fromModel, modelInput, parseModelText, READING_SCHEMA, readingPrompt } from '../src/lib/modelReader'
import type { Read } from '../src/lib/parse'
import { matches, type Case, type Reading } from '../src/lib/score'

const env = loadEnv('development', process.cwd(), 'VITE_')
const PROJECT = env.VITE_FIREBASE_PROJECT_ID
const APP = env.VITE_FIREBASE_APP_ID
const KEY = env.VITE_FIREBASE_API_KEY

async function appCheckToken(): Promise<string> {
  const r = await fetch(`https://firebaseappcheck.googleapis.com/v1/projects/${PROJECT}/apps/${APP}:exchangeDebugToken?key=${KEY}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ debugToken: env.VITE_APPCHECK_DEBUG_TOKEN }),
  })
  const j = (await r.json()) as { token?: string; error?: { message: string } }
  if (!j.token) throw new Error('App Check: ' + (j.error?.message ?? r.status))
  return j.token
}

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms))

/** The free tier allows only a few requests a minute, so requests are spaced and a refusal is retried. */
async function ask(token: string, text: string): Promise<{ json: unknown; ms: number }> {
  for (let attempt = 0; ; attempt++) {
    try {
      await sleep(4500)
      return await askOnce(token, text)
    } catch (e) {
      if (attempt >= 3 || !/quota|rate|exhausted/i.test(String(e))) throw e
      console.log(`rate limited, waiting 60 s (attempt ${attempt + 1})`)
      await sleep(60_000)
    }
  }
}

async function askOnce(token: string, text: string): Promise<{ json: unknown; ms: number }> {
  const t0 = performance.now()
  const r = await fetch(`https://firebasevertexai.googleapis.com/v1beta/projects/${PROJECT}/models/${CLOUD_MODEL}:generateContent`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'x-goog-api-key': KEY, 'X-Firebase-AppCheck': token },
    body: JSON.stringify({
      contents: [{ role: 'user', parts: [{ text: readingPrompt(modelInput(text)) }] }],
      generationConfig: { maxOutputTokens: 400, responseMimeType: 'application/json', responseJsonSchema: READING_SCHEMA },
    }),
  })
  const j = (await r.json()) as { candidates?: Array<{ content: { parts: Array<{ text: string }> } }>; error?: { message: string } }
  if (j.error) throw new Error(j.error.message)
  return { json: parseModelText(j.candidates?.[0]?.content.parts.map((p) => p.text).join('') ?? ''), ms: Math.round(performance.now() - t0) }
}

const toReading = (read: Read[]): Reading => ({
  lifts: read.flatMap((r) => (r.kind === 'lift' ? [{ lift: r.station.name, sets: r.station.sets, reps: r.station.reps ?? undefined, seconds: r.station.seconds ?? undefined, kg: r.station.kg }] : [])),
  classes: read.flatMap((r) => (r.kind === 'class' ? [{ name: r.block.name, minutes: r.block.minutes }] : [])),
})

// Another set of lines in the same shape can be scored with EVAL_SET=path/to/set.json (for example a set kept
// out of the repository). The result is written next to it, or to eval/cloud-result.json for the shared set.
const setPath = process.env.EVAL_SET
const set = (setPath ? JSON.parse(readFileSync(setPath, 'utf8')) : doc) as { cases: Case[] }
const outPath = setPath ? setPath.replace(/\.json$/, '') + '.cloud-result.json' : 'eval/cloud-result.json'

it('scores the cloud path', { timeout: 3_600_000 }, async () => {
  const token = await appCheckToken()
  const rows = []
  for (const c of set.cases) {
    // The whole line goes to the model, as the app sends it, with the weights known before it.
    const last = c.lastWeights ?? {}
    let got: Reading = { lifts: [], classes: [] }
    let ms = 0
    let error: string | undefined
    try {
      const a = await ask(token, c.text)
      ms = a.ms
      got = toReading(fromModel(a.json, c.text, {}, (n) => last[n] ?? null) ?? [])
    } catch (e) {
      error = String(e).slice(0, 120)
    }
    rows.push({ id: c.id, category: c.category, ok: matches(c.expect, got), ms, got, error })
  }
  const passed = rows.filter((r) => r.ok).length
  const byCat: Record<string, string> = {}
  for (const r of rows) {
    const [p, t] = (byCat[r.category] ?? '0/0').split('/').map(Number)
    byCat[r.category] = `${p + (r.ok ? 1 : 0)}/${t + 1}`
  }
  const timed = rows.filter((r) => !r.error).map((r) => r.ms)
  const median = (xs: number[]) => xs.sort((a, b) => a - b)[Math.floor(xs.length / 2)] ?? 0
  const summary = { when: new Date().toISOString(), path: 'cloud', model: CLOUD_MODEL, set: setPath ?? 'shared/shorthand-cases.json', passed, total: rows.length, byCat, errors: rows.length - timed.length, medianMs: median(timed), failed: rows.filter((r) => !r.ok).map((r) => ({ id: r.id, text: set.cases.find((c) => c.id === r.id)?.text, got: r.got, error: r.error })) }
  writeFileSync(outPath, JSON.stringify(summary, null, 2) + '\n')
  console.log(JSON.stringify({ passed, total: rows.length, byCat, errors: summary.errors, medianMs: summary.medianMs }))
})
