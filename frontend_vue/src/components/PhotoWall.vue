<script setup lang="ts">
/**
 * 首页 · 全屏爱心照片墙
 * 取回全部照片，按数量自适应生成一颗铺满整屏的大爱心马赛克（每张照片至少出现一次）。
 * 窗口重新获得焦点 / 页面可见 / 定时静默刷新，上传新照片后自动出现。
 * 设计令牌沿用 src/style.css 的暗夜玫瑰金体系；点击任意照片放大查看故事。
 */
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { Heart, X } from 'lucide-vue-next'
import dayjs from 'dayjs'
import { getAllPhotosCached } from '@/api/photo'
import { getDiaries } from '@/api/diary'
import { getMediaUrl, getSmallThumbUrl, isVideo } from '@/utils/media'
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
  '记录'
]

const allPhotos = ref<Photo[]>([])
const hiddenPhotoIds = ref<Set<number>>(new Set())
const isLoading = ref(true)
const loadError = ref(false)
const active = ref<Photo | null>(null)
const rootRef = ref<HTMLElement | null>(null)
const cw = ref(0)
const ch = ref(0)

/** 一次性入场：心形从中心向外绽放，播完即收，不做常驻动效 */
const entering = ref(false)
let hasEntered = false
let enterTimer: ReturnType<typeof setTimeout> | null = null

/** 可解码的静态图片（排除视频与无派生图的 HEIC），按时间升序 */
const sortedPhotos = computed(() =>
  allPhotos.value
    .filter((p) => !isVideo(p) && !!getMediaUrl(p, 'thumbnail') && !hiddenPhotoIds.value.has(p.id))
    .sort((a, b) => dayjs(a.created_at).valueOf() - dayjs(b.created_at).valueOf()),
)
const heart = computed<HeartMask>(() => solveHeart(sortedPhotos.value.length))
const layout = computed(() => computeLayout(heart.value.cols, heart.value.rows, cw.value - 48, ch.value - 48))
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

/** 入场延迟：离中心越远越晚亮起，整颗心在 ~1.4s 内绽放完成 */
const enterDelay = (m: MosaicCell): number => {
  const { cols, rows } = heart.value
  const dx = (m.col - (cols - 1) / 2) / cols
  const dy = (m.row - (rows - 1) / 2) / rows
  return Math.min(900, Math.round(Math.hypot(dx, dy) * 1800))
}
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

/**
 * 照片墙专用小尺寸缩略图（200px 宽，约 3–10KB/张）。
 * 爱心格子实际只有约 48–96px，标准 thumbnail（720–960px、均值 ~78KB）太大：
 * 全墙 148 格原本要下 11MB。小图缺失（如未来新上传的照片）时回退标准 thumbnail。
 */
const wallThumbOf = (p: Photo) => getSmallThumbUrl(p) || thumbOf(p)

const displayOf = (p: Photo) => getMediaUrl(p, 'display')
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

const onKey = (e: KeyboardEvent) => {
  if (e.key === 'Escape') close()
}

/* ───────────── 共享元素过渡：点格子 → 大图从格子位置「飞」出来 ─────────────
 * View Transitions API：给被点的格子与大图里同一张图同一个 view-transition-name，
 * 浏览器会自动做位置/尺寸 morph。不支持时退化为直接切换，功能不受影响。
 * 注意：transition name 必须全局唯一，所以同一时刻只给「当前被点的格子 + 大图」命名。 */
const activeCellIndex = ref(-1)
const reducedMotion = ref(false)
/** 灯箱盒子的宽高比（宽/高），打开时取自格子里的缩略图 */
const lightboxAr = ref(0.75)
/** 灯箱盒子的最终尺寸：打开瞬间就按宽高比算好，高清图没到之前也不会塌陷 */
const lightboxBox = ref({ w: 0, h: 0 })

const measureLightboxBox = () => {
  const ar = lightboxAr.value || 0.75
  const maxW = Math.min(window.innerWidth * 0.92, 600)
  const maxH = window.innerHeight * 0.7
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
  const doc = document as Document & { startViewTransition?: (cb: () => void | Promise<void>) => { finished: Promise<void> } }
  if (reducedMotion.value || !supportsViewTransition() || !doc.startViewTransition) {
    update()
    done?.()
    return
  }
  const transition = doc.startViewTransition(() => update())
  transition.finished.finally(() => done?.())
}

const open = async (p: Photo, index: number) => {
  // 先把共享元素名写到被点的格子上并等 DOM 更新完成，再启动视图过渡，
  // 这样浏览器截取的「旧快照」里格子已经带有 view-transition-name，才能 morph。
  activeCellIndex.value = index
  // 用格子里已经加载好的缩略图拿到宽高比，灯箱盒子在打开瞬间就有正确尺寸
  // （高清图还在路上时也不会塌成一条线，模糊小图能按正确比例铺满）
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
  runViewTransition(async () => {
    active.value = null
    await nextTick()
  }, () => {
    activeCellIndex.value = -1
  })
}
/**
 * 共享元素名 photo-hero 必须全局唯一：同一时刻只给「被点的格子」或「灯箱大图」其中一个。
 * 灯箱关闭（active 为空）时名字在格子上；灯箱打开时名字在灯箱大图上。
 */
const isSharedCell = (i: number) => active.value === null && i === activeCellIndex.value
const cellStyle = (m: MosaicCell, i: number) => ({
  gridColumn: m.col + 1,
  gridRow: m.row + 1,
  animationDelay: entering.value ? enterDelay(m) + 'ms' : undefined,
  'view-transition-name': isSharedCell(i) ? 'photo-hero' : undefined,
})
/** 灯箱大图先用已缓存的小图即时显示，同时后台加载高清 display 图，加载完再淡入替换 */
const lightboxLoaded = ref(false)
watch(active, (val) => {
  lightboxLoaded.value = false
  if (val) {
    document.addEventListener('keydown', onKey)
    document.body.style.overflow = 'hidden'
  } else {
    document.removeEventListener('keydown', onKey)
    document.body.style.overflow = ''
  }
})

/**
 * 收集隐藏日记关联的照片 id（含封面），用于从墙上排除。
 * 原来对 13 个标题逐个 search 串行请求，把照片墙首屏拖到 1.9–4.1s；
 * 现在复用首页 Dashboard 同一份日记列表缓存（limit=50 即 page_size=50），本地按标题过滤，
 * 通常零额外请求；若日记超过一页再并行补拉剩余页。
 */
const loadHiddenIds = async () => {
  const ids = new Set<number>()
  try {
    const first = await getDiaries({ limit: 50 })
    const diaries = [...first.diaries]
    const pages = Math.ceil((first.total || diaries.length) / 50)
    if (pages > 1) {
      const rest = await Promise.all(
        Array.from({ length: pages - 1 }, (_, i) =>
          getDiaries({ page_size: 50, page: i + 2 }),
        ),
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
    // 内容未变则不重排，避免缓存命中时的无谓刷新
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
    typeof window.matchMedia === 'function' && window.matchMedia('(prefers-reduced-motion: reduce)').matches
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
  window.removeEventListener('focus', onFocus)
  window.removeEventListener('resize', measureLightboxBox)
  document.removeEventListener('visibilitychange', onVisibility)
  document.removeEventListener('keydown', onKey)
  document.body.style.overflow = ''
  if (timer) clearInterval(timer)
  if (enterTimer) clearTimeout(enterTimer)
})
</script>

<template>
  <section ref="rootRef" class="pw-full">
    <!-- 背景装饰层 -->
    <div class="pw-bg-effects" aria-hidden="true">
      <!-- 飘动的光点（增加到60个，覆盖更大范围） -->
      <div class="pw-particles">
        <div v-for="i in 60" :key="i" class="pw-particle" :style="{ '--delay': i * 0.2 + 's', '--duration': (12 + i * 1.5) + 's', '--x': (i * 7) % 100 + '%', '--y': (i * 11) % 100 + '%' }"></div>
      </div>

      <!-- 渐变光晕（增加到8个，覆盖左右两侧） -->
      <div class="pw-glow pw-glow-1"></div>
      <div class="pw-glow pw-glow-2"></div>
      <div class="pw-glow pw-glow-3"></div>
      <div class="pw-glow pw-glow-4"></div>
      <div class="pw-glow pw-glow-5"></div>
      <div class="pw-glow pw-glow-6"></div>
      <div class="pw-glow pw-glow-7"></div>
      <div class="pw-glow pw-glow-8"></div>

      <!-- 心形光圈 -->
      <div class="pw-heart-ring"></div>
      <div class="pw-heart-ring pw-heart-ring-2"></div>

      <!-- 流星效果（增加到6条） -->
      <div class="pw-shooting-stars">
        <div v-for="i in 6" :key="i" class="pw-shooting-star" :style="{ '--delay': i * 5 + 's', '--start-x': (i * 15) % 80 + 10 + '%' }"></div>
      </div>

      <!-- 装饰性几何图案 -->
      <div class="pw-decorations">
        <div v-for="i in 12" :key="i" class="pw-deco" :style="{ '--delay': i * 1.5 + 's', '--x': (i * 8.33) % 100 + '%', '--y': (i * 7) % 100 + '%' }"></div>
      </div>

      <!-- 光束效果 -->
      <div class="pw-light-rays">
        <div v-for="i in 8" :key="i" class="pw-ray" :style="{ '--angle': i * 45 + 'deg', '--delay': i * 2 + 's' }"></div>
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

    <div v-else class="pw-grid" :style="gridStyle" role="group" aria-label="爱心照片墙">
      <button
        v-for="(m, i) in mosaic"
        :key="i"
        type="button"
        class="pw-cell"
        :class="{ 'pw-enter': entering }"
        :style="cellStyle(m, i)"
        :aria-label="`${titleOf(m.photo)}，${shootDate(m.photo)}`"
        :title="shootDate(m.photo)"
        @click="open(m.photo, i)"
      >
        <MediaImage
          :src="wallThumbOf(m.photo)"
          :fallback-src="thumbOf(m.photo)"
          :alt="titleOf(m.photo)"
        />
      </button>
    </div>

    <Teleport to="body">
      <div v-if="active" class="pw-lightbox" @click.self="close">
        <button type="button" class="pw-lb-close" aria-label="关闭" @click="close">
          <X :size="18" />
        </button>
        <figure class="pw-lb-card">
          <div class="pw-lb-img" :style="{ width: lightboxBox.w + 'px', height: lightboxBox.h + 'px' }">
            <!-- 先用已缓存的小图即时顶上，高清 display 图加载完再淡入 -->
            <img
              class="pw-lb-blur"
              :src="wallThumbOf(active)"
              alt=""
              aria-hidden="true"
            />
            <img
              class="pw-lb-full"
              :class="{ 'is-ready': lightboxLoaded }"
              :src="displayOf(active)"
              :alt="titleOf(active)"
              decoding="async"
              fetchpriority="high"
              @load="lightboxLoaded = true"
            />
          </div>
          <figcaption>
            <span class="pw-lb-title">{{ titleOf(active) }}</span>
            <span class="pw-lb-meta">
              <span class="pw-lb-date">拍摄于 {{ shootDate(active) }}</span>
              <span class="pw-lb-date">上传于 {{ uploadDate(active) }}</span>
            </span>
            <span class="pw-lb-name">{{ active.original_name }}</span>
          </figcaption>
        </figure>
      </div>
    </Teleport>
  </section>
</template>

<style scoped>
/* 突破 page-content 的内边距与最大宽度，铺满整个内容区并占满一屏 */
.pw-full {
  position: relative;
  left: 50%;
  transform: translateX(-50%);
  width: calc(100vw - var(--sidebar-w, 0px));
  min-height: 100vh;
  margin-top: calc(-1 * clamp(1rem, 2.4vw, 2rem));
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  /* 深邃渐变背景 */
  background:
    radial-gradient(circle at 50% 42%, rgba(239, 111, 169, 0.14), transparent 58%),
    linear-gradient(160deg, #05050b 0%, #100a18 55%, #090812 100%);
}

/* 背景特效容器 */
.pw-bg-effects {
  position: absolute;
  inset: 0;
  pointer-events: none;
  z-index: 0;
}

/* 飘动的光点粒子 */
.pw-particles {
  position: absolute;
  inset: 0;
}

.pw-particle {
  position: absolute;
  width: 4px;
  height: 4px;
  background: radial-gradient(circle, rgba(239, 111, 169, 0.9), rgba(245, 200, 143, 0.5));
  border-radius: 50%;
  box-shadow: 0 0 12px rgba(239, 111, 169, 0.7);
  animation: float var(--duration, 20s) var(--delay, 0s) infinite ease-in-out;
  left: var(--x, 50%);
  top: var(--y, 50%);
  opacity: 0;
}

@keyframes float {
  0%, 100% {
    opacity: 0;
    transform: translate(0, 0) scale(0.5);
  }
  10% {
    opacity: 0.7;
  }
  50% {
    opacity: 1;
    transform: translate(calc(sin(var(--delay, 0) * 10) * 100px), calc(cos(var(--delay, 0) * 10) * -120px)) scale(1.5);
  }
  90% {
    opacity: 0.5;
  }
}

/* 渐变光晕动画 */
.pw-glow {
  position: absolute;
  border-radius: 50%;
  filter: blur(80px);
  opacity: 0.15;
  animation: glow-pulse 8s ease-in-out infinite;
}

.pw-glow-1 {
  width: 450px;
  height: 450px;
  background: radial-gradient(circle, rgba(239, 111, 169, 0.6), transparent);
  top: 15%;
  left: 8%;
  animation-delay: 0s;
}

.pw-glow-2 {
  width: 380px;
  height: 380px;
  background: radial-gradient(circle, rgba(139, 104, 255, 0.5), transparent);
  bottom: 20%;
  right: 10%;
  animation-delay: 3s;
}

.pw-glow-3 {
  width: 420px;
  height: 420px;
  background: radial-gradient(circle, rgba(245, 200, 143, 0.5), transparent);
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%);
  animation-delay: 6s;
}

.pw-glow-4 {
  width: 350px;
  height: 350px;
  background: radial-gradient(circle, rgba(239, 111, 169, 0.4), transparent);
  top: 60%;
  left: 5%;
  animation-delay: 2s;
}

.pw-glow-5 {
  width: 400px;
  height: 400px;
  background: radial-gradient(circle, rgba(190, 100, 201, 0.4), transparent);
  top: 30%;
  right: 5%;
  animation-delay: 4s;
}

.pw-glow-6 {
  width: 320px;
  height: 320px;
  background: radial-gradient(circle, rgba(139, 230, 189, 0.3), transparent);
  bottom: 10%;
  left: 15%;
  animation-delay: 7s;
}

.pw-glow-7 {
  width: 360px;
  height: 360px;
  background: radial-gradient(circle, rgba(255, 93, 108, 0.3), transparent);
  top: 10%;
  right: 20%;
  animation-delay: 1s;
}

.pw-glow-8 {
  width: 300px;
  height: 300px;
  background: radial-gradient(circle, rgba(239, 111, 169, 0.35), transparent);
  bottom: 40%;
  left: 12%;
  animation-delay: 5s;
}

@keyframes glow-pulse {
  0%, 100% {
    opacity: 0.1;
    transform: scale(1);
  }
  50% {
    opacity: 0.25;
    transform: scale(1.2);
  }
}

/* 心形光圈 */
.pw-heart-ring {
  position: absolute;
  top: 50%;
  left: 50%;
  width: 200px;
  height: 200px;
  transform: translate(-50%, -50%);
  animation: heart-beat 6s ease-in-out infinite;
  opacity: 0.2;
}

.pw-heart-ring-2 {
  width: 300px;
  height: 300px;
  animation-delay: 3s;
  opacity: 0.15;
}

.pw-heart-ring::before {
  content: '';
  position: absolute;
  inset: 0;
  background: radial-gradient(circle, transparent 40%, rgba(239, 111, 169, 0.3) 42%, transparent 44%);
  border-radius: 50%;
  animation: ring-expand 6s ease-in-out infinite;
}

.pw-heart-ring-2::before {
  animation-delay: 3s;
}

@keyframes heart-beat {
  0%, 100% {
    transform: translate(-50%, -50%) scale(1);
    opacity: 0.15;
  }
  50% {
    transform: translate(-50%, -50%) scale(1.4);
    opacity: 0.05;
  }
}

@keyframes ring-expand {
  0%, 100% {
    transform: scale(1);
    opacity: 0.3;
  }
  50% {
    transform: scale(2);
    opacity: 0;
  }
}

/* 流星效果 */
.pw-shooting-stars {
  position: absolute;
  inset: 0;
}

.pw-shooting-star {
  position: absolute;
  width: 2px;
  height: 2px;
  background: rgba(245, 200, 143, 0.9);
  border-radius: 50%;
  box-shadow: 0 0 8px rgba(245, 200, 143, 0.8), 0 0 12px rgba(239, 111, 169, 0.6);
  animation: shooting var(--delay, 0s) 30s infinite linear;
  opacity: 0;
  top: 10%;
  right: var(--start-x, 10%);
}

.pw-shooting-star::before {
  content: '';
  position: absolute;
  width: 100px;
  height: 1px;
  background: linear-gradient(90deg, rgba(245, 200, 143, 0.8), transparent);
  transform: translateX(-100px);
}

@keyframes shooting {
  0% {
    opacity: 0;
    transform: translate(0, 0) rotate(-45deg);
  }
  3% {
    opacity: 1;
  }
  6% {
    opacity: 0;
    transform: translate(-500px, 500px) rotate(-45deg);
  }
  100% {
    opacity: 0;
  }
}

/* 装饰性几何图案 */
.pw-decorations {
  position: absolute;
  inset: 0;
}

.pw-deco {
  position: absolute;
  width: 8px;
  height: 8px;
  left: var(--x, 50%);
  top: var(--y, 50%);
  opacity: 0;
  animation: deco-pulse 8s var(--delay, 0s) infinite ease-in-out;
}

.pw-deco::before {
  content: '';
  position: absolute;
  inset: 0;
  background: rgba(239, 111, 169, 0.4);
  border-radius: 2px;
  transform: rotate(45deg);
  box-shadow: 0 0 10px rgba(239, 111, 169, 0.5);
}

@keyframes deco-pulse {
  0%, 100% {
    opacity: 0;
    transform: scale(0.5) rotate(0deg);
  }
  50% {
    opacity: 0.6;
    transform: scale(1.5) rotate(180deg);
  }
}

/* 光束效果 */
.pw-light-rays {
  position: absolute;
  top: 50%;
  left: 50%;
  width: 100%;
  height: 100%;
  transform: translate(-50%, -50%);
  pointer-events: none;
}

.pw-ray {
  position: absolute;
  top: 50%;
  left: 50%;
  width: 2px;
  height: 60%;
  background: linear-gradient(to bottom, transparent, rgba(239, 111, 169, 0.15) 50%, transparent);
  transform-origin: top center;
  transform: translate(-50%, 0) rotate(var(--angle, 0deg));
  opacity: 0;
  animation: ray-spin 20s var(--delay, 0s) infinite linear;
}

@keyframes ray-spin {
  0%, 100% {
    opacity: 0;
  }
  10%, 90% {
    opacity: 0.3;
  }
  50% {
    opacity: 0.5;
  }
}

/* 确保内容层级高于背景 */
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
  border: 1px solid rgba(255, 255, 255, 0.08);
  border-radius: var(--radius-xs, 6px);
  overflow: hidden;
  background: rgba(255, 255, 255, 0.04);
  cursor: pointer;
  transition:
    box-shadow var(--dur-base) ease,
    border-color var(--dur-base) ease;
}
.pw-cell :deep(img),
.pw-cell :deep(.media-fallback) {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
}
/* 悬停只加漏光，不位移不放大：墙是整体，格子不该跳出来 */
.pw-cell:hover,
.pw-cell:focus-visible {
  border-color: var(--line-strong);
  box-shadow: 0 0 22px rgba(239, 111, 169, 0.5), var(--shadow-glow);
}
.pw-cell.pw-enter {
  animation: pw-bloom 480ms cubic-bezier(0.22, 0.61, 0.21, 1) both;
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
@media (prefers-reduced-motion: reduce) {
  .pw-cell.pw-enter {
    animation: none;
  }
  /* 禁用背景动画 */
  .pw-particle,
  .pw-glow,
  .pw-heart-ring,
  .pw-shooting-star,
  .pw-deco,
  .pw-ray {
    animation: none !important;
    opacity: 0.1 !important;
  }
}
.pw-loading {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.9rem;
  color: var(--ink-soft);
  font-size: 0.9rem;
}
.pw-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.7rem;
  color: var(--ink-muted);
  font-size: 0.9rem;
  text-align: center;
  padding: 0 1.5rem;
}
.pw-empty svg {
  color: var(--rose-bright);
}

/* 放大灯箱 */
.pw-lightbox {
  position: fixed;
  inset: 0;
  z-index: 1000;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 1.5rem;
  background: rgba(5, 5, 11, 0.86);
  backdrop-filter: blur(10px);
}
.pw-lb-card {
  margin: 0;
  max-width: min(92vw, 600px);
  text-align: center;
}
/* 灯箱图容器：小图打底 + 高清图淡入，避免打开瞬间白屏/闪烁 */
.pw-lb-img {
  position: relative;
  display: flex;
  justify-content: center;
  margin: 0 auto;
  max-width: 100%;
  max-height: 70vh;
  border-radius: var(--radius-lg);
  overflow: hidden;
  border: 1px solid rgba(245, 200, 143, 0.22);
  box-shadow: var(--shadow-lg);
  background: rgba(255, 255, 255, 0.04);
  /* 共享元素：View Transition 会把这个盒子从格子位置 morph 到最终尺寸 */
  view-transition-name: photo-hero;
}
.pw-lb-img img {
  display: block;
  max-width: 100%;
  max-height: 70vh;
  border-radius: var(--radius-lg);
  object-fit: contain;
}
/* 底层：已经缓存的小图，模糊放大后作为即时占位 */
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
/* 上层：高清 display 图，加载完成后淡入 */
.pw-lb-full {
  position: relative;
  z-index: 1;
  opacity: 0;
  transition: opacity 420ms var(--ease-out, cubic-bezier(0.22, 1, 0.36, 1));
}
.pw-lb-full.is-ready {
  opacity: 1;
}
.pw-lb-title {
  display: block;
  margin-top: 0.9rem;
  font-family: var(--font-serif);
  font-size: 1.05rem;
  color: var(--ink);
}
.pw-lb-meta {
  display: flex;
  justify-content: center;
  flex-wrap: wrap;
  gap: 0.3rem 1rem;
  margin-top: 0.3rem;
}
.pw-lb-date {
  font-size: 0.8rem;
  color: var(--gold);
}
.pw-lb-name {
  display: block;
  margin-top: 0.25rem;
  font-size: 0.7rem;
  color: var(--ink-dim);
  word-break: break-all;
}
.pw-lb-close {
  position: absolute;
  top: 1.1rem;
  right: 1.2rem;
  width: 40px;
  height: 40px;
  display: grid;
  place-items: center;
  border-radius: 999px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.08);
  color: var(--ink);
  transition: background var(--dur-base) ease, border-color var(--dur-base) ease;
}
.pw-lb-close:hover {
  background: rgba(240, 120, 182, 0.2);
  border-color: var(--line-strong);
}

@media (max-width: 767px) {
  .pw-full {
    min-height: calc(100vh - 56px);
    margin-top: -1rem;
  }
}
</style>