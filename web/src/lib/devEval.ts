// Development only: scores the model reader on the shared test lines, on one path at a time.
// Loaded by main.tsx in development; never part of the published build.
import { InferenceMode } from 'firebase/ai'
import doc from '../../../shared/shorthand-cases.json'
import { readWithModel } from './ai'
import { readParts } from './parse'
import { matches, type Case, type Reading } from './score'

const toReading = (read: ReturnType<typeof readParts>[number]['read']): Reading => ({
  lifts: read.flatMap((r) => (r.kind === 'lift' ? [{ lift: r.station.name, sets: r.station.sets, reps: r.station.reps ?? undefined, seconds: r.station.seconds ?? undefined, kg: r.station.kg }] : [])),
  classes: read.flatMap((r) => (r.kind === 'class' ? [{ name: r.block.name, minutes: r.block.minutes }] : [])),
})

export interface EvalRow {
  id: string
  category: string
  ok: boolean
  served: string
  ms: number
  got: Reading
}

/**
 * Reads every test line the way the app does: the rules first, then the model for the parts the rules
 * could not read. `mode` forces one path so each can be measured on its own.
 */
export async function evalReader(which: 'device' | 'cloud'): Promise<{ passed: number; total: number; rows: EvalRow[] }> {
  const mode = which === 'device' ? InferenceMode.ONLY_ON_DEVICE : InferenceMode.ONLY_IN_CLOUD
  const rows: EvalRow[] = []
  for (const c of doc.cases as Case[]) {
    const last = c.lastWeights ?? {}
    const parts = readParts(c.text, (n) => last[n] ?? null)
    let served = 'rules'
    let ms = 0
    const read = []
    for (const p of parts) {
      if (p.unread) {
        try {
          const r = await readWithModel(p.workout, p.source, {}, mode)
          served = r.served
          ms += r.ms
          read.push(...(r.read ?? p.read))
        } catch (e) {
          served = 'error: ' + String(e).slice(0, 80)
          read.push(...p.read)
        }
      } else read.push(...p.read)
    }
    const got = toReading(read)
    rows.push({ id: c.id, category: c.category, ok: matches(c.expect, got), served, ms, got })
  }
  return { passed: rows.filter((r) => r.ok).length, total: rows.length, rows }
}
