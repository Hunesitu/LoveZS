<script setup lang="ts">
/**
 * 首页 · D「Bento 概览」布局
 * 设计令牌沿用 src/style.css 的暗夜玫瑰金体系；所有数据来自现有 API，
 * 不改动后端契约。移动端按 12 列 → 6 列 → 单列重排。
 */
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { ArrowRight, CalendarHeart, Film, Heart, Images, Plus, Sparkles } from 'lucide-vue-next'
import dayjs from 'dayjs'
import 'dayjs/locale/zh-cn'
import { useDiaries } from '@/composables/useDiaries'
import { useCountdowns } from '@/composables/useCountdowns'
import { api } from '@/api/client'
import { getPhotos } from '@/api/photo'
import { getMediaUrl, getSmallThumbUrl, isVideo } from '@/utils/media'
import { createCenturyMilestone } from '@/utils/milestones'
import MediaImage from '@/components/MediaImage.vue'
import PhotoWall from '@/components/PhotoWall.vue'
import { MOOD_EMOJIS, MOOD_LABELS, type Diary, type Mood, type Photo } from '@/types'

dayjs.locale('zh-cn')

const LOVE_ANNIVERSARY = '2023-09-09'

/** 心情图表色：八色靠明度差 + 直接标签区分，不靠色相硬猜 */
const MOOD_COLORS: Record<Mood, string> = {
  happy: '#f5c88f',
  loved: '#ef6fa9',
  excited: '#8b68ff',
  calm: '#8be6bd',
  grateful: '#be64c9',
  sad: '#9fc8ff',
  tired: '#8d849e',
  angry: '#ff5d6c',
}

const { diaries, isLoading, loadDiaries, totalCount } = useDiaries()
const { upcomingCountdowns, pastCountdowns, loadCountdowns } = useCountdowns()

/**
 * 骨架屏最短显示时长：数据来得太快（<300ms）时如果占位一闪而过，观感像故障。
 * 只有在骨架确实已经画到屏幕上（下一帧才计数）时才补足到 300ms；
 * 命中缓存、几乎瞬时返回时直接不显示骨架，避免人为拖慢内容出现。
 */
const SKELETON_MIN_MS = 300
const skeletonShown = ref(false)
const skeletonHold = ref(false)
let skeletonShownAt = 0
let skeletonTimer: ReturnType<typeof setTimeout> | null = null
const showSkeleton = computed(
  () => (isLoading.value && !diaries.value.length) || skeletonHold.value,
)
watch(
  [isLoading, () => diaries.value.length],
  ([loading, count]) => {
    if (loading && count === 0) {
      skeletonShown.value = true
      skeletonShownAt = 0
      // 等骨架真正上屏后再记起点时间
      requestAnimationFrame(() => {
        skeletonShownAt = performance.now()
      })
      return
    }
    if (!loading && skeletonShown.value) {
      const rest = skeletonShownAt ? SKELETON_MIN_MS - (performance.now() - skeletonShownAt) : 0
      if (rest > 0) {
        skeletonHold.value = true
        skeletonTimer = setTimeout(() => {
          skeletonHold.value = false
          skeletonShown.value = false
        }, rest)
      } else {
        skeletonShown.value = false
      }
    }
  },
  { immediate: true },
)
onUnmounted(() => {
  if (skeletonTimer) clearTimeout(skeletonTimer)
})
const photos = ref<Photo[]>([])
const photoCount = ref(0)

const todayLabel = computed(() => dayjs().format('YYYY年M月D日 · dddd'))
const loveDays = computed(() => {
  const start = dayjs(LOVE_ANNIVERSARY).startOf('day')
  return Math.max(dayjs().startOf('day').diff(start, 'day') + 1, 0)
})

/** 通往下一个百天里程碑的进度（圆环） */
const century = computed(() => createCenturyMilestone('恋爱纪念日', LOVE_ANNIVERSARY))
const ringOffset = computed(() => {
  const circumference = 2 * Math.PI * 50
  return circumference * (1 - (century.value?.progress ?? 0) / 100)
})

/**
 * 倒计时格：优先展示未来的重要日；不足 3 条时用已过去的重要日补足，
 * countup 类型显示「已相伴 N 天」，避免线上只有 1–2 条时大片留白。
 */
interface CountdownItem {
  key: string
  title: string
  date: string
  days: number
  label: string
  to: string
}
const countdownList = computed<CountdownItem[]>(() => {
  const future: CountdownItem[] = upcomingCountdowns.value.map((item) => ({
    key: `future-${item.id}`,
    title: item.title,
    date: item.target_date,
    days: Math.abs(item.days),
    label: '天后',
    to: '/countdowns',
  }))
  const past: CountdownItem[] = pastCountdowns.value
    .slice()
    .sort((a, b) => Math.abs(b.days) - Math.abs(a.days))
    .map((item) => ({
      key: `past-${item.id}`,
      title: item.title,
      date: item.target_date,
      days: Math.abs(item.days),
      label: '天了',
      to: '/countdowns',
    }))
  return [...future, ...past].slice(0, 3)
})
const recentDiaries = computed(() => diaries.value.slice(0, 5))

const heroMedia = computed<Photo | null>(() => {
  const first = diaries.value[0]
  const fromDiary = first?.cover_media || first?.attached_photos?.[0] || null
  if (fromDiary) return fromDiary
  return photos.value.find((photo) => !!getMediaUrl(photo, 'display')) || null
})
const heroSrc = computed(() => getMediaUrl(heroMedia.value, 'display'))
const heroIsVideo = computed(() => (heroMedia.value ? isVideo(heroMedia.value) : false))

const recentPhotos = computed(() =>
  [...photos.value]
    .filter((photo) => !!getMediaUrl(photo, 'thumbnail'))
    .sort((a, b) => dayjs(b.created_at).valueOf() - dayjs(a.created_at).valueOf())
    .slice(0, 4)
)

const diaryCover = (diary: Diary): Photo | null =>
  diary.cover_media || diary.attached_photos?.find((photo) => !isVideo(photo)) || diary.attached_photos?.[0] || null

const thumbOf = (media?: Photo | null) => getMediaUrl(media, 'thumbnail')
/** 最近照片（约 100px）与日记封面（52×40）用小尺寸缩略图，缺失时由 MediaImage 回退标准 thumbnail */
const smallThumbOf = (media?: Photo | null) => getSmallThumbUrl(media) || thumbOf(media)

/** 心情分布：从已加载日记中统计出现次数最高的四种 */
const moodStats = computed(() => {
  const counts = new Map<Mood, number>()
  diaries.value.forEach((diary) => {
    if (diary.mood) counts.set(diary.mood, (counts.get(diary.mood) || 0) + 1)
  })
  const ranked = Array.from(counts.entries())
    .map(([mood, count]) => ({ mood, count, label: MOOD_LABELS[mood], emoji: MOOD_EMOJIS[mood], color: MOOD_COLORS[mood] }))
    .sort((a, b) => b.count - a.count)
    .slice(0, 4)
  const max = Math.max(...ranked.map((item) => item.count), 1)
  return ranked.map((item) => ({ ...item, percent: Math.round((item.count / max) * 100) }))
})

const loadPhotos = async () => {
  try {
    const result = await getPhotos()
    photos.value = result.photos || []
    // 照片分页默认只返回 20 条，单独取 count 显示真实总量
    const meta = await api.get<{ count?: number }>('/photos/', { params: { page_size: 1 } })
    photoCount.value = meta.data?.count ?? photos.value.length
  } catch (error) {
    console.error('Error loading photos:', error)
  }
}

onMounted(async () => {
  await Promise.all([
    loadDiaries({ limit: 50 }),
    loadCountdowns(),
    loadPhotos(),
  ])
})
</script>

<template>
  <PhotoWall />
  <div class="pd">
    <div class="pd-head">
      <div>
        <p class="romance-kicker">今日概览</p>
        <h1>我们的此刻</h1>
      </div>
      <span class="dt">{{ todayLabel }}</span>
    </div>

    <!-- 加载占位：与真实 Bento 布局同构的骨架屏，避免 spinner 造成的布局跳动 -->
    <div v-if="showSkeleton" class="pd-skeleton" role="status" aria-live="polite" aria-busy="true">
      <span class="sr-only">正在整理我们的时光…</span>
      <div class="pd-cell sk-hero sk-block" aria-hidden="true">
        <span class="sk-line sk-kicker"></span>
        <span class="sk-line sk-big"></span>
        <span class="sk-line sk-meta"></span>
        <span class="sk-line sk-meta short"></span>
        <div class="sk-actions">
          <span class="sk-pill"></span>
          <span class="sk-pill ghost"></span>
        </div>
      </div>
      <div class="pd-cell sk-cd sk-block" aria-hidden="true">
        <span class="sk-line sk-title"></span>
        <span class="sk-line sk-meta"></span>
        <span class="sk-line sk-meta"></span>
        <span class="sk-line sk-meta short"></span>
      </div>
      <div class="pd-cell sk-mile sk-block" aria-hidden="true">
        <span class="sk-line sk-title"></span>
        <span class="sk-ring"></span>
        <span class="sk-line sk-meta short"></span>
      </div>
      <div class="pd-cell sk-photos sk-block" aria-hidden="true">
        <span class="sk-line sk-title"></span>
        <div class="sk-thumbs">
          <span></span><span></span><span></span><span></span>
        </div>
      </div>
      <div class="pd-cell sk-diary sk-block" aria-hidden="true">
        <span class="sk-line sk-title"></span>
        <div class="sk-row"><span class="sk-avatar"></span><span class="sk-line sk-meta"></span></div>
        <div class="sk-row"><span class="sk-avatar"></span><span class="sk-line sk-meta"></span></div>
        <div class="sk-row"><span class="sk-avatar"></span><span class="sk-line sk-meta short"></span></div>
      </div>
      <div class="pd-cell sk-quote sk-block" aria-hidden="true">
        <span class="sk-line sk-meta"></span>
        <span class="sk-line sk-meta short"></span>
      </div>
    </div>

    <div v-else class="pd-grid">
      <!-- 主格：恋爱天数（外层不做链接，避免 a 套 a） -->
      <section class="pd-cell pd-hero">
        <div class="bg ph">
          <img v-if="heroSrc && !heroIsVideo" :src="heroSrc" alt="最近回忆" fetchpriority="high" />
          <video v-else-if="heroSrc" :src="heroSrc" muted loop playsinline autoplay></video>
        </div>
        <div class="ov">
          <p class="romance-kicker">相恋天数</p>
          <div class="big">{{ loveDays }}<small> 天</small></div>
          <p class="s">
            <span>从 2023年9月9日 起</span>
            <span>日记 {{ totalCount }} 篇</span>
            <span>照片 {{ photoCount }} 张</span>
            <span>重要日 {{ countdownList.length }} 个</span>
          </p>
          <div class="acts">
            <RouterLink to="/diaries/new" class="btn-primary"><Plus :size="16" />写日记</RouterLink>
            <RouterLink to="/diaries" class="btn-secondary">
              <Images :size="16" />浏览胶片 <ArrowRight :size="14" />
            </RouterLink>
          </div>
        </div>
      </section>

      <!-- 倒计时 -->
      <section class="pd-cell pd-cd">
        <h5>倒计时</h5>
        <div v-if="countdownList.length" class="pd-cdrows">
          <RouterLink
            v-for="item in countdownList"
            :key="item.key"
            :to="item.to"
            class="pd-cdrow"
          >
            <span class="d">{{ item.title }}<span>{{ dayjs(item.date).format('M月D日') }}</span></span>
            <span class="n">{{ item.days }}<small>{{ item.label }}</small></span>
          </RouterLink>
        </div>
        <div v-else class="pd-empty">
          <CalendarHeart :size="22" />
          <span>还没有重要日，去添加一个吧</span>
          <RouterLink to="/countdowns" class="view-all">添加重要日 <ArrowRight :size="12" /></RouterLink>
        </div>
      </section>

      <!-- 里程碑圆环 -->
      <section class="pd-cell pd-mile">
        <h5>里程碑</h5>
        <div class="pd-ring">
          <svg width="118" height="118" viewBox="0 0 118 118" aria-hidden="true">
            <circle cx="59" cy="59" r="50" fill="none" stroke="rgba(255,255,255,.09)" stroke-width="8" />
            <circle
              cx="59" cy="59" r="50" fill="none" stroke="url(#pd-ring-gradient)"
              stroke-width="8" stroke-linecap="round"
              :stroke-dasharray="2 * Math.PI * 50" :stroke-dashoffset="ringOffset"
            />
            <defs>
              <linearGradient id="pd-ring-gradient" x1="0" y1="0" x2="1" y2="1">
                <stop offset="0" stop-color="#8b68ff" />
                <stop offset=".6" stop-color="#ef6fa9" />
                <stop offset="1" stop-color="#f5c88f" />
              </linearGradient>
            </defs>
          </svg>
          <div class="in">
            <b>{{ Math.round(century?.progress || 0) }}%</b>
            <span>{{ century ? `通往第 ${century.targetDays} 天` : '下一座里程碑' }}</span>
          </div>
        </div>
        <p v-if="century" class="pd-mile-note">还有 {{ century.remaining }} 天 · {{ dayjs(century.targetDate).format('M月D日') }}</p>
      </section>

      <!-- 最近照片 -->
      <section class="pd-cell pd-photos">
        <h5>最近照片</h5>
        <div v-if="recentPhotos.length" class="pd-thumbs">
          <RouterLink v-for="photo in recentPhotos" :key="photo.id" to="/diaries" class="t ph">
            <MediaImage :src="smallThumbOf(photo)" :fallback-src="thumbOf(photo)" :alt="photo.original_name || '最近照片'" />
          </RouterLink>
        </div>
        <div v-else class="pd-empty small">
          <Sparkles :size="20" />
          <span>还没有照片</span>
        </div>
      </section>

      <!-- 心情分布 -->
      <section class="pd-cell pd-mood">
        <h5>心情分布</h5>
        <div v-if="moodStats.length" class="pd-bars">
          <div v-for="item in moodStats" :key="item.mood" class="pd-bar">
            <span>{{ item.emoji }} {{ item.label }}</span>
            <span class="track"><i :style="{ width: item.percent + '%', background: item.color }"></i></span>
            <span class="v">{{ item.count }}</span>
          </div>
        </div>
        <div v-else class="pd-empty small">
          <Heart :size="20" />
          <span>写几篇日记，就能看到心情曲线</span>
        </div>
      </section>

      <!-- 最近日记 -->
      <section class="pd-cell pd-diary">
        <div class="pd-cell-head">
          <h5>最近日记</h5>
          <RouterLink to="/diaries" class="view-all">查看全部 <ArrowRight :size="12" /></RouterLink>
        </div>
        <div v-if="recentDiaries.length" class="pd-drows">
          <RouterLink
            v-for="diary in recentDiaries"
            :key="diary.id"
            :to="`/diaries/${diary.id}`"
            class="pd-drow"
          >
            <span class="t ph">
              <MediaImage :src="smallThumbOf(diaryCover(diary))" :fallback-src="thumbOf(diaryCover(diary))" :alt="diary.title" fallback-text="无封面" />
            </span>
            <h6>{{ diary.title }}</h6>
            <span class="m">
              <span class="tag">{{ diary.category || '生活' }}</span>
              {{ dayjs(diary.date || diary.created_at).format('M月D日') }}
            </span>
          </RouterLink>
        </div>
        <div v-else class="pd-empty">
          <Film :size="22" />
          <span>还没有日记，先写下第一幕吧</span>
          <RouterLink to="/diaries/new" class="btn-primary"><Plus :size="14" />写下第一幕</RouterLink>
        </div>
      </section>

      <!-- 金句 -->
      <section class="pd-cell pd-quote">
        <div>
          <p>「 每一次回头，<br />都有一束光落在你身上。 」</p>
          <div class="by">—— LOVEZS · 第 {{ loveDays }} 天</div>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.pd {
  padding: clamp(1.1rem, 2.4vw, 1.8rem) clamp(1rem, 2.2vw, 1.6rem) 2rem;
}
.pd-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 1rem;
  margin-bottom: 1.1rem;
}
.pd-head h1 {
  margin: 0.25rem 0 0;
  font-family: var(--font-serif);
  font-size: clamp(1.35rem, 2.4vw, 1.9rem);
  font-weight: 700;
}
.pd-head .dt {
  color: var(--ink-muted);
  font-size: 0.78rem;
  white-space: nowrap;
}
.pd-loading {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.8rem;
  padding: 3rem 1rem;
  color: var(--ink-soft);
}

/* ── 骨架屏：与 Bento 网格同构，加载完由真实内容无缝接替 ── */
.pd-skeleton {
  display: grid;
  grid-template-columns: repeat(12, minmax(0, 1fr));
  gap: clamp(0.7rem, 1.3vw, 1rem);
}
.sk-block {
  display: flex;
  flex-direction: column;
  gap: 0.6rem;
  padding: 1rem 1.1rem;
  animation: sk-breathe 1.6s var(--ease-in-out, ease-in-out) infinite;
}
.sk-hero { grid-column: span 6; grid-row: span 2; min-height: 360px; justify-content: flex-end; padding: 1.4rem; border-radius: var(--radius-lg); }
.sk-cd, .sk-mile, .sk-photos { grid-column: span 3; min-height: 196px; }
.sk-diary { grid-column: span 7; min-height: 190px; }
.sk-quote { grid-column: span 5; min-height: 190px; align-items: center; justify-content: center; }
.sk-block .sk-line,
.sk-block .sk-pill,
.sk-block .sk-ring,
.sk-block .sk-avatar,
.sk-block .sk-thumbs span {
  display: block;
  border-radius: 999px;
  background: linear-gradient(90deg, rgba(255, 255, 255, 0.055) 0%, rgba(255, 255, 255, 0.12) 48%, rgba(255, 255, 255, 0.055) 100%);
  background-size: 220% 100%;
  animation: sk-shimmer 1.7s linear infinite;
}
.sk-kicker { width: 84px; height: 9px; }
.sk-title { width: 64px; height: 10px; margin-bottom: 0.2rem; }
.sk-big { width: 150px; height: 44px; border-radius: 12px; margin: 0.2rem 0 0.45rem; }
.sk-meta { width: 72%; height: 11px; }
.sk-meta.short { width: 46%; }
.sk-actions { display: flex; gap: 0.6rem; margin-top: 0.8rem; }
.sk-pill { width: 106px; height: 36px; border-radius: var(--radius-sm); }
.sk-pill.ghost { width: 118px; opacity: 0.55; }
.sk-ring { width: 112px; height: 112px; border-radius: 50%; align-self: center; margin: 0.2rem 0; }
.sk-thumbs { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0.55rem; }
.sk-thumbs span { aspect-ratio: 1; border-radius: var(--radius-sm); }
.sk-row { display: flex; align-items: center; gap: 0.8rem; padding: 0.35rem 0; }
.sk-avatar { width: 52px; height: 40px; border-radius: var(--radius-sm); flex: 0 0 auto; }
.sk-row .sk-meta { flex: 1; }
@keyframes sk-shimmer {
  from { background-position: 120% 0; }
  to { background-position: -120% 0; }
}
@keyframes sk-breathe {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.72; }
}
@media (max-width: 1180px) {
  .pd-skeleton { grid-template-columns: repeat(6, minmax(0, 1fr)); }
  .sk-hero { grid-column: span 6; }
  .sk-cd, .sk-mile, .sk-photos { grid-column: span 3; }
  .sk-diary, .sk-quote { grid-column: span 6; }
}
@media (max-width: 720px) {
  .pd-skeleton { grid-template-columns: minmax(0, 1fr); }
  .sk-hero, .sk-cd, .sk-mile, .sk-photos, .sk-diary, .sk-quote { grid-column: 1; min-height: 0; }
  .sk-hero { min-height: 280px; }
}
@media (prefers-reduced-motion: reduce) {
  .sk-block,
  .sk-block .sk-line,
  .sk-block .sk-pill,
  .sk-block .sk-ring,
  .sk-block .sk-avatar,
  .sk-block .sk-thumbs span {
    animation: none !important;
  }
}

/* Bento：桌面 12 列，主格 6×2，其余 3 列拼合 */
.pd-grid {
  display: grid;
  grid-template-columns: repeat(12, minmax(0, 1fr));
  gap: clamp(0.7rem, 1.3vw, 1rem);
}
.pd-cell {
  position: relative;
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: var(--radius-md);
  /* 单光源：只保留右上角一处灯晕，渐变不做壁纸 */
  background:
    radial-gradient(circle at 85% 10%, rgba(239, 111, 169, 0.12), transparent 42%),
    linear-gradient(160deg, rgba(28, 18, 38, 0.9), rgba(11, 10, 18, 0.88));
  box-shadow: var(--shadow-md);
  backdrop-filter: blur(18px);
  transition: border-color var(--dur-base) ease, transform var(--dur-base) ease, box-shadow var(--dur-base) ease;
}
.pd-cell:hover {
  border-color: var(--line-strong);
  transform: translateY(-2px);
  box-shadow: var(--shadow-md), 0 0 26px rgba(255, 154, 200, 0.14);
}

/* 滚动入场：卡片进入视口时淡入上浮。
 * 用原生 CSS 滚动驱动动画（animation-timeline: view()），零 JS、不占主线程；
 * 不支持该特性的浏览器直接显示静态卡片（动画被 @supports 包裹）。 */
@supports (animation-timeline: view()) {
  @media (prefers-reduced-motion: no-preference) {
    .pd-grid > .pd-cell {
      /* 不设 fill：动画结束后回到基础样式，避免覆盖 hover 的 transform。
       * 用 cover 32% 而不是 entry：卡片进入视口前 1/3 段路程里完成淡入上浮，
       * 等它滑到视线中段时已完全就位，节奏更从容、也更容易被感知。 */
      animation: pd-rise linear;
      animation-timeline: view();
      animation-range: entry 0% cover 32%;
    }
    /* 主格已占满首屏，不做入场，避免和照片墙争注意力 */
    .pd-grid > .pd-hero {
      animation: none;
    }
  }
}
@keyframes pd-rise {
  from {
    opacity: 0;
    transform: translateY(18px) scale(0.985);
  }
  to {
    opacity: 1;
    transform: translateY(0) scale(1);
  }
}
.pd-cell h5 {
  margin: 0 0 0.7rem;
  font-size: 0.72rem;
  font-weight: 800;
  letter-spacing: 0.08em;
  color: var(--ink-muted);
}
.pd-cell-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 0.6rem;
}
.pd-cell-head h5 { margin-bottom: 0.75rem; }
.view-all {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
  white-space: nowrap;
  color: var(--gold);
  font-size: 0.72rem;
  font-weight: 600;
  transition: color var(--dur-base) ease;
}
.view-all:hover { color: var(--rose-bright); }

/* 主格 */
.pd-hero {
  grid-column: span 6;
  grid-row: span 2;
  min-height: 360px;
  display: flex;
  align-items: flex-end;
  border-radius: var(--radius-lg);
  border-color: rgba(245, 200, 143, 0.18);
}
.pd-hero:hover { transform: translateY(-2px); }
.pd-hero .bg { position: absolute; inset: 0; }
/* 照片恢复全饱和：该降饱和的是界面 chrome，不是回忆 */
.pd-hero .bg img,
.pd-hero .bg video { width: 100%; height: 100%; object-fit: cover; }
.pd-hero .ov {
  position: relative;
  z-index: 2;
  width: 100%;
  padding: 1.4rem;
  background: linear-gradient(180deg, transparent, rgba(0, 0, 0, 0.68) 42%, rgba(0, 0, 0, 0.92));
}
/* 亮照片上的字幕式描边：kicker 不靠硬 scrim 也读得清 */
.pd-hero .romance-kicker {
  text-shadow: 0 1px 10px rgba(0, 0, 0, 0.9), 0 0 2px rgba(0, 0, 0, 0.7);
}
.pd-hero .big {
  font-family: var(--font-display, Georgia, serif);
  font-size: clamp(2.4rem, 4vw, 3.6rem);
  line-height: 1;
  color: #fff;
  margin: 0.3rem 0 0.2rem;
  font-variant-numeric: tabular-nums;
}
.pd-hero .big small { font-size: 0.42em; color: var(--gold); font-family: var(--font-serif); }
.pd-hero .s {
  margin: 0 0 1rem;
  color: var(--ink-soft);
  font-size: 0.82rem;
  display: flex;
  flex-wrap: wrap;
  gap: 0.35rem 0.9rem;
}
.pd-hero .acts { display: flex; flex-wrap: wrap; gap: 0.6rem; }
.pd-hero .acts .btn-primary,
.pd-hero .acts .btn-secondary { min-height: 38px; padding: 0.45rem 1rem; font-size: 0.8rem; }

/* 倒计时 */
.pd-cd { grid-column: span 3; padding: 1rem 1.1rem; }
.pd-cdrow {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 0.5rem;
  padding: 0.48rem 0;
  border-top: 1px solid rgba(255, 255, 255, 0.07);
  font-size: 0.8rem;
}
.pd-cdrows .pd-cdrow:first-child { border-top: 0; }
.pd-cdrow .d { color: var(--ink-soft); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.pd-cdrow .d span { display: block; color: var(--ink-dim); font-size: 0.68rem; margin-top: 0.1rem; }
.pd-cdrow .n { font-family: var(--font-display, Georgia, serif); font-size: 1.35rem; color: var(--gold); flex: 0 0 auto; font-variant-numeric: tabular-nums; }
.pd-cdrow .n small { font-size: 0.62rem; color: var(--ink-muted); font-family: var(--font-sans); margin-left: 0.1rem; }

/* 里程碑 */
.pd-mile { grid-column: span 3; padding: 1rem 1.1rem; display: grid; place-items: center; text-align: center; }
.pd-mile h5 { grid-column: 1; align-self: start; justify-self: start; }
.pd-ring { position: relative; width: 118px; height: 118px; }
.pd-ring svg { transform: rotate(-90deg); }
.pd-ring .in { position: absolute; inset: 0; display: grid; place-content: center; text-align: center; }
.pd-ring .in b { font-family: var(--font-display, Georgia, serif); font-size: 1.9rem; color: #fff; line-height: 1; font-variant-numeric: tabular-nums; }
.pd-ring .in span { font-size: 0.66rem; color: var(--ink-muted); margin-top: 0.2rem; }
.pd-mile-note { grid-column: 1; margin: 0; color: var(--ink-dim); font-size: 0.72rem; }

/* 最近照片 */
.pd-photos { grid-column: span 3; padding: 1rem 1.1rem; }
.pd-thumbs { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0.55rem; }
.pd-thumbs .t { aspect-ratio: 1; border-radius: var(--radius-sm); overflow: hidden; border: 1px solid rgba(255, 255, 255, 0.08); }

/* 心情 */
.pd-mood { grid-column: span 3; padding: 1rem 1.1rem; }
.pd-bars { display: grid; gap: 0.55rem; }
.pd-bar {
  display: grid;
  grid-template-columns: 4.6em minmax(0, 1fr) 1.6em;
  align-items: center;
  gap: 0.5rem;
  font-size: 0.74rem;
  color: var(--ink-soft);
}
.pd-bar .track { height: 7px; border-radius: 999px; background: rgba(255, 255, 255, 0.08); overflow: hidden; }
.pd-bar .track i { display: block; height: 100%; border-radius: 999px; background: linear-gradient(90deg, var(--violet), var(--rose)); }
.pd-bar .v { text-align: right; color: var(--ink-muted); }

/* 日记列表 */
.pd-diary { grid-column: span 7; padding: 1rem 1.15rem; }
.pd-drow {
  display: flex;
  align-items: center;
  gap: 0.8rem;
  padding: 0.6rem 0;
  border-top: 1px solid rgba(255, 255, 255, 0.07);
}
.pd-drows .pd-drow:first-child { border-top: 0; padding-top: 0.15rem; }
.pd-drow .t { width: 52px; height: 40px; border-radius: var(--radius-sm); overflow: hidden; flex: 0 0 auto; }
.pd-drow h6 {
  margin: 0;
  min-width: 0;
  font-size: 0.86rem;
  font-weight: 600;
  color: #fff;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.pd-drow .m {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 0.55rem;
  color: var(--ink-muted);
  font-size: 0.72rem;
  white-space: nowrap;
}

/* 金句 */
.pd-quote { grid-column: span 5; padding: 1.15rem; display: grid; place-items: center; text-align: center; }
.pd-quote p { margin: 0; font-family: var(--font-serif); color: var(--gold); font-size: 1.02rem; line-height: 1.9; }
.pd-quote .by { margin-top: 0.5rem; color: var(--ink-dim); font-size: 0.7rem; letter-spacing: 0.18em; }

.pd-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.5rem;
  min-height: 120px;
  color: var(--ink-muted);
  font-size: 0.8rem;
  text-align: center;
}
.pd-empty.small { min-height: 100px; }
.pd-empty svg { color: var(--gold); }
.pd-empty .btn-primary { min-height: 36px; font-size: 0.78rem; }

/* 平板：12 列收为 6 列，主格与列表独占整行 */
@media (max-width: 1180px) {
  .pd-grid { grid-template-columns: repeat(6, minmax(0, 1fr)); }
  .pd-hero { grid-column: span 6; min-height: 300px; }
  .pd-cd, .pd-mile, .pd-photos, .pd-mood { grid-column: span 3; }
  .pd-diary, .pd-quote { grid-column: span 6; }
}

/* 手机：单列并按「天数 → 里程碑 → 倒计时 → 日记 → 照片 → 心情 → 金句」重排 */
@media (max-width: 720px) {
  .pd-head { align-items: stretch; flex-direction: column; gap: 0.4rem; }
  .pd-grid { grid-template-columns: minmax(0, 1fr); }
  .pd-hero { grid-column: 1; min-height: 280px; }
  .pd-mile { order: 1; }
  .pd-cd { order: 2; }
  .pd-diary { order: 3; }
  .pd-photos { order: 4; }
  .pd-mood { order: 5; }
  .pd-quote { order: 6; }
  .pd-cd, .pd-mile, .pd-photos, .pd-mood, .pd-diary, .pd-quote { grid-column: 1; }
  .pd-hero .ov { padding: 1.1rem; }
}
</style>
