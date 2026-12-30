<script setup lang="ts">
/**
 * 首页 · D「Bento 概览」布局
 * 设计令牌沿用 src/style.css 的暗夜玫瑰金体系；所有数据来自现有 API，
 * 不改动后端契约。移动端按 12 列 → 6 列 → 单列重排。
 */
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { ArrowRight, CalendarHeart, Film, Heart, Images, Plus, Sparkles } from 'lucide-vue-next'
import dayjs from 'dayjs'
import 'dayjs/locale/zh-cn'
import { useDiaries } from '@/composables/useDiaries'
import { useCountdowns } from '@/composables/useCountdowns'
import { useUiStore } from '@/stores/ui'
import { getPhotos } from '@/api/photo'
import { getMediaUrl, getSmallThumbUrl, isVideo } from '@/utils/media'
import { createCenturyMilestone } from '@/utils/milestones'
import { centerOf, emitFx } from '@/utils/fxBus'
import { playCelebrate, playFlip, playHeart, playTap } from '@/utils/sound'
import MediaImage from '@/components/MediaImage.vue'
import PhotoWall from '@/components/PhotoWall.vue'
import { MOOD_EMOJIS, MOOD_LABELS, type Diary, type Mood, type Photo } from '@/types'

dayjs.locale('zh-cn')

const LOVE_ANNIVERSARY = '2023-09-09'
const LOVE_QUOTES = [
  '每一次回头，\n都有一束光落在你身上。',
  '把平凡的一蔬一饭，\n写成只属于我们的长诗。',
  '世间风起云涌，\n我只偏爱你的眉眼温柔。',
  '想把所有日落与晚风，\n都攒起来陪你慢慢看。',
  '你站在那里，\n时间就自动放慢了帧率。',
  '从心动到习惯，\n每一步都是最好的安排。',
  '星星掉进眼睛里，\n而你掉进我的日常里。',
  '不需要盛大的理由，\n见到你本身就是好天气。',
  '我们之间没有终点站，\n只有下一程的并肩同行。',
  '世界再吵闹，\n牵住你的手就立刻安静下来。',
  '愿往后岁岁年年，\n四季都与你共赏。',
  '所有的浪漫都不及你，\n轻轻喊我名字的那一秒。',
  '风止于秋水，\n我止于你。',
  '你一出现，\n别人就都不过如此。',
  '想和你把日子，\n过成一部很长的电影。',
  '今天的晚霞很好看，\n想拍给你看。',
  '日子平淡，\n幸好有你添糖。',
  '你是我的，\n明目张胆的偏爱。',
  '满眼都是你，\n怎么看都不腻。',
  '朝朝暮暮，\n岁岁年年。',
  '柴米油盐里，\n藏着我们的浪漫。',
  '春风化雨，\n都不及你一句晚安。',
  '你是我绕了很远，\n才找到的春天。',
  '想天天见你，\n风雨无阻。',
  '晚风很轻，\n刚好够说想你。',
  '一屋两人，\n把日子过成诗。',
  '你一笑，\n我的世界就亮了。',
  '我本来很酷的，\n直到遇见你。',
  '从今天起，\n余生请多指教。',
  '愿你眼里有光，\n身边有我。',
  '想牵着你的手，\n走过每一条街。',
  '时光清浅，\n幸得有你。',
  '你是我所有，\n温柔的来处。',
  '心动只是一瞬，\n爱你却是很久。',
  '世界那么大，\n只想和你挤在一起。',
  '每晚的月亮，\n都想分你一半。',
  '日子再忙，\n也要和你吃顿饭。',
  '你是我深夜里，\n最亮的星星。',
  '四季有你，\n胜却人间无数。',
  '不用很浪漫，\n有你就够。',
  '想到你，\n嘴角就藏不住笑。',
  '你是我，\n心跳加速的理由。',
  '把偏爱都给你，\n把温柔都给你。',
  '你身边，\n就是我想去的地方。',
  '你回头的时候，\n我一直都在。',
  '晚一点没关系，\n是你就好。',
  '我们的故事很长，\n我要慢慢讲。',
  '一眼万年，\n不过如此。',
  '我写了一首诗，\n主角全是你。',
  '你在我心里，\n比什么都重要。',
  '生活给的糖，\n全是你给的。',
  '有你在的地方，\n就是家。',
  '希望余生，\n都有你作伴。',
  '你是我，\n藏在心底的浪漫。',
  '见山是山，\n见你是心跳。',
  '这一生，\n只想和你慢慢过。',
  '想你的次数，\n和呼吸一样多。',
  '你的名字，\n是我最爱的手写体。',
  '今天也是，\n想见你的一天。',
  '一想起你，\n心里就暖洋洋的。',
  '你是我，\n平淡日子的惊喜。',
  '喜欢的歌，\n想和你一起听。',
  '想去的地方，\n想和你一起去。',
  '你笑起来的时候，\n真好看。',
  '和爱的人在一起，\n做什么都开心。',
  '你是我所有温柔的出处，\n也是我所有的心动。',
  '给你我全部的，\n偏爱和例外。',
  '有你的冬天，\n也是暖的。',
  '有你的夏天，\n风都是甜的。',
  '想把你写进，\n我的未来里。',
  '你的存在，\n是我最大的幸运。',
  '人生很长，\n想和你一起虚度。',
  '你是我，\n藏在口袋里的糖。',
  '我偏爱，\n你全部的样子。',
  '你是我，\n最美的那场相遇。',
  '朝暮与年岁并往，\n然后与你一同行至天光。',
  '我在人间，\n贩卖黄昏，只等你。',
  '只要有你，\n哪里都是风景。',
  '和你在一起，\n连发呆都很甜。',
  '你是我，\n不期而遇的欢喜。',
  '愿我们，\n不负彼此不负时光。',
  '一荤一素，\n都能吃出幸福。',
  '你的晚安，\n是我最爱的收尾。',
  '你的早安，\n是我一天的开始。',
  '陪你看日出，\n也陪你等日落。',
  '你是我，\n这一生的确定。',
  '想你这件事，\n从不经意变成全部。',
  '喜欢你，\n是没有理由的执念。',
  '很多话想说，\n最后只剩想你。',
  '和你走过的路，\n都是最好的风景。',
  '你是上天，\n给我最好的礼物。',
  '岁月漫长，\n还好身旁有你。',
  '我愿做你，\n永远的后盾。',
  '愿意陪着你，\n走过每个四季。',
  '有你，\n每天都是情人节。',
  '你是我，\n心之所向的欢喜。',
  '风月都好看，\n人间也浪漫。',
  '想和你，\n慢慢变老。',
  '与你相遇，\n是命运写的温柔。',
  '我是你的，\n你是我的，年年岁岁。',
]

const router = useRouter()
const uiStore = useUiStore()

/** 心情图表色：八色靠明度差 + 直接标签区分，不靠色相硬猜 */
const MOOD_COLORS: Record<Mood, string> = {
  happy: '#d99043',
  loved: '#e86a96',
  excited: '#c9789e',
  calm: '#6bd6a7',
  grateful: '#dfb984',
  sad: '#8ab8f5',
  tired: '#8a8794',
  angry: '#f2798f',
}

const { diaries, isLoading, loadDiaries, totalCount } = useDiaries()
const { upcomingCountdowns, pastCountdowns, loadCountdowns } = useCountdowns()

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

const nowMs = ref(Date.now())
const showHeartbeatMode = ref(false)
const ringReady = ref(false)
const quoteIndex = ref(0)
const quoteFlipping = ref(false)
let liveClockTimer: ReturnType<typeof setInterval> | null = null
let quoteTimer: ReturnType<typeof setTimeout> | null = null

const liveDuration = computed(() => {
  const startMs = dayjs(LOVE_ANNIVERSARY).startOf('day').valueOf()
  const totalSec = Math.max(0, Math.floor((nowMs.value - startMs) / 1000))
  const hours = Math.floor((totalSec % 86400) / 3600)
  const minutes = Math.floor((totalSec % 3600) / 60)
  const seconds = totalSec % 60
  const totalHours = Math.floor(totalSec / 3600)
  const heartbeatsWan = ((totalSec * 1.2) / 10000).toFixed(1)
  return {
    hms: `${String(hours).padStart(2, '0')} 时 ${String(minutes).padStart(2, '0')} 分 ${String(seconds).padStart(2, '0')} 秒`,
    alt: `共 ${totalHours.toLocaleString()} 小时 · 约 ${heartbeatsWan} 万次心跳`,
  }
})

const toggleLoveCounter = (event: MouseEvent) => {
  showHeartbeatMode.value = !showHeartbeatMode.value
  const { x, y } = centerOf(event.currentTarget as Element)
  playHeart()
  emitFx({ type: 'hearts', x, y, count: 12 })
}

const currentQuoteLines = computed(() => (LOVE_QUOTES[quoteIndex.value] ?? LOVE_QUOTES[0]!).split('\n'))

const flipQuote = (event: MouseEvent) => {
  if (quoteFlipping.value) return
  const { x, y } = centerOf(event.currentTarget as Element)
  quoteFlipping.value = true
  playFlip()
  emitFx({ type: 'ripple', x, y })
  quoteTimer = setTimeout(() => {
    quoteIndex.value = (quoteIndex.value + 1) % LOVE_QUOTES.length
    quoteFlipping.value = false
  }, 200)
}

const celebrateMilestone = (event: MouseEvent) => {
  const { x, y } = centerOf(event.currentTarget as Element)
  emitFx({ type: 'fireworks', x, y, count: 40 })
  emitFx({ type: 'confetti', x, y, count: 44 })
  playCelebrate()
  if (century.value) {
    uiStore.showToast(`距离第 ${century.value.targetDays} 天还有 ${century.value.remaining} 天，提前庆祝 ✨`, 'success')
  }
}

const openMoodFilter = (mood: Mood) => {
  playTap()
  router.push({ path: '/diaries', query: { mood } })
}

onUnmounted(() => {
  if (skeletonTimer) clearTimeout(skeletonTimer)
  if (liveClockTimer) clearInterval(liveClockTimer)
  if (quoteTimer) clearTimeout(quoteTimer)
})
const photos = ref<Photo[]>([])
const photoCount = ref(0)

const todayLabel = computed(() => dayjs().format('YYYY年M月D日 · dddd'))
const loveDays = computed(() => {
  const start = dayjs(LOVE_ANNIVERSARY).startOf('day')
  return Math.max(dayjs(nowMs.value).startOf('day').diff(start, 'day') + 1, 0)
})

const century = computed(() => createCenturyMilestone('恋爱纪念日', LOVE_ANNIVERSARY))
const circumference = 2 * Math.PI * 50
const ringOffset = computed(() => {
  const pct = ringReady.value ? century.value?.progress ?? 0 : 0
  return circumference * (1 - pct / 100)
})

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
/** hero 主格 609px 宽：DPR1 用 960 缩略图（约 66KB），2x 屏才用 1280 display（约 141KB） */
const heroSrcset = computed(() => {
  if (!heroMedia.value || heroIsVideo.value) return undefined
  const thumb = getMediaUrl(heroMedia.value, 'thumbnail')
  const display = heroSrc.value
  if (!thumb || !display || thumb === display) return undefined
  return `${thumb} 960w, ${display} 1280w`
})

const recentPhotos = computed(() =>
  [...photos.value]
    .filter((photo) => !!getMediaUrl(photo, 'thumbnail'))
    .sort((a, b) => dayjs(b.created_at).valueOf() - dayjs(a.created_at).valueOf())
    .slice(0, 4),
)

const diaryCover = (diary: Diary): Photo | null =>
  diary.cover_media || diary.attached_photos?.find((photo) => !isVideo(photo)) || diary.attached_photos?.[0] || null

const thumbOf = (media?: Photo | null) => getMediaUrl(media, 'thumbnail')
const smallThumbOf = (media?: Photo | null) => getSmallThumbUrl(media) || thumbOf(media)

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
    photoCount.value = result.count || photos.value.length
  } catch (error) {
    console.error('Error loading photos:', error)
  }
}

onMounted(async () => {
  liveClockTimer = setInterval(() => {
    nowMs.value = Date.now()
  }, 1000)
  requestAnimationFrame(() => {
    ringReady.value = true
  })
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
      <section v-tilt="3" class="pd-cell pd-hero">
        <div class="bg ph">
          <img
            v-if="heroSrc && !heroIsVideo"
            :src="heroSrc"
            :srcset="heroSrcset"
            sizes="(max-width: 767px) 84vw, 42vw"
            alt="最近回忆"
            fetchpriority="high"
          />
          <video v-else-if="heroSrc" :src="heroSrc" muted loop playsinline autoplay></video>
        </div>
        <div class="ov">
          <p class="romance-kicker">相恋天数</p>
          <div class="big">{{ loveDays }}<small> 天</small></div>
          <button type="button" class="live-timer-pill" :title="showHeartbeatMode ? '点击切回实时跳秒' : '点击查看累计小时与心跳'" @click="toggleLoveCounter">
            <span class="live-dot" aria-hidden="true"></span>
            <span>{{ showHeartbeatMode ? liveDuration.alt : liveDuration.hms }}</span>
          </button>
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
      <section v-tilt="4" class="pd-cell pd-cd">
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

      <!-- 里程碑圆环（点击燃放庆祝礼花） -->
      <section
        v-tilt="4"
        class="pd-cell pd-mile is-interactive"
        role="button"
        tabindex="0"
        title="点击放礼花提前庆祝"
        @click="celebrateMilestone"
        @keydown.enter="celebrateMilestone($event as unknown as MouseEvent)"
      >
        <h5>里程碑</h5>
        <div class="pd-ring">
          <svg width="118" height="118" viewBox="0 0 118 118" aria-hidden="true">
            <circle cx="59" cy="59" r="50" fill="none" stroke="var(--line)" stroke-width="8" />
            <circle
              class="pd-ring-arc"
              cx="59" cy="59" r="50" fill="none" stroke="url(#pd-ring-gradient)"
              stroke-width="8" stroke-linecap="round"
              :stroke-dasharray="circumference" :stroke-dashoffset="ringOffset"
            />
            <defs>
              <linearGradient id="pd-ring-gradient" x1="0" y1="0" x2="1" y2="1">
                <stop offset="0" stop-color="var(--rose)" />
                <stop offset="1" stop-color="var(--gold)" />
              </linearGradient>
            </defs>
          </svg>
          <div class="in">
            <b>{{ Math.round(century?.progress || 0) }}%</b>
            <span>{{ century ? `通往第 ${century.targetDays} 天` : '下一座里程碑' }}</span>
          </div>
        </div>
        <p v-if="century" class="pd-mile-note">还有 {{ century.remaining }} 天 · 点击放礼花 ✨</p>
      </section>

      <!-- 最近照片 -->
      <section v-tilt="4" class="pd-cell pd-photos">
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

      <!-- 心情分布（点击筛选对应心情日记） -->
      <section v-tilt="4" class="pd-cell pd-mood">
        <h5>心情分布</h5>
        <div v-if="moodStats.length" class="pd-bars">
          <button
            v-for="item in moodStats"
            :key="item.mood"
            type="button"
            class="pd-bar pd-bar-btn"
            :title="`查看「${item.label}」心情的日记`"
            @click="openMoodFilter(item.mood)"
          >
            <span>{{ item.emoji }} {{ item.label }}</span>
            <span class="track"><i :style="{ width: item.percent + '%', background: item.color }"></i></span>
            <span class="v">{{ item.count }}</span>
          </button>
        </div>
        <div v-else class="pd-empty small">
          <Heart :size="20" />
          <span>写几篇日记，就能看到心情曲线</span>
        </div>
      </section>

      <!-- 最近日记 -->
      <section v-tilt="3" class="pd-cell pd-diary">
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

      <!-- 3D 翻转情话盲盒 -->
      <section
        v-tilt="4"
        class="pd-cell pd-quote is-interactive"
        role="button"
        tabindex="0"
        aria-label="翻一张情话"
        @click="flipQuote"
        @keydown.enter="flipQuote($event as unknown as MouseEvent)"
      >
        <div class="pd-quote-inner" :class="{ flipping: quoteFlipping }">
          <p>「 {{ currentQuoteLines[0] }}<br />{{ currentQuoteLines[1] }} 」</p>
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
  background: linear-gradient(90deg, var(--shimmer-from) 0%, var(--shimmer-mid) 48%, var(--shimmer-from) 100%);
  background-size: 220% 100%;
  animation: sk-shimmer 1.7s linear infinite;
}
.sk-kicker { width: 84px; height: 9px; }
.sk-title { width: 64px; height: 10px; margin-bottom: 0.2rem; }
.sk-big { width: 150px; height: 44px; border-radius: var(--radius-sm); margin: 0.2rem 0 0.45rem; }
.sk-meta { width: 72%; height: 11px; }
.sk-meta.short { width: 46%; }
.sk-actions { display: flex; gap: var(--space-2); margin-top: var(--space-3); }
.sk-pill { width: 106px; height: 38px; border-radius: var(--radius-sm); }
.sk-pill.ghost { width: 118px; opacity: 0.6; }
.sk-ring { width: 112px; height: 112px; border-radius: 50%; align-self: center; margin: 0.2rem 0; }
.sk-thumbs { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: var(--space-2); }
.sk-thumbs span { aspect-ratio: 1; border-radius: var(--radius-sm); }
.sk-row { display: flex; align-items: center; gap: var(--space-3); padding: 0.35rem 0; }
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
@media (max-width: 1199px) {
  .pd-skeleton { grid-template-columns: repeat(6, minmax(0, 1fr)); }
  .sk-hero { grid-column: span 6; }
  .sk-cd, .sk-mile, .sk-photos { grid-column: span 3; }
  .sk-diary, .sk-quote { grid-column: span 6; }
}
@media (max-width: 599px) {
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
  gap: clamp(var(--space-3), 1.3vw, var(--space-4));
}
.pd-cell {
  position: relative;
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: var(--radius-md);
  background: var(--surface-lowest);
  box-shadow: var(--shadow-sm);
  transition:
    border-color var(--dur-base) var(--ease-out),
    transform var(--dur-base) var(--ease-out),
    box-shadow var(--dur-base) var(--ease-out),
    background-color var(--dur-base) var(--ease-out);
}
[data-theme='dark'] .pd-cell {
  background: var(--panel);
}
.pd-cell:hover {
  border-color: var(--line-strong);
  transform: translateY(-2px);
  box-shadow: var(--shadow-md);
}

@supports (animation-timeline: view()) {
  @media (prefers-reduced-motion: no-preference) {
    .pd-grid > .pd-cell {
      animation: pd-rise linear;
      animation-timeline: view();
      animation-range: entry 0% cover 32%;
    }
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
  margin: 0 0 var(--space-3);
  font-size: var(--text-xs);
  font-weight: 600;
  letter-spacing: 0.06em;
  text-transform: uppercase;
  color: var(--ink-muted);
}
.pd-cell-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--space-2);
}
.pd-cell-head h5 { margin-bottom: var(--space-3); }
.view-all {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
  white-space: nowrap;
  color: var(--gold);
  font-size: var(--text-xs);
  font-weight: 600;
  transition: color var(--dur-base) var(--ease-out);
}
.view-all:hover { color: var(--rose-bright); }

/* 主格（底部压深暗渐变保护文字，确保深浅主题下图片上文字都清晰） */
.pd-hero {
  grid-column: span 6;
  grid-row: span 2;
  min-height: 360px;
  display: flex;
  align-items: flex-end;
  border-radius: var(--radius-lg);
  border-color: var(--line);
}
.pd-hero:hover { transform: translateY(-2px); }
.pd-hero .bg { position: absolute; inset: 0; background: var(--surface-container); }
.pd-hero .bg img,
.pd-hero .bg video { width: 100%; height: 100%; object-fit: cover; }
.pd-hero .ov {
  position: relative;
  z-index: 2;
  width: 100%;
  padding: var(--space-6);
  background: linear-gradient(180deg, transparent, rgba(0, 0, 0, 0.52) 38%, rgba(0, 0, 0, 0.84));
}
.pd-hero .romance-kicker {
  color: #f3d4a4;
  text-shadow: 0 1px 8px rgba(0, 0, 0, 0.65);
}
.pd-hero .romance-kicker::before {
  background: #f3d4a4;
}
.pd-hero .big {
  font-family: var(--font-num);
  font-size: clamp(2.4rem, 4vw, 3.6rem);
  font-weight: 600;
  line-height: 1;
  letter-spacing: -0.03em;
  color: #ffffff;
  margin: var(--space-2) 0 var(--space-1);
  font-variant-numeric: tabular-nums lining-nums;
}
.pd-hero .big small {
  font-size: 0.38em;
  color: #f3d4a4;
  font-family: var(--font-sans);
  font-weight: 500;
  letter-spacing: 0;
  margin-left: 4px;
}
.pd-hero .s {
  margin: 0 0 var(--space-4);
  color: rgba(255, 255, 255, 0.82);
  font-size: var(--text-sm);
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-1) var(--space-4);
}
.pd-hero .acts { display: flex; flex-wrap: wrap; gap: var(--space-2); }
.pd-hero .acts .btn-primary,
.pd-hero .acts .btn-secondary { min-height: 40px; padding: var(--space-2) var(--space-4); font-size: var(--text-xs); }
.pd-hero .acts .btn-secondary {
  color: #ffffff;
  border-color: rgba(255, 255, 255, 0.28);
  background: rgba(255, 255, 255, 0.16);
  backdrop-filter: blur(12px);
}
.pd-hero .acts .btn-secondary:hover {
  background: rgba(255, 255, 255, 0.26);
  border-color: rgba(255, 255, 255, 0.48);
  color: #ffffff;
}

/* 倒计时 */
.pd-cd { grid-column: span 3; padding: var(--space-4) var(--space-5); }
.pd-cdrow {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--space-2);
  padding: var(--space-2) 0;
  border-top: 1px solid var(--line-subtle);
  font-size: var(--text-sm);
}
.pd-cdrows .pd-cdrow:first-child { border-top: 0; }
.pd-cdrow .d { color: var(--ink-soft); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.pd-cdrow .d span { display: block; color: var(--ink-muted); font-size: var(--text-xs); margin-top: 2px; }
.pd-cdrow .n { font-family: var(--font-num); font-size: 1.4rem; letter-spacing: -0.02em; color: var(--rose); flex: 0 0 auto; font-variant-numeric: tabular-nums lining-nums; font-weight: 600; }
.pd-cdrow .n small { font-size: var(--text-xs); color: var(--ink-muted); font-family: var(--font-sans); margin-left: 2px; font-weight: 400; }

/* 里程碑 */
.pd-mile { grid-column: span 3; padding: var(--space-4) var(--space-5); display: grid; place-items: center; text-align: center; }
.pd-mile h5 { grid-column: 1; align-self: start; justify-self: start; }
.pd-ring { position: relative; width: 118px; height: 118px; }
.pd-ring svg { transform: rotate(-90deg); }
.pd-ring-arc { transition: stroke-dashoffset 960ms var(--ease-out); }
.pd-ring .in { position: absolute; inset: 0; display: grid; place-content: center; text-align: center; }
.pd-ring .in b { font-family: var(--font-num); font-size: 1.75rem; letter-spacing: -0.03em; color: var(--ink); line-height: 1; font-variant-numeric: tabular-nums lining-nums; font-weight: 600; }
.pd-ring .in span { font-size: 0.68rem; color: var(--ink-muted); margin-top: var(--space-1); }
.pd-mile-note { grid-column: 1; margin: var(--space-2) 0 0; color: var(--ink-muted); font-size: var(--text-xs); }

.is-interactive {
  cursor: pointer;
}

.is-interactive:focus-visible {
  outline: 2px solid var(--rose);
  outline-offset: 2px;
}

.live-timer-pill {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-height: 36px;
  margin: var(--space-2) 0 var(--space-1);
  padding: 6px 14px;
  border: 1px solid rgba(255, 255, 255, 0.24);
  border-radius: var(--radius-pill);
  color: #ffffff;
  background: rgba(255, 255, 255, 0.14);
  backdrop-filter: blur(12px);
  font-family: var(--font-num);
  font-size: var(--text-xs);
  font-weight: 600;
  font-variant-numeric: tabular-nums lining-nums;
  cursor: pointer;
  transition: background-color var(--dur-fast) var(--ease-out), transform var(--dur-fast) var(--ease-out);
}

.live-timer-pill:hover {
  background: rgba(255, 255, 255, 0.24);
  transform: translateY(-1px);
}

.live-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #f497b8;
  box-shadow: 0 0 8px #f497b8;
  animation: live-pulse 1.8s ease-in-out infinite;
}

@keyframes live-pulse {
  0%, 100% { opacity: 0.55; transform: scale(0.9); }
  50% { opacity: 1; transform: scale(1.25); }
}

/* 最近照片 */
.pd-photos { grid-column: span 3; padding: var(--space-4) var(--space-5); }
.pd-thumbs { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: var(--space-2); }
.pd-thumbs .t { aspect-ratio: 1; border-radius: var(--radius-sm); overflow: hidden; border: 1px solid var(--line-subtle); background: var(--surface-container); }

/* 心情 */
.pd-mood { grid-column: span 3; padding: var(--space-4) var(--space-5); }
.pd-bars { display: grid; gap: var(--space-1); }
.pd-bar {
  display: grid;
  grid-template-columns: 4.6em minmax(0, 1fr) 1.6em;
  align-items: center;
  gap: var(--space-2);
  font-size: var(--text-xs);
  color: var(--ink-soft);
}
.pd-bar-btn {
  width: 100%;
  min-height: 36px;
  padding: 4px 6px;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  text-align: left;
  transition: background-color var(--dur-fast) var(--ease-out), color var(--dur-fast) var(--ease-out);
}
.pd-bar-btn:hover {
  background: var(--surface-container);
  color: var(--ink);
}
.pd-bar .track { height: 7px; border-radius: var(--radius-pill); background: var(--surface-container); overflow: hidden; }
.pd-bar .track i { display: block; height: 100%; border-radius: var(--radius-pill); background: var(--rose); transition: width 700ms var(--ease-out); }
.pd-bar .v { text-align: right; color: var(--ink-muted); font-family: var(--font-num); font-variant-numeric: tabular-nums lining-nums; }

/* 日记列表 */
.pd-diary { grid-column: span 7; padding: var(--space-4) var(--space-5); }
.pd-drow {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  padding: var(--space-2) 0;
  border-top: 1px solid var(--line-subtle);
}
.pd-drows .pd-drow:first-child { border-top: 0; padding-top: 0.15rem; }
.pd-drow .t { width: 52px; height: 40px; border-radius: var(--radius-sm); overflow: hidden; flex: 0 0 auto; background: var(--surface-container); }
.pd-drow h6 {
  margin: 0;
  min-width: 0;
  font-size: var(--text-sm);
  font-weight: 600;
  color: var(--ink);
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.pd-drow .m {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: var(--space-2);
  color: var(--ink-muted);
  font-size: var(--text-xs);
  white-space: nowrap;
}

/* 金句盲盒 */
.pd-quote { grid-column: span 5; padding: var(--space-5); display: grid; place-items: center; text-align: center; perspective: 900px; }
.pd-quote-inner {
  transition: transform 280ms var(--ease-out), opacity 220ms var(--ease-out);
  transform-style: preserve-3d;
}
.pd-quote-inner.flipping {
  opacity: 0;
  transform: rotateY(75deg) scale(0.96);
}
.pd-quote p { margin: 0; font-family: var(--font-serif); color: var(--gold); font-size: 1.08rem; line-height: 1.9; }
.pd-quote .by { margin-top: var(--space-2); color: var(--ink-muted); font-size: var(--text-xs); letter-spacing: 0.16em; }

.pd-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--space-2);
  min-height: 120px;
  color: var(--ink-muted);
  font-size: var(--text-sm);
  text-align: center;
}
.pd-empty.small { min-height: 100px; }
.pd-empty svg { color: var(--gold); }
.pd-empty .btn-primary { min-height: 38px; font-size: var(--text-xs); }

/* M3 Expanded/Medium：12 列收为 6 列 */
@media (max-width: 1199px) {
  .pd-grid { grid-template-columns: repeat(6, minmax(0, 1fr)); }
  .pd-hero { grid-column: span 6; min-height: 300px; }
  .pd-cd, .pd-mile, .pd-photos, .pd-mood { grid-column: span 3; }
  .pd-diary, .pd-quote { grid-column: span 6; }
}

/* M3 Compact：单列并按阅读优先级重排 */
@media (max-width: 599px) {
  .pd-head { align-items: stretch; flex-direction: column; gap: var(--space-2); }
  .pd-grid { grid-template-columns: minmax(0, 1fr); }
  .pd-hero { grid-column: 1; min-height: 280px; }
  .pd-mile { order: 1; }
  .pd-cd { order: 2; }
  .pd-diary { order: 3; }
  .pd-photos { order: 4; }
  .pd-mood { order: 5; }
  .pd-quote { order: 6; }
  .pd-cd, .pd-mile, .pd-photos, .pd-mood, .pd-diary, .pd-quote { grid-column: 1; }
  .pd-hero .ov { padding: var(--space-4); }
}
</style>
