import { defineConfig } from 'vitest/config'

// The Firestore rules tests. They need the Firestore emulator, so they run through `npm run test:rules`
// and are kept out of the unit tests, which never touch a network.
export default defineConfig({
  test: { include: ['rules/**/*.rules.ts'], testTimeout: 20000, hookTimeout: 30000 },
})
