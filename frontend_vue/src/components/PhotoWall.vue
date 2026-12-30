<script setup lang="ts">
/**
 * 首页 · 全屏 3D 互动爱心照片墙
 * 取回全部照片，按数量自适应生成一颗铺满整屏的大爱心马赛克（每张照片至少出现一次）。
 * v4.0 升级：macOS Dock 波浪悬浮、灵动岛控制台（散开星海 ⇄ 聚拢成心 / 心动脉冲 / 随机抽回忆）、
 * 以及 3D 拍立得翻转故事灯箱（左右切换、键盘/滑动切图、双击冒爱心）。
 */
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { ChevronLeft, ChevronRight, Heart, RotateCw, Shuffle, Sparkles, X } from 'lucide-vue-next'
import dayjs from 'dayjs'
import { getAllPhotosCached } from '@/api/photo'
import { getDiaries } from '@/api/diary'
import { getMediaUrl, getPreviewUrl, getSmallThumbUrl, getTinyThumbUrl, isVideo } from '@/utils/media'
import { centerOf, emitFx } from '@/utils/fxBus'
import { playCelebrate, playFlip, playHeart, playTap } from '@/utils/sound'
import { useUiStore } from '@/stores/ui'
import MediaImage from '@/components/MediaImage.vue'
import type { Photo } from '@/types'

interface HeartMask {
  cols: number
  rows: number
  cells: { col: number; row: number }[]
}
interface MosaicCell {
  col: number
  row: number
  photo: Photo
}

/** 心形隐式曲线 (x²+y²-1)³ - x²y³ ≤ 0 的归一化包围盒 */
const XMIN = -1.25
const XMAX = 1.25
const YMIN = -1.1
const YMAX = 1.3
const HEART_ASPECT = (XMAX - XMIN) / (YMAX - YMIN)

const inHeart = (x: number, y: number) => {
  const a = x * x + y * y - 1
  return a * a * a - x * x * y * y * y <= 0
}

const buildMask = (cols: number, rows: number) => {
  const cells: { col: number; row: number }[] = []
  for (let j = 0; j < rows; j += 1) {
    const y = YMAX - ((j + 0.5) / rows) * (YMAX - YMIN)
    for (let i = 0; i < cols; i += 1) {
      const x = XMIN + ((i + 0.5) / cols) * (XMAX - XMIN)
      if (inHeart(x, y)) cells.push({ col: i, row: j })
    }
  }
  return cells
}

/** 逐步提高分辨率，直到心形格子数 ≥ 照片数，使每张照片都能落位 */
const solveHeart = (n: number): HeartMask => {
  for (let rows = 3; rows <= 80; rows += 1) {
    const cols = Math.max(3, Math.round(HEART_ASPECT * rows))
    const cells = buildMask(cols, rows)
    if (cells.length >= n) return { cols, rows, cells }
  }
  const cols = Math.max(3, Math.round(HEART_ASPECT * 80))
  return { cols, rows: 80, cells: buildMask(cols, 80) }
}

const computeLayout = (cols: number, rows: number, w: number, h: number) => {
  if (w <= 0 || h <= 0 || cols <= 0 || rows <= 0) return { cell: 0, gap: 0 }
  const cell0 = Math.min(w / cols, h / rows)
  const gap = cell0 > 40 ? 4 : cell0 > 24 ? 3 : 2
  const cell = Math.floor(Math.min((w - (cols - 1) * gap) / cols, (h - (rows - 1) * gap) / rows))
  return { cell: Math.max(cell, 6), gap }
}

/** 这些日记关联的照片不上墙（按日记标题精确匹配，可按需扩充） */
const HIDDEN_DIARY_TITLES = [
  '万里挑一',
  '伤心😢',
  '到底怎么了',
  '台球女孩',
  '她不理我了',
  '她怎么这么忙啊',
  '带她去补牙咯',
  '想她啦',
  '想见她',
  '最扣分的事',
  '莫名其妙的心情',
  '要吃的大饼',
  '记录',
]

const uiStore = useUiStore()
const allPhotos = ref<Photo[]>([])
const hiddenPhotoIds = ref<Set<number>>(new Set())
const isLoading = ref(true)
const loadError = ref(false)
const active = ref<Photo | null>(null)
const rootRef = ref<HTMLElement | null>(null)
const gridRef = ref<HTMLElement | null>(null)
const cw = ref(0)
const ch = ref(0)

/** 一次性入场：心形从中心向外绽放 */
const entering = ref(false)
let hasEntered = false
let enterTimer: ReturnType<typeof setTimeout> | null = null

/** 交互状态：星海散开 / 心动脉冲 / 随机抽回忆 / 波浪悬浮 */
const layoutMode = ref<'heart' | 'constellation'>('heart')
const isPulsing = ref(false)
const isRolling = ref(false)
const rouletteIdx = ref(-1)
const hoverPointer = ref<{ x: number; y: number } | null>(null)
const isFlipped = ref(false)
const showLikePop = ref(false)
const likePopKey = ref(0)

let pulseTimer: ReturnType<typeof setTimeout> | null = null
let rouletteTimer: ReturnType<typeof setTimeout> | null = null
let likePopTimer: ReturnType<typeof setTimeout> | null = null
let hoverRaf = 0
let touchStartX = 0

/** 可解码的静态图片（排除视频与无派生图的 HEIC），按时间升序 */
const sortedPhotos = computed(() =>
  allPhotos.value
    .filter((p) => !isVideo(p) && !!getMediaUrl(p, 'thumbnail') && !hiddenPhotoIds.value.has(p.id))
    .sort((a, b) => dayjs(a.created_at).valueOf() - dayjs(b.created_at).valueOf()),
)
const heart = computed<HeartMask>(() => solveHeart(sortedPhotos.value.length))
const layout = computed(() => computeLayout(heart.value.cols, heart.value.rows, cw.value - 48, ch.value - 120))
const gridStyle = computed(() => ({
  gridTemplateColumns: `repeat(${heart.value.cols}, ${layout.value.cell}px)`,
  gridTemplateRows: `repeat(${heart.value.rows}, ${layout.value.cell}px)`,
  gap: `${layout.value.gap}px`,
}))

/** 把照片按时间顺序铺满心形格子（格子多于照片时循环补齐，保证心形完整） */
const mosaic = computed<MosaicCell[]>(() => {
  const list = sortedPhotos.value
  if (!list.length) return []
  const out: MosaicCell[] = []
  heart.value.cells.forEach((c, idx) => {
    const photo = list[idx % list.length]
    if (photo) out.push({ col: c.col, row: c.row, photo })
  })
  return out
})

/** 入场与脉冲延迟：离中心越远越晚绽放 */
const enterDelay = (m: MosaicCell): number => {
  const { cols, rows } = heart.value
  const dx = (m.col - (cols - 1) / 2) / cols
  const dy = (m.row - (rows - 1) / 2) / rows
  return Math.min(900, Math.round(Math.hypot(dx, dy) * 1800))
}

/** 黄金角星海散开偏移（纯确定性计算，限定在安全画布范围内） */
const scatterOffsets = computed(() => {
  const maxX = Math.max(110, Math.min(cw.value * 0.38, 420))
  const maxY = Math.max(90, Math.min(ch.value * 0.32, 260))
  const count = Math.max(mosaic.value.length, 1)
  const golden = 2.399963229728653
  return mosaic.value.map((_, i) => {
    const radius = Math.sqrt((i + 0.5) / count)
    const angle = i * golden
    const tx = Math.cos(angle) * radius * maxX
    const ty = Math.sin(angle) * radius * maxY
    const rot = ((i * 37) % 30) - 15
    return { tx: Math.round(tx), ty: Math.round(ty), rot }
  })
})

watch(
  () => mosaic.value.length > 0,
  (has) => {
    if (has && !hasEntered) {
      hasEntered = true
      entering.value = true
      enterTimer = setTimeout(() => {
        entering.value = false
      }, 1600)
    }
  },
  { immediate: true },
)

const thumbOf = (p: Photo) => getMediaUrl(p, 'thumbnail')
const wallThumbOf = (p: Photo) => getTinyThumbUrl(p) || getSmallThumbUrl(p) || thumbOf(p)
const wallFallbackOf = (p: Photo) => getSmallThumbUrl(p) || thumbOf(p)
const displayOf = (p: Photo) => getMediaUrl(p, 'display')
/** 灯箱舞台最大 580px 宽，用 1600px 预览档（均值约 165KB）即可，不必拉 3840px 的 display 档（均值约 800KB） */
const lightboxOf = (p: Photo) => getPreviewUrl(p) || displayOf(p)
const shootDate = (p: Photo): string => {
  const name = p.original_name || ''
  const m = name.match(/(20\d{2})[-_]?(\d{2})[-_]?(\d{2})/)
  if (m) return `${m[1]}-${m[2]}-${m[3]}`
  const mm = name.match(/mmexport(\d{13})/)
  if (mm) return dayjs(Number(mm[1])).format('YYYY-MM-DD')
  return dayjs(p.created_at).format('YYYY-MM-DD')
}
const uploadDate = (p: Photo): string => dayjs(p.created_at).format('YYYY-MM-DD')
const titleOf = (p: Photo): string => (p.description && p.description.trim()) || '我们的瞬间'

/* ───────────── macOS Dock 波浪悬浮计算（纯数学 O(N)，零回流） ───────────── */
const onGridPointerMove = (event: PointerEvent) => {
  if (
    event.pointerType === 'touch' ||
    layoutMode.value !== 'heart' ||
    uiStore.effectsLevel === 'minimal' ||
    reducedMotion.value
  ) {
    return
  }
  const el = gridRef.value
  if (!el) return
  if (hoverRaf) cancelAnimationFrame(hoverRaf)
  hoverRaf = requestAnimationFrame(() => {
    const rect = el.getBoundingClientRect()
    hoverPointer.value = {
      x: event.clientX - rect.left,
      y: event.clientY - rect.top,
    }
  })
}

const onGridPointerLeave = () => {
  if (hoverRaf) {
    cancelAnimationFrame(hoverRaf)
    hoverRaf = 0
  }
  hoverPointer.value = null
}

const waveFactor = (m: MosaicCell): number => {
  const ptr = hoverPointer.value
  if (!ptr || layoutMode.value !== 'heart') return 0
  const { cell, gap } = layout.value
  const cx = m.col * (cell + gap) + cell / 2
  const cy = m.row * (cell + gap) + cell / 2
  const dist = Math.hypot(ptr.x - cx, ptr.y - cy)
  const radius = Math.max(96, cell * 2.6)
  if (dist >= radius) return 0
  return Math.pow(1 - dist / radius, 1.8)
}

/* ───────────── 灵动岛互动控制：散开星海 / 心动脉冲 / 随机抽回忆 ───────────── */
const toggleConstellation = (event: MouseEvent) => {
  const { x, y } = centerOf(event.currentTarget as Element)
  layoutMode.value = layoutMode.value === 'heart' ? 'constellation' : 'heart'
  hoverPointer.value = null
  playFlip()
  emitFx({ type: 'ripple', x, y })
}

const triggerPulse = (event: MouseEvent) => {
  const { x, y } = centerOf(rootRef.value || (event.currentTarget as Element))
  isPulsing.value = false
  requestAnimationFrame(() => {
    isPulsing.value = true
    if (pulseTimer) clearTimeout(pulseTimer)
    pulseTimer = setTimeout(() => {
      isPulsing.value = false
    }, 1500)
  })
  playHeart()
  emitFx({ type: 'hearts', x, y, count: 20 })
}

const drawRandomMemory = () => {
  if (!mosaic.value.length || isRolling.value) return
  isRolling.value = true
  layoutMode.value = 'heart'
  hoverPointer.value = null

  const totalSteps = 12
  let step = 0
  const tick = () => {
    step += 1
    const picked = Math.floor(Math.random() * mosaic.value.length)
    rouletteIdx.value = picked
    playTap()

    if (step >= totalSteps) {
      isRolling.value = false
      const cell = mosaic.value[picked]
      const { x, y } = centerOf(rootRef.value)
      emitFx({ type: 'fireworks', x, y, count: 42 })
      playCelebrate()
      setTimeout(() => {
        rouletteIdx.value = -1
        if (cell) void open(cell.photo, picked)
      }, 260)
      return
    }
    const delay = 55 + step * step * 3.5
    rouletteTimer = setTimeout(tick, delay)
  }
  tick()
}

/* ───────────── 共享元素过渡 & 3D 拍立得翻转灯箱 ───────────── */
const activeCellIndex = ref(-1)
const reducedMotion = ref(false)
const lightboxAr = ref(0.75)
const lightboxBox = ref({ w: 0, h: 0 })
const lightboxLoaded = ref(false)

const measureLightboxBox = () => {
  const ar = lightboxAr.value || 0.75
  const maxW = Math.min(window.innerWidth * 0.9, 580)
  const maxH = window.innerHeight * 0.66
  let w = maxW
  let h = w / ar
  if (h > maxH) {
    h = maxH
    w = h * ar
  }
  lightboxBox.value = { w: Math.round(w), h: Math.round(h) }
}

const supportsViewTransition = () =>
  typeof document !== 'undefined' &&
  typeof (document as Document & { startViewTransition?: unknown }).startViewTransition === 'function'

const runViewTransition = (update: () => void | Promise<void>, done?: () => void) => {
  const doc = document as Document & {
    startViewTransition?: (cb: () => void | Promise<void>) => { finished: Promise<void> }
  }
  if (reducedMotion.value || !supportsViewTransition() || !doc.startViewTransition) {
    update()
    done?.()
    return
  }
  const transition = doc.startViewTransition(() => update())
  transition.finished.finally(() => done?.())
}

const open = async (p: Photo, index: number) => {
  activeCellIndex.value = index
  isFlipped.value = false
  const cellImg = rootRef.value?.querySelectorAll<HTMLElement>('.pw-cell')[index]?.querySelector('img')
  lightboxAr.value =
    cellImg && cellImg.naturalWidth > 0 && cellImg.naturalHeight > 0
      ? cellImg.naturalWidth / cellImg.naturalHeight
      : 0.75
  measureLightboxBox()
  await nextTick()
  runViewTransition(async () => {
    active.value = p
    await nextTick()
  })
}

const close = () => {
  isFlipped.value = false
  runViewTransition(
    async () => {
      active.value = null
      await nextTick()
    },
    () => {
      activeCellIndex.value = -1
    },
  )
}

const stepPhoto = (delta: number) => {
  const list = sortedPhotos.value
  if (!list.length || !active.value) return
  const cur = list.findIndex((p) => p.id === active.value?.id)
  const nextIdx = ((cur === -1 ? 0 : cur) + delta + list.length) % list.length
  const nextPhoto = list[nextIdx]
  if (!nextPhoto) return
  isFlipped.value = false
  lightboxLoaded.value = false
  active.value = nextPhoto
  playTap()
}

const toggleFlip = () => {
  isFlipped.value = !isFlipped.value
  playFlip()
}

const triggerLike = (event?: MouseEvent) => {
  const pt = event
    ? { x: event.clientX, y: event.clientY }
    : centerOf(document.querySelector('.pw-lb-stage'))
  emitFx({ type: 'hearts', x: pt.x, y: pt.y, count: 18 })
  playHeart()
  likePopKey.value += 1
  showLikePop.value = true
  if (likePopTimer) clearTimeout(likePopTimer)
  likePopTimer = setTimeout(() => {
    showLikePop.value = false
  }, 680)
}

const onKey = (e: KeyboardEvent) => {
  if (e.key === 'Escape') close()
  else if (e.key === 'ArrowLeft') stepPhoto(-1)
  else if (e.key === 'ArrowRight') stepPhoto(1)
  else if (e.key === ' ' || e.key === 'Enter') {
    if (document.activeElement?.tagName !== 'BUTTON') toggleFlip()
  }
}

const onTouchStart = (e: TouchEvent) => {
  touchStartX = e.touches[0]?.clientX ?? 0
}

const onTouchEnd = (e: TouchEvent) => {
  const endX = e.changedTouches[0]?.clientX ?? touchStartX
  const dx = endX - touchStartX
  if (Math.abs(dx) > 48) {
    stepPhoto(dx < 0 ? 1 : -1)
  }
}

const isSharedCell = (i: number) => active.value === null && i === activeCellIndex.value

const cellStyle = (m: MosaicCell, i: number) => {
  const scattered = layoutMode.value === 'constellation'
  const offset = scatterOffsets.value[i] ?? { tx: 0, ty: 0, rot: 0 }
  const wave = waveFactor(m)
  const isRolled = rouletteIdx.value === i
  const delay = enterDelay(m)

  const style: Record<string, string | number | undefined> = {
    gridColumn: m.col + 1,
    gridRow: m.row + 1,
    '--pulse-delay': `${delay}ms`,
    animationDelay: entering.value ? `${delay}ms` : undefined,
    viewTransitionName: isSharedCell(i) ? 'photo-hero' : undefined,
  }

  if (scattered) {
    style.transform = `translate3d(${offset.tx}px, ${offset.ty}px, 0) rotate(${offset.rot}deg) scale(1.08)`
    style.zIndex = 2
  } else if (isRolled) {
    style.transform = 'scale(1.65)'
    style.zIndex = 40
  } else if (wave > 0.01) {
    style.transform = `translate3d(0, ${(-wave * 6).toFixed(1)}px, 0) scale(${(1 + wave * 0.48).toFixed(3)})`
    style.zIndex = Math.round(10 + wave * 25)
  }
  return style
}

/** 预加载相邻照片的灯箱图，左右切换免等待（只保留最近 6 张） */
const preloadCache = new Map<number, HTMLImageElement>()
const preloadPhoto = (p?: Photo) => {
  if (!p || isVideo(p) || preloadCache.has(p.id)) return
  const img = new Image()
  img.src = lightboxOf(p)
  preloadCache.set(p.id, img)
  if (preloadCache.size > 6) {
    const oldest = preloadCache.keys().next().value
    if (oldest !== undefined) preloadCache.delete(oldest)
  }
}
const preloadNeighbors = (p: Photo) => {
  const list = sortedPhotos.value
  const idx = list.findIndex((x) => x.id === p.id)
  if (idx === -1 || list.length < 2) return
  preloadPhoto(list[(idx - 1 + list.length) % list.length])
  preloadPhoto(list[(idx + 1) % list.length])
}

watch(active, (val) => {
  lightboxLoaded.value = false
  if (val) {
    document.addEventListener('keydown', onKey)
    document.body.style.overflow = 'hidden'
    preloadNeighbors(val)
  } else {
    document.removeEventListener('keydown', onKey)
    document.body.style.overflow = ''
  }
})

const activePositionLabel = computed(() => {
  const list = sortedPhotos.value
  if (!active.value || !list.length) return ''
  const idx = list.findIndex((p) => p.id === active.value?.id)
  return idx >= 0 ? `${idx + 1} / ${list.length}` : ''
})

const loadHiddenIds = async () => {
  const ids = new Set<number>()
  try {
    const first = await getDiaries({ limit: 50 })
    const diaries = [...first.diaries]
    const pages = Math.ceil((first.total || diaries.length) / 50)
    if (pages > 1) {
      const rest = await Promise.all(
        Array.from({ length: pages - 1 }, (_, i) => getDiaries({ page_size: 50, page: i + 2 })),
      )
      rest.forEach((r) => diaries.push(...r.diaries))
    }
    const wanted = new Set(HIDDEN_DIARY_TITLES)
    diaries.forEach((d) => {
      if (!wanted.has(d.title)) return
      if (d.cover_media?.id) ids.add(d.cover_media.id)
      d.attached_photos?.forEach((p) => ids.add(p.id))
    })
  } catch (error) {
    console.error('PhotoWall hidden diary load error:', error)
  }
  hiddenPhotoIds.value = ids
}

const signature = (list: Photo[]) => list.map((p) => `${p.id}.${p.updated_at}`).join(',')
const reload = async (silent = false) => {
  if (!silent) isLoading.value = true
  try {
    const [next] = await Promise.all([getAllPhotosCached(), loadHiddenIds()])
    if (signature(next) !== signature(allPhotos.value)) {
      allPhotos.value = next
    }
    loadError.value = false
  } catch (error) {
    console.error('PhotoWall load error:', error)
    if (!silent) loadError.value = true
  } finally {
    if (!silent) isLoading.value = false
  }
}

let ro: ResizeObserver | null = null
let raf = 0
let timer: ReturnType<typeof setInterval> | null = null
const measure = () => {
  const el = rootRef.value
  if (!el) return
  cw.value = el.clientWidth
  ch.value = el.clientHeight
}
const onFocus = () => reload(true)
const onVisibility = () => {
  if (document.visibilityState === 'visible') reload(true)
}

onMounted(() => {
  reducedMotion.value =
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  measure()
  ro = new ResizeObserver(() => {
    cancelAnimationFrame(raf)
    raf = requestAnimationFrame(measure)
  })
  if (rootRef.value) ro.observe(rootRef.value)
  window.addEventListener('focus', onFocus)
  window.addEventListener('resize', measureLightboxBox)
  document.addEventListener('visibilitychange', onVisibility)
  timer = setInterval(() => reload(true), 300000)
  reload(false)
})

onUnmounted(() => {
  ro?.disconnect()
  cancelAnimationFrame(raf)
  cancelAnimationFrame(hoverRaf)
  window.removeEventListener('focus', onFocus)
  window.removeEventListener('resize', measureLightboxBox)
  document.removeEventListener('visibilitychange', onVisibility)
  document.removeEventListener('keydown', onKey)
  document.body.style.overflow = ''
  if (timer) clearInterval(timer)
  if (enterTimer) clearTimeout(enterTimer)
  if (pulseTimer) clearTimeout(pulseTimer)
  if (rouletteTimer) clearTimeout(rouletteTimer)
  if (likePopTimer) clearTimeout(likePopTimer)
})
</script>

<template>
  <section ref="rootRef" class="pw-full">
    <!-- 氛围层：在 vivid 模式呈现星海光环与柔和流星，refined 柔化，minimal 隐藏 -->
    <div class="pw-bg-effects" aria-hidden="true">
      <div class="pw-particles">
        <div
          v-for="i in 36"
          :key="i"
          class="pw-particle"
          :style="{
            '--delay': i * 0.25 + 's',
            '--duration': 12 + (i % 8) * 1.8 + 's',
            '--x': (i * 17) % 100 + '%',
            '--y': (i * 23) % 100 + '%',
          }"
        ></div>
      </div>

      <div class="pw-glow pw-glow-1"></div>
      <div class="pw-glow pw-glow-2"></div>

      <div class="pw-heart-ring"></div>
      <div class="pw-heart-ring pw-heart-ring-2"></div>

      <div class="pw-shooting-stars">
        <div
          v-for="i in 4"
          :key="i"
          class="pw-shooting-star"
          :style="{ '--delay': i * 5.5 + 's', '--start-x': ((i * 21) % 72) + 12 + '%' }"
        ></div>
      </div>
    </div>

    <div v-if="isLoading && !mosaic.length" class="pw-loading">
      <div class="spinner"></div>
      <span>正在收集我们的瞬间…</span>
    </div>

    <div v-else-if="!mosaic.length" class="pw-empty">
      <Heart :size="26" />
      <span>{{ loadError ? '照片加载失败，稍后再试' : '还没有照片，上传后这里会拼成一颗心' }}</span>
    </div>

    <div
      v-else
      ref="gridRef"
      class="pw-grid"
      :class="{ 'is-constellation': layoutMode === 'constellation' }"
      :style="gridStyle"
      role="group"
      aria-label="互动爱心照片墙"
      @pointermove="onGridPointerMove"
      @pointerleave="onGridPointerLeave"
    >
      <button
        v-for="(m, i) in mosaic"
        :key="i"
        type="button"
        class="pw-cell"
        :class="{
          'pw-enter': entering,
          'pw-pulsing': isPulsing,
          'pw-rolled': rouletteIdx === i,
        }"
        :style="cellStyle(m, i)"
        :aria-label="`${titleOf(m.photo)}，${shootDate(m.photo)}`"
        :title="shootDate(m.photo)"
        @click="open(m.photo, i)"
      >
        <MediaImage
          :src="wallThumbOf(m.photo)"
          :fallback-src="wallFallbackOf(m.photo)"
          :alt="titleOf(m.photo)"
        />
      </button>
    </div>

    <!-- 灵动岛浮动控制台 -->
    <div v-if="mosaic.length" class="pw-island fx-glass-pill" role="toolbar" aria-label="照片墙互动控制">
      <button type="button" class="pw-island-btn" @click="toggleConstellation">
        <Sparkles :size="16" />
        <span>{{ layoutMode === 'heart' ? '散开星海' : '聚拢成心' }}</span>
      </button>
      <button type="button" class="pw-island-btn" @click="triggerPulse">
        <Heart :size="16" />
        <span>心动脉冲</span>
      </button>
      <button type="button" class="pw-island-btn primary" :disabled="isRolling" @click="drawRandomMemory">
        <Shuffle :size="16" />
        <span>{{ isRolling ? '抽取中…' : '随机抽回忆' }}</span>
      </button>
    </div>

    <!-- 3D 拍立得翻转故事灯箱 -->
    <Teleport to="body">
      <div
        v-if="active"
        class="pw-lightbox"
        @click.self="close"
        @touchstart.passive="onTouchStart"
        @touchend.passive="onTouchEnd"
      >
        <button type="button" class="pw-lb-close" aria-label="关闭" @click="close">
          <X :size="18" />
        </button>

        <button
          v-if="sortedPhotos.length > 1"
          type="button"
          class="pw-lb-nav prev"
          aria-label="上一张"
          @click="stepPhoto(-1)"
        >
          <ChevronLeft :size="22" />
        </button>

        <button
          v-if="sortedPhotos.length > 1"
          type="button"
          class="pw-lb-nav next"
          aria-label="下一张"
          @click="stepPhoto(1)"
        >
          <ChevronRight :size="22" />
        </button>

        <figure class="pw-lb-card">
          <div
            class="pw-lb-stage"
            :style="{ width: lightboxBox.w + 'px', height: lightboxBox.h + 'px' }"
            @dblclick="triggerLike"
          >
            <div class="pw-lb-flipper" :class="{ flipped: isFlipped }">
              <div class="pw-lb-face pw-lb-front">
                <img class="pw-lb-blur" :src="wallThumbOf(active)" alt="" aria-hidden="true" />
                <img
                  class="pw-lb-full"
                  :class="{ 'is-ready': lightboxLoaded }"
                  :src="lightboxOf(active)"
                  :alt="titleOf(active)"
                  decoding="async"
                  fetchpriority="high"
                  @load="lightboxLoaded = true"
                />
              </div>
              <div class="pw-lb-face pw-lb-back">
                <span class="pw-stamp">LOVEZS MEMORY</span>
                <h3>{{ titleOf(active) }}</h3>
                <div class="pw-back-meta">
                  <span>拍摄日期：{{ shootDate(active) }}</span>
                  <span>上传日期：{{ uploadDate(active) }}</span>
                  <span class="pw-back-file">{{ active.original_name }}</span>
                </div>
                <p class="pw-back-note">每一帧定格的光，都是我们走过的小宇宙。</p>
              </div>
            </div>

            <div v-if="showLikePop" :key="likePopKey" class="pw-like-pop" aria-hidden="true">
              <Heart :size="68" fill="currentColor" />
            </div>
          </div>

          <figcaption>
            <span class="pw-lb-title">{{ titleOf(active) }}</span>
            <span class="pw-lb-meta">
              <span class="pw-lb-date">拍摄于 {{ shootDate(active) }}</span>
              <span v-if="activePositionLabel" class="pw-lb-count">{{ activePositionLabel }}</span>
            </span>
            <div class="pw-lb-actions">
              <button type="button" class="pw-lb-action-btn" @click="toggleFlip">
                <RotateCw :size="15" />
                <span>{{ isFlipped ? '翻回照片' : '翻转看故事' }}</span>
              </button>
              <button type="button" class="pw-lb-action-btn rose" @click="triggerLike">
                <Heart :size="15" fill="currentColor" />
                <span>喜欢</span>
              </button>
            </div>
          </figcaption>
        </figure>
      </div>
    </Teleport>
  </section>
</template>

<style scoped>
.pw-full {
  position: relative;
  left: 50%;
  transform: translateX(-50%);
  width: calc(100vw - var(--sidebar-w, 0px));
  min-height: 100vh;
  margin-top: calc(-1 * clamp(1rem, 2.4vw, 2rem));
  padding-bottom: 5.5rem;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  background:
    radial-gradient(circle at 50% 44%, var(--aurora-1), transparent 56%),
    var(--page);
  border-bottom: 1px solid var(--line-subtle);
}

.pw-bg-effects {
  position: absolute;
  inset: 0;
  pointer-events: none;
  z-index: 0;
  transition: opacity var(--dur-slow) var(--ease-out);
}

:global([data-effects='refined']) .pw-bg-effects {
  opacity: 0.45;
}

:global([data-effects='minimal']) .pw-bg-effects {
  display: none;
}

.pw-particles {
  position: absolute;
  inset: 0;
}

.pw-particle {
  position: absolute;
  width: 3px;
  height: 3px;
  background: var(--gold);
  border-radius: 50%;
  animation: pw-float var(--duration, 18s) var(--delay, 0s) infinite ease-in-out;
  left: var(--x, 50%);
  top: var(--y, 50%);
  opacity: 0;
}

@keyframes pw-float {
  0%, 100% {
    opacity: 0;
    transform: translateY(0) scale(0.8);
  }
  50% {
    opacity: 0.55;
    transform: translateY(-30px) scale(1.25);
  }
}

.pw-glow {
  position: absolute;
  border-radius: 50%;
  filter: blur(95px);
  opacity: 0.55;
  animation: pw-glow-pulse 10s ease-in-out infinite;
}

.pw-glow-1 {
  width: 440px;
  height: 440px;
  background: var(--aurora-1);
  top: 12%;
  left: 10%;
}

.pw-glow-2 {
  width: 400px;
  height: 400px;
  background: var(--aurora-3);
  bottom: 16%;
  right: 10%;
  animation-delay: 4s;
}

@keyframes pw-glow-pulse {
  0%, 100% {
    opacity: 0.36;
    transform: scale(1);
  }
  50% {
    opacity: 0.72;
    transform: scale(1.1);
  }
}

.pw-heart-ring {
  position: absolute;
  top: 48%;
  left: 50%;
  width: min(74vmin, 560px);
  height: min(74vmin, 560px);
  border-radius: 50%;
  border: 1px solid var(--line-strong);
  transform: translate(-50%, -50%);
  opacity: 0.25;
  animation: pw-ring-breath 6s ease-in-out infinite;
}

.pw-heart-ring-2 {
  width: min(92vmin, 720px);
  height: min(92vmin, 720px);
  opacity: 0.14;
  animation-delay: 3s;
}

@keyframes pw-ring-breath {
  0%, 100% {
    transform: translate(-50%, -50%) scale(0.96);
    opacity: 0.16;
  }
  50% {
    transform: translate(-50%, -50%) scale(1.04);
    opacity: 0.36;
  }
}

.pw-shooting-stars {
  position: absolute;
  inset: 0;
  overflow: hidden;
}

:global([data-effects='refined']) .pw-shooting-stars,
:global([data-effects='refined']) .pw-heart-ring {
  display: none;
}

.pw-shooting-star {
  position: absolute;
  top: -10px;
  left: var(--start-x, 30%);
  width: 2px;
  height: 76px;
  background: linear-gradient(180deg, transparent, var(--rose-bright));
  opacity: 0;
  transform: rotate(35deg);
  animation: pw-shoot 14s var(--delay, 0s) infinite ease-in;
}

@keyframes pw-shoot {
  0%, 88% {
    opacity: 0;
    transform: translate3d(0, 0, 0) rotate(35deg);
  }
  91% {
    opacity: 0.72;
  }
  100% {
    opacity: 0;
    transform: translate3d(-240px, 340px, 0) rotate(35deg);
  }
}

.pw-grid {
  position: relative;
  display: grid;
  z-index: 1;
}

.pw-loading,
.pw-empty {
  position: relative;
  z-index: 1;
}

.pw-cell {
  position: relative;
  width: 100%;
  height: 100%;
  padding: 0;
  border: 1px solid var(--line-subtle);
  border-radius: var(--radius-xs);
  overflow: hidden;
  background: var(--surface-container);
  cursor: pointer;
  transition:
    transform 460ms var(--ease-out),
    box-shadow var(--dur-base) var(--ease-out),
    border-color var(--dur-base) var(--ease-out);
  will-change: transform;
}

.pw-grid.is-constellation .pw-cell {
  transition:
    transform 680ms var(--ease-out),
    box-shadow var(--dur-base) var(--ease-out),
    border-color var(--dur-base) var(--ease-out);
  box-shadow: var(--shadow-md);
  border-color: var(--line-strong);
}

.pw-cell :deep(img),
.pw-cell :deep(.media-fallback) {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.pw-cell:hover,
.pw-cell:focus-visible,
.pw-cell.pw-rolled {
  outline: none;
  border-color: var(--rose);
  box-shadow: var(--shadow-glow);
}

.pw-cell.pw-enter {
  animation: pw-bloom 480ms var(--ease-out) both;
}

.pw-cell.pw-pulsing {
  animation: pw-heartbeat 720ms var(--ease-out) both;
  animation-delay: calc(var(--pulse-delay, 0ms) * 0.6);
}

@keyframes pw-bloom {
  from {
    opacity: 0;
    transform: scale(0.55);
  }
  to {
    opacity: 1;
    transform: scale(1);
  }
}

@keyframes pw-heartbeat {
  0%, 100% {
    filter: brightness(1);
    box-shadow: none;
  }
  45% {
    filter: brightness(1.22);
    box-shadow: 0 0 18px var(--rose-soft);
    border-color: var(--rose);
  }
}

/* 灵动岛浮动控制台 */
.pw-island {
  position: absolute;
  bottom: max(var(--space-5), var(--safe-bottom));
  left: 50%;
  z-index: 12;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: calc(100% - 24px);
  padding: 6px;
  transform: translateX(-50%);
  overflow-x: auto;
  scrollbar-width: none;
}

.pw-island::-webkit-scrollbar {
  display: none;
}

.pw-island-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-height: var(--touch-min);
  padding: 0 var(--space-4);
  border: 0;
  border-radius: var(--radius-pill);
  color: var(--ink);
  background: transparent;
  font-size: var(--text-xs);
  font-weight: 600;
  white-space: nowrap;
  transition: background-color var(--dur-fast) var(--ease-out), transform var(--dur-fast) var(--ease-out), color var(--dur-fast) var(--ease-out);
}

.pw-island-btn:hover:not(:disabled) {
  background: var(--surface-container);
}

.pw-island-btn:active:not(:disabled) {
  transform: scale(0.95);
}

.pw-island-btn.primary {
  color: var(--on-accent);
  background: var(--rose);
  box-shadow: var(--shadow-glow);
}

.pw-island-btn.primary:hover:not(:disabled) {
  background: var(--rose-bright);
}

.pw-island-btn:disabled {
  opacity: 0.65;
  cursor: wait;
}

.pw-loading {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--space-4);
  color: var(--ink-soft);
  font-size: var(--text-sm);
}

.pw-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--space-3);
  color: var(--ink-muted);
  font-size: var(--text-sm);
  text-align: center;
  padding: 0 var(--space-6);
}

.pw-empty svg {
  color: var(--rose);
}

/* 3D 拍立得翻转故事灯箱 */
.pw-lightbox {
  position: fixed;
  inset: 0;
  z-index: 1000;
  display: flex;
  align-items: center;
  justify-content: center;
  padding:
    max(var(--space-6), var(--safe-top))
    max(var(--space-6), var(--safe-right))
    max(var(--space-6), var(--safe-bottom))
    max(var(--space-6), var(--safe-left));
  background: var(--lightbox-bg);
  backdrop-filter: blur(18px);
}

.pw-lb-card {
  margin: 0;
  max-width: min(92vw, 640px);
  text-align: center;
}

.pw-lb-stage {
  position: relative;
  margin: 0 auto;
  max-width: 100%;
  max-height: 66vh;
  perspective: 1200px;
  cursor: pointer;
}

.pw-lb-flipper {
  position: relative;
  width: 100%;
  height: 100%;
  transform-style: preserve-3d;
  transition: transform 620ms var(--ease-out);
  view-transition-name: photo-hero;
}

.pw-lb-flipper.flipped {
  transform: rotateY(180deg);
}

.pw-lb-face {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--radius-lg);
  overflow: hidden;
  border: 1px solid rgba(255, 255, 255, 0.18);
  box-shadow: var(--shadow-lg);
  backface-visibility: hidden;
  -webkit-backface-visibility: hidden;
}

.pw-lb-front {
  background: rgba(255, 255, 255, 0.06);
}

.pw-lb-back {
  flex-direction: column;
  gap: var(--space-3);
  padding: var(--space-8) var(--space-6);
  background: linear-gradient(155deg, rgba(32, 26, 36, 0.96), rgba(18, 16, 22, 0.98));
  color: #ffffff;
  transform: rotateY(180deg);
}

.pw-stamp {
  padding: 4px 12px;
  border-radius: var(--radius-pill);
  border: 1px solid rgba(223, 185, 132, 0.48);
  color: #dfb984;
  font-size: var(--text-xs);
  letter-spacing: 0.16em;
}

.pw-lb-back h3 {
  margin: 0;
  font-family: var(--font-serif);
  font-size: var(--text-2xl);
  color: #ffffff;
}

.pw-back-meta {
  display: grid;
  gap: 6px;
  font-size: var(--text-xs);
  color: rgba(255, 255, 255, 0.78);
}

.pw-back-file {
  word-break: break-all;
  color: rgba(255, 255, 255, 0.56);
}

.pw-back-note {
  margin: var(--space-2) 0 0;
  font-size: var(--text-sm);
  color: #f497b8;
}

.pw-lb-front img {
  display: block;
  max-width: 100%;
  max-height: 66vh;
  border-radius: var(--radius-lg);
  object-fit: contain;
}

.pw-lb-blur {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  filter: blur(14px) saturate(1.1);
  transform: scale(1.08);
  opacity: 0.85;
}

.pw-lb-full {
  position: relative;
  z-index: 1;
  opacity: 0;
  transition: opacity 420ms var(--ease-out);
}

.pw-lb-full.is-ready {
  opacity: 1;
}

.pw-like-pop {
  position: absolute;
  inset: 0;
  z-index: 10;
  display: grid;
  place-items: center;
  color: #f497b8;
  pointer-events: none;
  animation: pw-like-pop-kf 680ms var(--ease-out) both;
}

@keyframes pw-like-pop-kf {
  0% {
    opacity: 0;
    transform: scale(0.4);
  }
  35% {
    opacity: 1;
    transform: scale(1.15);
  }
  100% {
    opacity: 0;
    transform: scale(1.45) translateY(-18px);
  }
}

.pw-lb-title {
  display: block;
  margin-top: var(--space-4);
  font-family: var(--font-serif);
  font-size: var(--text-lg);
  color: #ffffff;
}

.pw-lb-meta {
  display: flex;
  justify-content: center;
  flex-wrap: wrap;
  gap: var(--space-1) var(--space-4);
  margin-top: var(--space-1);
}

.pw-lb-date {
  font-size: var(--text-xs);
  color: #dfb984;
}

.pw-lb-count {
  font-size: var(--text-xs);
  color: rgba(255, 255, 255, 0.65);
}

.pw-lb-actions {
  display: flex;
  justify-content: center;
  gap: var(--space-2);
  margin-top: var(--space-3);
}

.pw-lb-action-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-height: var(--touch-min);
  padding: 0 var(--space-4);
  border-radius: var(--radius-pill);
  border: 1px solid rgba(255, 255, 255, 0.24);
  background: rgba(255, 255, 255, 0.12);
  color: #ffffff;
  font-size: var(--text-xs);
  font-weight: 600;
  transition: background-color var(--dur-fast) var(--ease-out), border-color var(--dur-fast) var(--ease-out);
}

.pw-lb-action-btn:hover {
  background: rgba(255, 255, 255, 0.22);
  border-color: rgba(255, 255, 255, 0.42);
}

.pw-lb-action-btn.rose {
  border-color: rgba(244, 151, 184, 0.45);
  color: #ffd6e4;
}

.pw-lb-close,
.pw-lb-nav {
  position: absolute;
  width: var(--touch-min);
  height: var(--touch-min);
  display: grid;
  place-items: center;
  border-radius: var(--radius-pill);
  border: 1px solid rgba(255, 255, 255, 0.22);
  background: rgba(255, 255, 255, 0.12);
  color: #ffffff;
  transition: background-color var(--dur-base) var(--ease-out), border-color var(--dur-base) var(--ease-out);
}

.pw-lb-close {
  top: max(var(--space-4), var(--safe-top));
  right: max(var(--space-4), var(--safe-right));
}

.pw-lb-nav {
  top: 50%;
  transform: translateY(-50%);
}

.pw-lb-nav.prev {
  left: max(var(--space-4), var(--safe-left));
}

.pw-lb-nav.next {
  right: max(var(--space-4), var(--safe-right));
}

.pw-lb-close:hover,
.pw-lb-nav:hover {
  background: rgba(255, 255, 255, 0.22);
  border-color: rgba(255, 255, 255, 0.42);
}

@media (prefers-reduced-motion: reduce) {
  .pw-cell.pw-enter,
  .pw-cell.pw-pulsing,
  .pw-particle,
  .pw-glow,
  .pw-heart-ring,
  .pw-shooting-star {
    animation: none !important;
  }
}

@media (max-width: 767px) {
  .pw-full {
    min-height: calc(100vh - var(--topbar-h));
    margin-top: calc(-1 * var(--space-4));
  }

  .pw-island-btn {
    padding: 0 var(--space-3);
  }
}
</style>