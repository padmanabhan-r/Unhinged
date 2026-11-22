// Voice: hold the mic, say what you did, and the words land in the text box to be checked like typed ones.
// The recording is written down by the cloud model through Firebase AI Logic, because the on-device models
// cannot take audio through it. So speaking sends the recording off the device, and the app says so before
// the first use; anything about the body is better typed, since typed notes never leave the device.

/** The longest recording that is sent. A gym line takes a few seconds to say. */
export const MAX_SECONDS = 20
/** What the recording is turned into before it is sent: mono, 16 kHz, 16-bit. Small, and a format the model takes. */
export const RATE = 16000

/** A WAV file (PCM, 16-bit, mono) from samples in the range -1 to 1. */
export function wavFrom(samples: Float32Array, rate = RATE): Uint8Array {
  const out = new DataView(new ArrayBuffer(44 + samples.length * 2))
  const text = (at: number, s: string) => {
    for (let i = 0; i < s.length; i++) out.setUint8(at + i, s.charCodeAt(i))
  }
  text(0, 'RIFF')
  out.setUint32(4, 36 + samples.length * 2, true)
  text(8, 'WAVE')
  text(12, 'fmt ')
  out.setUint32(16, 16, true)
  out.setUint16(20, 1, true) // PCM
  out.setUint16(22, 1, true) // one channel
  out.setUint32(24, rate, true)
  out.setUint32(28, rate * 2, true)
  out.setUint16(32, 2, true)
  out.setUint16(34, 16, true)
  text(36, 'data')
  out.setUint32(40, samples.length * 2, true)
  for (let i = 0; i < samples.length; i++) {
    const s = Math.max(-1, Math.min(1, samples[i]))
    out.setInt16(44 + i * 2, Math.round(s < 0 ? s * 0x8000 : s * 0x7fff), true)
  }
  return new Uint8Array(out.buffer)
}

export function toBase64(bytes: Uint8Array): string {
  let s = ''
  for (let i = 0; i < bytes.length; i += 0x8000) s += String.fromCharCode(...bytes.subarray(i, i + 0x8000))
  return btoa(s)
}

/** True when the samples hold something louder than room noise, so silence is not sent to the cloud. */
export function heardSomething(samples: Float32Array): boolean {
  let sum = 0
  for (let i = 0; i < samples.length; i++) sum += samples[i] * samples[i]
  return samples.length > RATE * 0.3 && Math.sqrt(sum / samples.length) > 0.004
}

/**
 * Tidies what the model wrote down: one line, no quotation marks or full stop around it, and nothing at all
 * when the model says it heard nothing. The words themselves are left as they are for the person to check.
 */
export function tidyTranscript(raw: string): string {
  const t = raw.replace(/\s+/g, ' ').trim().replace(/^["'“‘]+|["'”’]+$/g, '').replace(/[.。]+$/, '').trim()
  if (!t || /^\[?\(?(?:inaudible|silence|no speech|no audio|nothing|empty|blank)[^a-z]*$/i.test(t)) return ''
  return t.slice(0, 400)
}

/** Decodes a recording and returns it as mono samples at 16 kHz, at most MAX_SECONDS of it. Browser only. */
export async function samplesFrom(recording: Blob): Promise<Float32Array> {
  const Ctx = window.AudioContext
  const ctx = new Ctx()
  try {
    const decoded = await ctx.decodeAudioData(await recording.arrayBuffer())
    const seconds = Math.min(decoded.duration, MAX_SECONDS)
    const offline = new OfflineAudioContext(1, Math.max(1, Math.ceil(seconds * RATE)), RATE)
    const src = offline.createBufferSource()
    src.buffer = decoded
    src.connect(offline.destination)
    src.start()
    return (await offline.startRendering()).getChannelData(0)
  } finally {
    void ctx.close()
  }
}

/** Holds the microphone while the person speaks. Browser only. */
export class Recorder {
  private stream: MediaStream | null = null
  private rec: MediaRecorder | null = null
  private chunks: Blob[] = []
  private meter: { ctx: AudioContext; node: AnalyserNode; data: Uint8Array<ArrayBuffer> } | null = null

  /** Starts recording from the microphone, or from a stream handed in (used to check the path without a mic). */
  async start(from?: MediaStream): Promise<void> {
    this.stream = from ?? (await navigator.mediaDevices.getUserMedia({ audio: { channelCount: 1, echoCancellation: true, noiseSuppression: true } }))
    this.chunks = []
    this.rec = new MediaRecorder(this.stream)
    this.rec.ondataavailable = (e) => {
      if (e.data.size) this.chunks.push(e.data)
    }
    this.rec.start()
    try {
      const ctx = new AudioContext()
      const node = ctx.createAnalyser()
      node.fftSize = 256
      ctx.createMediaStreamSource(this.stream).connect(node)
      this.meter = { ctx, node, data: new Uint8Array(node.fftSize) }
    } catch {
      this.meter = null
    }
  }

  /** How loud it is right now, 0 to 1, for the ring around the mic. */
  level(): number {
    if (!this.meter) return 0
    this.meter.node.getByteTimeDomainData(this.meter.data)
    let peak = 0
    for (const v of this.meter.data) peak = Math.max(peak, Math.abs(v - 128))
    return Math.min(1, peak / 64)
  }

  /** Stops, lets go of the microphone, and returns what was recorded as samples, or null when it was too quiet or too short. */
  async stop(): Promise<Float32Array | null> {
    const rec = this.rec
    if (!rec) return null
    // The recorder may already have stopped by itself (the microphone was unplugged); never wait on it for long.
    if (rec.state !== 'inactive') {
      await new Promise<void>((resolve) => {
        rec.onstop = () => resolve()
        setTimeout(resolve, 1500)
        rec.stop()
      })
    }
    this.release()
    if (!this.chunks.length) return null
    const samples = await samplesFrom(new Blob(this.chunks, { type: rec.mimeType })).catch(() => null)
    return samples && heardSomething(samples) ? samples : null
  }

  /** Lets go of the microphone without keeping anything. */
  release(): void {
    this.stream?.getTracks().forEach((t) => t.stop())
    this.stream = null
    this.rec = null
    void this.meter?.ctx.close()
    this.meter = null
  }
}

const AGREED = 'unhinged.mic.v1'

/** Whether the person has agreed to recordings being sent to the cloud to be written down. Asked once. */
export const micAgreed = (kv: Pick<Storage, 'getItem'>) => kv.getItem(AGREED) === 'yes'
export const agreeToMic = (kv: Pick<Storage, 'setItem'>) => kv.setItem(AGREED, 'yes')
