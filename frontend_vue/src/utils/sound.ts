/**
 * 零外部资源 Web Audio API 合成轻盈交互音效
 * 默认静音，由用户主动开启后发声；全部音量克制在 0.05–0.12 区间。
 */

let enabled = false
let ctx: AudioContext | null = null

const getCtx = (): AudioContext | null => {
  if (!enabled || typeof window === 'undefined') return null
  try {
    const AudioCtor =
      window.AudioContext ||
      (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext
    if (!AudioCtor) return null
    if (!ctx) {
      ctx = new AudioCtor()
    }
    if (ctx.state === 'suspended') {
      void ctx.resume().catch(() => {})
    }
    return ctx
  } catch {
    return null
  }
}

export const setSoundEnabled = (next: boolean) => {
  enabled = next
}

export const isSoundEnabled = () => enabled

const playTone = (
  freq: number,
  duration: number,
  options: {
    type?: OscillatorType
    volume?: number
    endFreq?: number
    delay?: number
  } = {},
) => {
  const audio = getCtx()
  if (!audio) return
  try {
    const now = audio.currentTime + (options.delay ?? 0)
    const osc = audio.createOscillator()
    const gain = audio.createGain()
    const peak = Math.min(Math.max(options.volume ?? 0.06, 0.01), 0.12)

    osc.type = options.type ?? 'sine'
    osc.frequency.setValueAtTime(freq, now)
    if (options.endFreq) {
      osc.frequency.exponentialRampToValueAtTime(options.endFreq, now + duration)
    }

    gain.gain.setValueAtTime(0.0001, now)
    gain.gain.linearRampToValueAtTime(peak, now + 0.012)
    gain.gain.exponentialRampToValueAtTime(0.0001, now + duration)

    osc.connect(gain)
    gain.connect(audio.destination)
    osc.start(now)
    osc.stop(now + duration + 0.02)
  } catch {
    // 忽略浏览器音频策略或硬件异常
  }
}

export const playTap = () => {
  playTone(660, 0.065, { type: 'sine', volume: 0.05, endFreq: 880 })
}

export const playThemeSwitch = (toDark: boolean) => {
  if (toDark) {
    playTone(520, 0.18, { type: 'triangle', volume: 0.06, endFreq: 290 })
    playTone(390, 0.22, { type: 'sine', volume: 0.05, endFreq: 220, delay: 0.05 })
  } else {
    playTone(360, 0.16, { type: 'triangle', volume: 0.06, endFreq: 640 })
    playTone(520, 0.22, { type: 'sine', volume: 0.055, endFreq: 840, delay: 0.05 })
  }
}

export const playHeart = () => {
  playTone(587.33, 0.14, { type: 'sine', volume: 0.06, endFreq: 783.99 })
  playTone(880, 0.2, { type: 'sine', volume: 0.055, endFreq: 1046.5, delay: 0.07 })
}

export const playFlip = () => {
  playTone(420, 0.09, { type: 'triangle', volume: 0.055, endFreq: 620 })
}

export const playCelebrate = () => {
  const notes = [523.25, 659.25, 783.99, 1046.5]
  notes.forEach((freq, idx) => {
    playTone(freq, 0.28, { type: 'triangle', volume: 0.065, delay: idx * 0.07 })
  })
}

export const playGameHit = (hits: number) => {
  const base = 440 + Math.min(Math.max(hits, 1), 4) * 95
  playTone(base, 0.12, { type: 'sine', volume: 0.065, endFreq: base * 1.25 })
  if (hits >= 3) {
    playTone(base * 1.5, 0.16, { type: 'triangle', volume: 0.06, delay: 0.06 })
  }
}

export const playGameBoom = () => {
  playTone(170, 0.26, { type: 'sawtooth', volume: 0.09, endFreq: 52 })
  playTone(110, 0.32, { type: 'triangle', volume: 0.08, endFreq: 38, delay: 0.03 })
}
