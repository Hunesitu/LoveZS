/**
 * 3D 磁吸液态玻璃倾斜与高光指令 v-tilt
 * 在精细指针设备且非极简特效模式下，为卡片提供克制的透视倾斜与跟随高光。
 */
import type { Directive } from 'vue'

interface TiltState {
  onMove: (event: PointerEvent) => void
  onLeave: () => void
  raf: number
}

const tiltStates = new WeakMap<HTMLElement, TiltState>()

const isTiltDisabled = (): boolean => {
  if (typeof document === 'undefined' || typeof window === 'undefined') return true
  if (document.documentElement.dataset.effects === 'minimal') return true
  return (
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  )
}

export const tiltDirective: Directive<HTMLElement, number | undefined> = {
  mounted(el, binding) {
    el.classList.add('fx-tilt')
    const maxDeg = typeof binding.value === 'number' ? binding.value : 5

    const state: TiltState = {
      raf: 0,
      onMove(event: PointerEvent) {
        if (event.pointerType === 'touch' || isTiltDisabled()) return
        if (state.raf) cancelAnimationFrame(state.raf)
        state.raf = requestAnimationFrame(() => {
          const rect = el.getBoundingClientRect()
          if (rect.width <= 0 || rect.height <= 0) return
          const px = Math.min(Math.max((event.clientX - rect.left) / rect.width, 0), 1)
          const py = Math.min(Math.max((event.clientY - rect.top) / rect.height, 0), 1)
          const ry = (px - 0.5) * 2 * maxDeg
          const rx = (0.5 - py) * 2 * maxDeg
          el.classList.add('is-tilting')
          el.style.setProperty('--mx', `${(px * rect.width).toFixed(1)}px`)
          el.style.setProperty('--my', `${(py * rect.height).toFixed(1)}px`)
          el.style.setProperty('--rx', `${rx.toFixed(2)}deg`)
          el.style.setProperty('--ry', `${ry.toFixed(2)}deg`)
        })
      },
      onLeave() {
        if (state.raf) {
          cancelAnimationFrame(state.raf)
          state.raf = 0
        }
        el.classList.remove('is-tilting')
        el.style.setProperty('--rx', '0deg')
        el.style.setProperty('--ry', '0deg')
      },
    }

    el.addEventListener('pointermove', state.onMove, { passive: true })
    el.addEventListener('pointerleave', state.onLeave, { passive: true })
    tiltStates.set(el, state)
  },
  unmounted(el) {
    const state = tiltStates.get(el)
    if (!state) return
    if (state.raf) cancelAnimationFrame(state.raf)
    el.removeEventListener('pointermove', state.onMove)
    el.removeEventListener('pointerleave', state.onLeave)
    tiltStates.delete(el)
  },
}
