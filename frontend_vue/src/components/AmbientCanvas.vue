<script setup lang="ts">
/**
 * 双层全站互动粒子与氛围光影画布
 * - 背景层（z-index: 0）：深色为闪烁星海 + 指针近邻连线 + 呼吸极光；浅色为漂浮玫瑰花瓣与柔光散景。
 * - 前景层（z-index: 9990）：鼠标星尘尾迹、全站轻点绽放微粒、以及 fxBus 发射的爱心/彩纸/烟花/爆破/波纹。
 * - 三档强度（vivid / refined / minimal）：minimal 模式立即清空画布并停止 RAF，零 CPU 消耗。
 */
import { onMounted, onUnmounted, ref, watch } from 'vue'
import { useUiStore } from '@/stores/ui'
import { onFx, type FxBurst } from '@/utils/fxBus'

interface Star {
  x: number
  y: number
  r: number
  alpha: number
  phase: number
  speed: number
  tint: string
}

interface Petal {
  x: number
  y: number
  vx: number
  vy: number
  r: number
  angle: number
  spin: number
  alpha: number
  kind: 'petal' | 'bokeh'
  tint: string
}

interface Particle {
  x: number
  y: number
  vx: number
  vy: number
  life: number
  maxLife: number
  size: number
  color: string
  shape: 'circle' | 'heart' | 'confetti' | 'spark' | 'ring'
  rotation: number
  spin: number
  gravity: number
}

interface AuroraOrb {
  bx: number
  by: number
  r: number
  phase: number
  speed: number
}

const uiStore = useUiStore()
const bgCanvasRef = ref<HTMLCanvasElement | null>(null)
const fxCanvasRef = ref<HTMLCanvasElement | null>(null)

let bgCtx: CanvasRenderingContext2D | null = null
let fxCtx: CanvasRenderingContext2D | null = null
let vw = 0
let vh = 0
let dpr = 1
let rafId = 0
let lastTime = 0
let lastTrailAt = 0
let stopped = false

const pointer = { x: -999, y: -999, active: false, fine: true }
const stars: Star[] = []
const petals: Petal[] = []
const particles: Particle[] = []
let unsubFx: (() => void) | null = null

const DARK_STAR_TINTS = ['#f5f4f7', '#ffd6e4', '#dfb984', '#c9d7ff']
const LIGHT_PETAL_TINTS = ['rgba(201, 59, 107, 0.28)', 'rgba(232, 106, 150, 0.22)', 'rgba(140, 97, 38, 0.16)', 'rgba(186, 122, 196, 0.18)']
const BURST_DARK = ['#e86a96', '#f497b8', '#dfb984', '#a78bfa', '#6bd6a7', '#ffd6e4']
const BURST_LIGHT = ['#c93b6b', '#e86a96', '#8c6126', '#d977a6', '#1e7e57', '#f4b6c9']

const auroraOrbs: AuroraOrb[] = [
  { bx: 0.18, by: 0.15, r: 0.38, phase: 0, speed: 0.00035 },
  { bx: 0.84, by: 0.22, r: 0.34, phase: 2.1, speed: 0.00028 },
  { bx: 0.52, by: 0.86, r: 0.4, phase: 4.2, speed: 0.00032 },
]

const isDark = () => uiStore.resolvedTheme === 'dark'
const palette = () => (isDark() ? BURST_DARK : BURST_LIGHT)

const seedAmbient = () => {
  stars.length = 0
  petals.length = 0
  if (vw <= 0 || vh <= 0) return

  const dense = uiStore.effectsLevel === 'vivid'
  const starCount = dense ? Math.min(82, Math.max(40, Math.round((vw * vh) / 17000))) : 26
  const petalCount = dense ? Math.min(34, Math.max(16, Math.round((vw * vh) / 42000))) : 12

  for (let i = 0; i < starCount; i += 1) {
    stars.push({
      x: Math.random() * vw,
      y: Math.random() * vh,
      r: 0.8 + Math.random() * 1.8,
      alpha: 0.25 + Math.random() * 0.65,
      phase: Math.random() * Math.PI * 2,
      speed: 0.001 + Math.random() * 0.0022,
      tint: DARK_STAR_TINTS[i % DARK_STAR_TINTS.length]!,
    })
  }

  for (let i = 0; i < petalCount; i += 1) {
    const isPetal = i % 3 !== 0
    petals.push({
      x: Math.random() * vw,
      y: Math.random() * vh,
      vx: (Math.random() - 0.35) * 0.24,
      vy: isPetal ? -0.12 - Math.random() * 0.2 : -0.06 - Math.random() * 0.14,
      r: isPetal ? 5 + Math.random() * 5 : 10 + Math.random() * 16,
      angle: Math.random() * Math.PI * 2,
      spin: (Math.random() - 0.5) * 0.015,
      alpha: isPetal ? 0.38 + Math.random() * 0.36 : 0.18 + Math.random() * 0.22,
      kind: isPetal ? 'petal' : 'bokeh',
      tint: LIGHT_PETAL_TINTS[i % LIGHT_PETAL_TINTS.length]!,
    })
  }
}

const resize = () => {
  vw = window.innerWidth
  vh = window.innerHeight
  dpr = Math.min(window.devicePixelRatio || 1, 2)

  for (const canvas of [bgCanvasRef.value, fxCanvasRef.value]) {
    if (!canvas) continue
    canvas.width = Math.floor(vw * dpr)
    canvas.height = Math.floor(vh * dpr)
    canvas.style.width = `${vw}px`
    canvas.style.height = `${vh}px`
  }

  bgCtx = bgCanvasRef.value?.getContext('2d') ?? null
  fxCtx = fxCanvasRef.value?.getContext('2d') ?? null
  if (bgCtx) bgCtx.setTransform(dpr, 0, 0, dpr, 0, 0)
  if (fxCtx) fxCtx.setTransform(dpr, 0, 0, dpr, 0, 0)
  seedAmbient()
}

const clearAll = () => {
  if (bgCtx) bgCtx.clearRect(0, 0, vw, vh)
  if (fxCtx) fxCtx.clearRect(0, 0, vw, vh)
  particles.length = 0
}

const capParticles = () => {
  if (particles.length > 360) {
    particles.splice(0, particles.length - 360)
  }
}

const spawnHearts = (x: number, y: number, count = 14) => {
  const colors = isDark() ? ['#e86a96', '#f497b8', '#ffd6e4', '#dfb984'] : ['#c93b6b', '#e86a96', '#f497b8', '#8c6126']
  for (let i = 0; i < count; i += 1) {
    const angle = -Math.PI / 2 + (Math.random() - 0.5) * 1.9
    const speed = 1.4 + Math.random() * 3.8
    particles.push({
      x,
      y,
      vx: Math.cos(angle) * speed,
      vy: Math.sin(angle) * speed - 0.8,
      life: 0,
      maxLife: 48 + Math.random() * 34,
      size: 6 + Math.random() * 6,
      color: colors[i % colors.length]!,
      shape: 'heart',
      rotation: (Math.random() - 0.5) * 0.5,
      spin: (Math.random() - 0.5) * 0.04,
      gravity: 0.055,
    })
  }
  capParticles()
}

const spawnConfetti = (x: number, y: number, count = 42) => {
  const colors = palette()
  for (let i = 0; i < count; i += 1) {
    const angle = -Math.PI / 2 + (Math.random() - 0.5) * 2.4
    const speed = 3 + Math.random() * 6.5
    particles.push({
      x,
      y,
      vx: Math.cos(angle) * speed,
      vy: Math.sin(angle) * speed - 1.5,
      life: 0,
      maxLife: 70 + Math.random() * 45,
      size: 5 + Math.random() * 5,
      color: colors[i % colors.length]!,
      shape: 'confetti',
      rotation: Math.random() * Math.PI * 2,
      spin: (Math.random() - 0.5) * 0.24,
      gravity: 0.14,
    })
  }
  capParticles()
}

const spawnFireworks = (x: number, y: number, count = 38) => {
  const colors = palette()
  for (let i = 0; i < count; i += 1) {
    const angle = (Math.PI * 2 * i) / count + (Math.random() - 0.5) * 0.15
    const speed = 1.6 + Math.random() * 5.2
    particles.push({
      x,
      y,
      vx: Math.cos(angle) * speed,
      vy: Math.sin(angle) * speed,
      life: 0,
      maxLife: 46 + Math.random() * 32,
      size: 2.2 + Math.random() * 2.8,
      color: colors[i % colors.length]!,
      shape: 'spark',
      rotation: angle,
      spin: 0,
      gravity: 0.06,
    })
  }
  particles.push({
    x,
    y,
    vx: 0,
    vy: 0,
    life: 0,
    maxLife: 28,
    size: 12,
    color: isDark() ? '#f497b8' : '#c93b6b',
    shape: 'ring',
    rotation: 0,
    spin: 0,
    gravity: 0,
  })
  capParticles()
}

const spawnExplosion = (x: number, y: number) => {
  const colors = ['#ff6b6b', '#f2798f', '#dfb984', '#ffa94d']
  for (let i = 0; i < 46; i += 1) {
    const angle = Math.random() * Math.PI * 2
    const speed = 2.4 + Math.random() * 7.8
    particles.push({
      x,
      y,
      vx: Math.cos(angle) * speed,
      vy: Math.sin(angle) * speed,
      life: 0,
      maxLife: 34 + Math.random() * 26,
      size: 2.8 + Math.random() * 4.5,
      color: colors[i % colors.length]!,
      shape: i % 4 === 0 ? 'confetti' : 'circle',
      rotation: Math.random() * Math.PI,
      spin: (Math.random() - 0.5) * 0.3,
      gravity: 0.12,
    })
  }
  particles.push({
    x,
    y,
    vx: 0,
    vy: 0,
    life: 0,
    maxLife: 26,
    size: 18,
    color: '#f2798f',
    shape: 'ring',
    rotation: 0,
    spin: 0,
    gravity: 0,
  })
  capParticles()
}

const spawnRipple = (x: number, y: number) => {
  particles.push({
    x,
    y,
    vx: 0,
    vy: 0,
    life: 0,
    maxLife: 28,
    size: 10,
    color: isDark() ? '#e86a96' : '#c93b6b',
    shape: 'ring',
    rotation: 0,
    spin: 0,
    gravity: 0,
  })
  capParticles()
}

const handleBurst = (burst: FxBurst) => {
  if (uiStore.effectsLevel === 'minimal') return
  const scale = uiStore.effectsLevel === 'refined' ? 0.55 : 1
  if (burst.type === 'hearts') {
    spawnHearts(burst.x, burst.y, Math.max(4, Math.round((burst.count ?? 14) * scale)))
  } else if (burst.type === 'confetti') {
    spawnConfetti(burst.x, burst.y, Math.max(12, Math.round((burst.count ?? 42) * scale)))
  } else if (burst.type === 'fireworks') {
    spawnFireworks(burst.x, burst.y, Math.max(14, Math.round((burst.count ?? 38) * scale)))
  } else if (burst.type === 'explosion') {
    spawnExplosion(burst.x, burst.y)
  } else if (burst.type === 'ripple') {
    spawnRipple(burst.x, burst.y)
  }
}

const drawHeart = (ctx: CanvasRenderingContext2D, size: number) => {
  const s = size * 0.55
  ctx.beginPath()
  ctx.moveTo(0, s * 0.35)
  ctx.bezierCurveTo(s, -s * 0.45, s * 1.35, s * 0.6, 0, s * 1.35)
  ctx.bezierCurveTo(-s * 1.35, s * 0.6, -s, -s * 0.45, 0, s * 0.35)
  ctx.closePath()
  ctx.fill()
}

const renderBackground = (now: number) => {
  if (!bgCtx) return
  bgCtx.clearRect(0, 0, vw, vh)

  const dense = uiStore.effectsLevel === 'vivid'
  const dark = isDark()
  const pxOffset = pointer.active ? (pointer.x / Math.max(vw, 1) - 0.5) * (dense ? 36 : 14) : 0
  const pyOffset = pointer.active ? (pointer.y / Math.max(vh, 1) - 0.5) * (dense ? 24 : 10) : 0

  // 呼吸极光光斑
  const orbColors = dark
    ? ['rgba(232, 106, 150, 0.14)', 'rgba(138, 124, 245, 0.1)', 'rgba(223, 185, 132, 0.09)']
    : ['rgba(201, 59, 107, 0.08)', 'rgba(186, 122, 196, 0.065)', 'rgba(140, 97, 38, 0.065)']
  const maxDim = Math.max(vw, vh)

  auroraOrbs.forEach((orb, idx) => {
    const cx = orb.bx * vw + Math.sin(now * orb.speed + orb.phase) * 44 + pxOffset * (idx % 2 === 0 ? 1 : -0.7)
    const cy = orb.by * vh + Math.cos(now * orb.speed * 0.9 + orb.phase) * 32 + pyOffset * (idx % 2 === 0 ? 0.8 : -0.6)
    const radius = orb.r * maxDim * (dense ? 1 : 0.82)
    const grad = bgCtx!.createRadialGradient(cx, cy, 0, cx, cy, radius)
    grad.addColorStop(0, orbColors[idx]!)
    grad.addColorStop(1, 'rgba(0, 0, 0, 0)')
    bgCtx!.fillStyle = grad
    bgCtx!.beginPath()
    bgCtx!.arc(cx, cy, radius, 0, Math.PI * 2)
    bgCtx!.fill()
  })

  if (dark) {
    // 闪烁星海 + 指针近邻微弱星轨连线
    for (let i = 0; i < stars.length; i += 1) {
      const s = stars[i]!
      const twinkle = 0.45 + 0.55 * Math.sin(now * s.speed + s.phase)
      const alpha = s.alpha * twinkle * (dense ? 0.9 : 0.65)
      bgCtx.globalAlpha = alpha
      bgCtx.fillStyle = s.tint
      bgCtx.beginPath()
      bgCtx.arc(s.x, s.y, s.r, 0, Math.PI * 2)
      bgCtx.fill()

      if (dense && pointer.active && pointer.fine) {
        const dx = s.x - pointer.x
        const dy = s.y - pointer.y
        const dist = Math.hypot(dx, dy)
        if (dist < 135) {
          bgCtx.globalAlpha = (1 - dist / 135) * 0.24
          bgCtx.strokeStyle = '#f497b8'
          bgCtx.lineWidth = 0.7
          bgCtx.beginPath()
          bgCtx.moveTo(s.x, s.y)
          bgCtx.lineTo(pointer.x, pointer.y)
          bgCtx.stroke()
        }
      }
    }
    bgCtx.globalAlpha = 1
  } else {
    // 浅色 · 漂浮玫瑰花瓣与柔和光斑
    for (let i = 0; i < petals.length; i += 1) {
      const p = petals[i]!
      p.x += p.vx + Math.sin(now * 0.0006 + i) * 0.08
      p.y += p.vy
      p.angle += p.spin

      if (dense && pointer.active && pointer.fine) {
        const dx = p.x - pointer.x
        const dy = p.y - pointer.y
        const dist = Math.hypot(dx, dy)
        if (dist < 110 && dist > 1) {
          const push = (1 - dist / 110) * 0.55
          p.x += (dx / dist) * push
          p.y += (dy / dist) * push
        }
      }

      if (p.y < -30) {
        p.y = vh + 24
        p.x = Math.random() * vw
      }
      if (p.x < -30) p.x = vw + 24
      if (p.x > vw + 30) p.x = -24

      bgCtx.save()
      bgCtx.translate(p.x, p.y)
      bgCtx.rotate(p.angle)
      bgCtx.globalAlpha = p.alpha * (dense ? 1 : 0.7)
      bgCtx.fillStyle = p.tint
      if (p.kind === 'petal') {
        bgCtx.beginPath()
        bgCtx.ellipse(0, 0, p.r, p.r * 0.56, 0, 0, Math.PI * 2)
        bgCtx.fill()
      } else {
        bgCtx.beginPath()
        bgCtx.arc(0, 0, p.r, 0, Math.PI * 2)
        bgCtx.fill()
      }
      bgCtx.restore()
    }
  }
}

const renderParticles = (dt: number) => {
  if (!fxCtx) return
  fxCtx.clearRect(0, 0, vw, vh)
  const step = Math.min(dt / 16.667, 2.5)

  for (let i = particles.length - 1; i >= 0; i -= 1) {
    const p = particles[i]!
    p.life += step
    if (p.life >= p.maxLife) {
      particles.splice(i, 1)
      continue
    }

    const t = p.life / p.maxLife
    const alpha = 1 - t
    p.vy += p.gravity * step
    p.x += p.vx * step
    p.y += p.vy * step
    p.rotation += p.spin * step

    fxCtx.save()
    fxCtx.translate(p.x, p.y)
    fxCtx.rotate(p.rotation)
    fxCtx.globalAlpha = Math.max(alpha, 0)

    if (p.shape === 'heart') {
      fxCtx.fillStyle = p.color
      fxCtx.scale(0.85 + alpha * 0.3, 0.85 + alpha * 0.3)
      drawHeart(fxCtx, p.size)
    } else if (p.shape === 'confetti') {
      fxCtx.fillStyle = p.color
      fxCtx.fillRect(-p.size * 0.6, -p.size * 0.32, p.size * 1.2, p.size * 0.64)
    } else if (p.shape === 'spark') {
      fxCtx.strokeStyle = p.color
      fxCtx.lineWidth = Math.max(1.2, p.size * 0.7)
      fxCtx.lineCap = 'round'
      fxCtx.beginPath()
      fxCtx.moveTo(-p.vx * 1.6, -p.vy * 1.6)
      fxCtx.lineTo(0, 0)
      fxCtx.stroke()
    } else if (p.shape === 'ring') {
      fxCtx.strokeStyle = p.color
      fxCtx.lineWidth = Math.max(0.8, 2.8 * (1 - t))
      fxCtx.beginPath()
      fxCtx.arc(0, 0, p.size + t * 56, 0, Math.PI * 2)
      fxCtx.stroke()
    } else {
      fxCtx.fillStyle = p.color
      fxCtx.beginPath()
      fxCtx.arc(0, 0, p.size * (0.4 + 0.6 * alpha), 0, Math.PI * 2)
      fxCtx.fill()
    }

    fxCtx.restore()
  }
}

const loop = (now: number) => {
  if (stopped || uiStore.effectsLevel === 'minimal' || document.hidden) {
    rafId = 0
    return
  }
  const dt = lastTime ? now - lastTime : 16.67
  lastTime = now
  renderBackground(now)
  renderParticles(dt)
  rafId = requestAnimationFrame(loop)
}

const startLoop = () => {
  if (stopped || uiStore.effectsLevel === 'minimal') {
    clearAll()
    return
  }
  if (!rafId && !document.hidden) {
    lastTime = 0
    rafId = requestAnimationFrame(loop)
  }
}

const stopLoop = () => {
  if (rafId) {
    cancelAnimationFrame(rafId)
    rafId = 0
  }
}

const onPointerMove = (event: PointerEvent) => {
  pointer.fine = event.pointerType !== 'touch'
  pointer.x = event.clientX
  pointer.y = event.clientY
  pointer.active = true

  if (uiStore.effectsLevel !== 'vivid' || !pointer.fine) return
  const now = performance.now()
  if (now - lastTrailAt < 34) return
  lastTrailAt = now

  const colors = palette()
  particles.push({
    x: event.clientX + (Math.random() - 0.5) * 6,
    y: event.clientY + (Math.random() - 0.5) * 6,
    vx: (Math.random() - 0.5) * 0.6,
    vy: -0.35 - Math.random() * 0.5,
    life: 0,
    maxLife: 24 + Math.random() * 14,
    size: 1.8 + Math.random() * 2.2,
    color: colors[Math.floor(Math.random() * colors.length)]!,
    shape: 'circle',
    rotation: 0,
    spin: 0,
    gravity: 0.01,
  })
  capParticles()
}

const onPointerDown = (event: PointerEvent) => {
  if (uiStore.effectsLevel === 'minimal') return
  const target = event.target as HTMLElement | null
  if (target && target.closest('input, textarea, select')) return
  const count = uiStore.effectsLevel === 'vivid' ? 6 : 3
  spawnHearts(event.clientX, event.clientY, count)
}

const onPointerLeave = () => {
  pointer.active = false
}

const onVisibilityChange = () => {
  if (document.hidden) {
    stopLoop()
  } else {
    startLoop()
  }
}

watch(
  () => uiStore.effectsLevel,
  (level) => {
    if (level === 'minimal') {
      stopLoop()
      clearAll()
    } else {
      seedAmbient()
      startLoop()
    }
  },
)

onMounted(() => {
  resize()
  unsubFx = onFx(handleBurst)
  window.addEventListener('resize', resize, { passive: true })
  window.addEventListener('pointermove', onPointerMove, { passive: true })
  window.addEventListener('pointerdown', onPointerDown, { passive: true })
  document.addEventListener('pointerleave', onPointerLeave, { passive: true })
  document.addEventListener('visibilitychange', onVisibilityChange)
  startLoop()
})

onUnmounted(() => {
  stopped = true
  stopLoop()
  unsubFx?.()
  window.removeEventListener('resize', resize)
  window.removeEventListener('pointermove', onPointerMove)
  window.removeEventListener('pointerdown', onPointerDown)
  document.removeEventListener('pointerleave', onPointerLeave)
  document.removeEventListener('visibilitychange', onVisibilityChange)
})
</script>

<template>
  <canvas ref="bgCanvasRef" class="ambient-bg-canvas" aria-hidden="true"></canvas>
  <canvas ref="fxCanvasRef" class="ambient-fx-canvas" aria-hidden="true"></canvas>
</template>

<style scoped>
.ambient-bg-canvas,
.ambient-fx-canvas {
  position: fixed;
  inset: 0;
  width: 100vw;
  height: 100vh;
  pointer-events: none;
}

.ambient-bg-canvas {
  z-index: 0;
}

.ambient-fx-canvas {
  z-index: 9990;
}
</style>
