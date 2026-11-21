import { defineConfig } from 'vitest/config'

// Evaluations call live models, so they never run with `npm test`.
export default defineConfig({ test: { include: ['eval/**/*.eval.ts'] } })
