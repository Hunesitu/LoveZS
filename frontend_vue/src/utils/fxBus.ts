/**
 * 轻量全局特效事件总线
 * 由业务组件发射粒子/礼花/爆破/波纹请求，AmbientCanvas 统一在顶层渲染。
 */

export type FxBurst =
  | { type: 'hearts'; x: number; y: number; count?: number }
  | { type: 'confetti'; x: number; y: number; count?: number }
  | { type: 'fireworks'; x: number; y: number; count?: number }
  | { type: 'explosion'; x: number; y: number }
  | { type: 'ripple'; x: number; y: number }

type FxHandler = (burst: FxBurst) => void

const listeners = new Set<FxHandler>()

export const emitFx = (burst: FxBurst) => {
  listeners.forEach((handler) => {
    handler(burst)
  })
}

export const onFx = (handler: FxHandler): (() => void) => {
  listeners.add(handler)
  return () => {
    listeners.delete(handler)
  }
}

/** 从 DOM 元素中心发射特效坐标 */
export const centerOf = (el: Element | null | undefined): { x: number; y: number } => {
  if (!el) {
    return {
      x: typeof window !== 'undefined' ? window.innerWidth / 2 : 0,
      y: typeof window !== 'undefined' ? window.innerHeight / 2 : 0,
    }
  }
  const rect = el.getBoundingClientRect()
  return { x: rect.left + rect.width / 2, y: rect.top + rect.height / 2 }
}
