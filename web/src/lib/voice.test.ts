import { describe, expect, it } from 'vitest'
import { agreeToMic, heardSomething, micAgreed, RATE, tidyTranscript, toBase64, wavFrom } from './voice'

describe('the recording that is sent', () => {
  it('is a 16 kHz, 16-bit, mono WAV file', () => {
    const wav = wavFrom(new Float32Array([0, 0.5, -0.5, 1, -1, 2]))
    const v = new DataView(wav.buffer)
    const text = (at: number) => String.fromCharCode(...wav.subarray(at, at + 4))
    expect(text(0)).toBe('RIFF')
    expect(text(8)).toBe('WAVE')
    expect(v.getUint16(20, true)).toBe(1)
    expect(v.getUint16(22, true)).toBe(1)
    expect(v.getUint32(24, true)).toBe(RATE)
    expect(v.getUint16(34, true)).toBe(16)
    expect(v.getUint32(40, true)).toBe(12)
    expect(wav.length).toBe(44 + 12)
    // Samples outside the range are held at the edge, not wrapped round.
    expect([0, 1, 2, 3, 4, 5].map((i) => v.getInt16(44 + i * 2, true))).toEqual([0, 16384, -16384, 32767, -32768, 32767])
  })

  it('encodes to base64 in pieces', () => {
    const bytes = new Uint8Array(70000).map((_, i) => i % 251)
    expect(Uint8Array.from(atob(toBase64(bytes)), (c) => c.charCodeAt(0))).toEqual(bytes)
  })

  it('is not sent when nothing was said', () => {
    expect(heardSomething(new Float32Array(RATE))).toBe(false)
    expect(heardSomething(new Float32Array(RATE).fill(0.0005))).toBe(false)
    expect(heardSomething(new Float32Array(RATE * 0.1).fill(0.2))).toBe(false)
    expect(heardSomething(Float32Array.from({ length: RATE }, (_, i) => 0.2 * Math.sin(i / 10)))).toBe(true)
  })
})

describe('what the model wrote down', () => {
  it('is tidied to one line with nothing around it', () => {
    expect(tidyTranscript('  "Bench four sets of eight at sixty."\n')).toBe('Bench four sets of eight at sixty')
    expect(tidyTranscript('squats five by five at 80,\nthen a 20 minute run')).toBe('squats five by five at 80, then a 20 minute run')
  })

  it('is empty when the model heard nothing', () => {
    for (const t of ['', '  ', '[inaudible]', 'Inaudible.', '(silence)', 'No speech']) expect(tidyTranscript(t)).toBe('')
  })
})

describe('agreeing to the mic', () => {
  it('is asked once and remembered', () => {
    const data = new Map<string, string>()
    const kv = { getItem: (k: string) => data.get(k) ?? null, setItem: (k: string, v: string) => void data.set(k, v) }
    expect(micAgreed(kv)).toBe(false)
    agreeToMic(kv)
    expect(micAgreed(kv)).toBe(true)
  })
})
