/**
 * Pinia 状态管理 - UI Store
 * v4.0: 默认深邃星海深色主题 + 圆形水波扩散主题切换 + 三档特效强度 + 可选合成音效
 */

import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { playTap, playThemeSwitch, setSoundEnabled } from '@/utils/sound'

export type ThemeMode = 'light' | 'dark' | 'system'
export type ResolvedTheme = 'light' | 'dark'
export type EffectsLevel = 'vivid' | 'refined' | 'minimal'

const THEME_STORAGE_KEY = 'lovezs_theme'
const EFFECTS_STORAGE_KEY = 'lovezs_effects'
const LIGHT_THEME_COLOR = '#fbf9f6'
const DARK_THEME_COLOR = '#0b0b0e'

const EFFECTS_CYCLE: EffectsLevel[] = ['vivid', 'refined', 'minimal']

const readInitialThemeMode = (): ThemeMode => {
  if (typeof window === 'undefined') return 'dark'
  try {
    const queryTheme = new URLSearchParams(window.location.search).get('theme')
    if (queryTheme === 'light' || queryTheme === 'dark') {
      return queryTheme
    }
    const saved = localStorage.getItem(THEME_STORAGE_KEY)
    if (saved === 'light' || saved === 'dark' || saved === 'system') {
      return saved
    }
  } catch {
    // 忽略隐私模式等存储读取异常
  }
  return 'dark'
}

const readPrefersReducedMotion = (): boolean => {
  if (typeof window === 'undefined' || !window.matchMedia) return false
  return window.matchMedia('(prefers-reduced-motion: reduce)').matches
}

const readInitialEffectsLevel = (): EffectsLevel => {
  if (typeof window === 'undefined') return 'vivid'
  try {
    const saved = localStorage.getItem(EFFECTS_STORAGE_KEY)
    if (saved === 'vivid' || saved === 'refined' || saved === 'minimal') {
      return saved
    }
  } catch {
    // 忽略存储读取异常
  }
  return readPrefersReducedMotion() ? 'minimal' : 'vivid'
}

const readInitialSoundEnabled = (): boolean => false

const readSystemPrefersDark = (): boolean => {
  if (typeof window === 'undefined' || !window.matchMedia) return true
  return window.matchMedia('(prefers-color-scheme: dark)').matches
}

interface ViewTransitionLike {
  ready: Promise<void>
  finished: Promise<void>
}

export const useUiStore = defineStore('ui', () => {
  // 侧边栏状态（移动端）
  const isSidebarOpen = ref(false)

  // 加载状态
  const globalLoading = ref(false)

  // 主题模式（默认深色 · 深邃星海液态玻璃）
  const themeMode = ref<ThemeMode>(readInitialThemeMode())
  const systemPrefersDark = ref<boolean>(readSystemPrefersDark())
  const effectsLevel = ref<EffectsLevel>(readInitialEffectsLevel())
  const soundEnabled = ref<boolean>(readInitialSoundEnabled())

  let themeMediaQuery: MediaQueryList | null = null
  let themeListenerBound = false
  let toastTimer: ReturnType<typeof setTimeout> | null = null

  const resolvedTheme = computed<ResolvedTheme>(() => {
    if (themeMode.value === 'system') {
      return systemPrefersDark.value ? 'dark' : 'light'
    }
    return themeMode.value
  })

  const applyThemeToDocument = () => {
    if (typeof document === 'undefined') return
    const next = resolvedTheme.value
    document.documentElement.dataset.theme = next
    const meta = document.querySelector('meta[name="theme-color"]')
    if (meta) {
      meta.setAttribute('content', next === 'dark' ? DARK_THEME_COLOR : LIGHT_THEME_COLOR)
    }
  }

  const applyEffectsToDocument = () => {
    if (typeof document === 'undefined') return
    document.documentElement.dataset.effects = effectsLevel.value
  }

  const handleSystemThemeChange = (event: MediaQueryListEvent) => {
    systemPrefersDark.value = event.matches
    if (themeMode.value === 'system') {
      applyThemeToDocument()
    }
  }

  const initTheme = () => {
    themeMode.value = readInitialThemeMode()
    systemPrefersDark.value = readSystemPrefersDark()
    effectsLevel.value = readInitialEffectsLevel()
    soundEnabled.value = false
    setSoundEnabled(false)
    applyThemeToDocument()
    applyEffectsToDocument()
    if (typeof window !== 'undefined' && window.matchMedia && !themeListenerBound) {
      themeMediaQuery = window.matchMedia('(prefers-color-scheme: dark)')
      themeMediaQuery.addEventListener('change', handleSystemThemeChange)
      themeListenerBound = true
    }
  }

  const setThemeMode = (mode: ThemeMode, event?: MouseEvent) => {
    const prevResolved = resolvedTheme.value
    themeMode.value = mode
    try {
      localStorage.setItem(THEME_STORAGE_KEY, mode)
    } catch {
      // 忽略存储写入异常
    }
    const nextResolved = resolvedTheme.value
    if (nextResolved !== prevResolved) {
      playThemeSwitch(nextResolved === 'dark')
    }

    const doc =
      typeof document !== 'undefined'
        ? (document as Document & {
            startViewTransition?: (cb: () => void) => ViewTransitionLike
          })
        : null

    const canRipple =
      !!doc &&
      typeof doc.startViewTransition === 'function' &&
      nextResolved !== prevResolved &&
      effectsLevel.value !== 'minimal' &&
      !readPrefersReducedMotion()

    if (!canRipple || !doc || !doc.startViewTransition) {
      applyThemeToDocument()
      return
    }

    const x = event?.clientX ?? window.innerWidth - 40
    const y = event?.clientY ?? 40
    const endRadius = Math.hypot(
      Math.max(x, window.innerWidth - x),
      Math.max(y, window.innerHeight - y),
    )

    doc.documentElement.classList.add('theme-transitioning')
    const transition = doc.startViewTransition(() => {
      applyThemeToDocument()
    })

    transition.ready
      .then(() => {
        doc.documentElement.animate(
          {
            clipPath: [
              `circle(0px at ${x}px ${y}px)`,
              `circle(${endRadius}px at ${x}px ${y}px)`,
            ],
          },
          {
            duration: 520,
            easing: 'cubic-bezier(0.22, 1, 0.36, 1)',
            pseudoElement: '::view-transition-new(root)',
          },
        )
      })
      .catch(() => {
        // 忽略中断或不支持的伪元素动画
      })

    transition.finished.finally(() => {
      doc.documentElement.classList.remove('theme-transitioning')
    })
  }

  const toggleTheme = (event?: MouseEvent) => {
    const next: ResolvedTheme = resolvedTheme.value === 'dark' ? 'light' : 'dark'
    setThemeMode(next, event)
  }

  const setEffectsLevel = (level: EffectsLevel) => {
    effectsLevel.value = level
    try {
      localStorage.setItem(EFFECTS_STORAGE_KEY, level)
    } catch {
      // 忽略存储写入异常
    }
    applyEffectsToDocument()
    playTap()
  }

  const cycleEffectsLevel = () => {
    const idx = EFFECTS_CYCLE.indexOf(effectsLevel.value)
    const next = EFFECTS_CYCLE[(idx + 1) % EFFECTS_CYCLE.length] ?? 'vivid'
    setEffectsLevel(next)
    return next
  }

  const setSound = (_next: boolean) => {
    soundEnabled.value = false
    setSoundEnabled(false)
  }

  const toggleSound = () => {
    setSound(false)
  }

  // Toast 通知
  const toast = ref({
    show: false,
    message: '',
    type: 'info' as 'success' | 'error' | 'info' | 'warning',
  })

  const toggleSidebar = () => {
    isSidebarOpen.value = !isSidebarOpen.value
  }

  const closeSidebar = () => {
    isSidebarOpen.value = false
  }

  const showToast = (message: string, type: 'success' | 'error' | 'info' | 'warning' = 'info') => {
    if (toastTimer) {
      clearTimeout(toastTimer)
      toastTimer = null
    }
    toast.value = {
      show: true,
      message,
      type,
    }

    toastTimer = setTimeout(() => {
      toast.value.show = false
      toastTimer = null
    }, 3000)
  }

  const hideToast = () => {
    if (toastTimer) {
      clearTimeout(toastTimer)
      toastTimer = null
    }
    toast.value.show = false
  }

  const setGlobalLoading = (loading: boolean) => {
    globalLoading.value = loading
  }

  return {
    isSidebarOpen,
    globalLoading,
    themeMode,
    resolvedTheme,
    effectsLevel,
    soundEnabled,
    toast,

    initTheme,
    setThemeMode,
    toggleTheme,
    setEffectsLevel,
    cycleEffectsLevel,
    setSound,
    toggleSound,
    toggleSidebar,
    closeSidebar,
    showToast,
    hideToast,
    setGlobalLoading,
  }
})
