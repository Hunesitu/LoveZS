<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import dayjs from 'dayjs'
import {
  Bot,
  Check,
  Flame,
  Hourglass,
  Loader2,
  RotateCcw,
  Shuffle,
  Swords,
  Trophy,
  Users,
} from 'lucide-vue-next'
import {
  cancelRoom,
  getCurrentRoom,
  getGameStats,
  getRoom,
  matchPvp,
  startPve,
  submitGuess,
  submitSecret,
  type GameDifficulty,
  type GameRoomData,
  type GameStats,
} from '@/api/games'
import { useUiStore } from '@/stores/ui'
import { emitFx } from '@/utils/fxBus'
import { playCelebrate, playGameBoom, playGameHit } from '@/utils/sound'

const uiStore = useUiStore()

const DIFFICULTY_OPTIONS: Array<{
  value: GameDifficulty
  label: string
  desc: string
}> = [
  { value: 'easy', label: '简单', desc: '电脑常常走神乱猜' },
  { value: 'normal', label: '普通', desc: '偶尔失手，通常 10 轮' },
  { value: 'hard', label: '困难', desc: '每步都算，约 9 轮' },
]

const DIFFICULTY_LABEL: Record<GameDifficulty, string> = {
  easy: '简单',
  normal: '普通',
  hard: '困难',
}

const room = ref<GameRoomData | null>(null)
const resumeRoom = ref<GameRoomData | null>(null)
const stats = ref<GameStats | null>(null)
const loading = ref(true)
const busy = ref(false)
const pveSetup = ref(false)
const difficulty = ref<GameDifficulty>('normal')
const secretInput = ref('')
const guessInput = ref('')
const tick = ref(Date.now())
const feedback = ref<{ hits: number; guess: string; key: number } | null>(null)
const oppFeedback = ref<{ hits: number; guess: string; hint: string; key: number } | null>(null)
const isShaking = ref(false)

let pollTimer: number | null = null
let clockTimer: number | null = null
let feedbackTimer: number | null = null
let oppFeedbackTimer: number | null = null
let shakeTimer: number | null = null

const triggerShake = () => {
  isShaking.value = false
  requestAnimationFrame(() => {
    isShaking.value = true
    if (shakeTimer !== null) window.clearTimeout(shakeTimer)
    shakeTimer = window.setTimeout(() => {
      isShaking.value = false
    }, 380)
  })
}

const triggerResultFx = (won: boolean) => {
  const cx = window.innerWidth / 2
  const cy = window.innerHeight * 0.42
  if (won) {
    emitFx({ type: 'fireworks', x: cx, y: cy, count: 48 })
    emitFx({ type: 'confetti', x: cx, y: cy + 40, count: 56 })
    playCelebrate()
  } else {
    triggerShake()
    emitFx({ type: 'explosion', x: cx, y: cy })
    playGameBoom()
  }
}

const screen = computed(() => {
  if (!room.value) return pveSetup.value ? 'pve-setup' : 'lobby'
  if (room.value.status === 'waiting') return 'waiting'
  if (room.value.status === 'setup') return 'setup'
  if (room.value.status === 'playing') return 'playing'
  if (room.value.status === 'finished') return 'finished'
  return 'lobby'
})

const isPve = computed(() => room.value?.mode === 'pve')
const opponentName = computed(() => room.value?.opponent?.username || '对手')

const myGuesses = computed(() => (room.value?.guesses || []).filter((item) => item.is_mine).slice().reverse())
const opponentGuesses = computed(() =>
  (room.value?.guesses || []).filter((item) => !item.is_mine).slice().reverse(),
)

const elapsed = computed(() => {
  if (!room.value?.started_at) return '0:00'
  const start = new Date(room.value.started_at).getTime()
  const end = room.value.finished_at ? new Date(room.value.finished_at).getTime() : tick.value
  const seconds = Math.max(0, Math.floor((end - start) / 1000))
  const minutes = Math.floor(seconds / 60)
  return `${minutes}:${String(seconds % 60).padStart(2, '0')}`
})

const canGuess = computed(() => room.value?.status === 'playing' && room.value?.my_turn)

const isValidSecret = (value: string) => /^\d{4}$/.test(value)

const formatDate = (value: string | null) => {
  if (!value) return ''
  const date = dayjs(value)
  if (!date.isValid()) return ''
  const today = dayjs()
  if (date.isSame(today, 'day')) return '今天'
  if (date.isSame(today.subtract(1, 'day'), 'day')) return '昨天'
  // 跨年时才带上年份，其余只显示日期
  return date.isSame(today, 'year') ? date.format('M月D日') : date.format('YYYY年M月D日')
}

// ========================================
// 轮询
// ========================================

const stopPolling = () => {
  if (pollTimer !== null) {
    window.clearInterval(pollTimer)
    pollTimer = null
  }
}

const showOppFeedback = (hits: number, guess: string, hint = '') => {
  oppFeedback.value = { hits, guess, hint, key: Date.now() }
  if (oppFeedbackTimer !== null) window.clearTimeout(oppFeedbackTimer)
  oppFeedbackTimer = window.setTimeout(() => {
    oppFeedback.value = null
  }, hint ? 3200 : 2600)
}

/**
 * 统一更新对局数据：如果是同一局、且对手新增了猜测，就弹一条「对方猜对几个」。
 */
const applyRoom = (next: GameRoomData) => {
  const previous = room.value
  const sameRoom = previous?.id === next.id
  const prevStatus = previous?.status
  const prevOppCount = previous?.opponent_guess_count ?? 0

  room.value = next

  if (sameRoom && next.opponent_guess_count > prevOppCount) {
    const latestOpp = [...next.guesses].reverse().find((item) => !item.is_mine)
    if (latestOpp) showOppFeedback(latestOpp.hits, latestOpp.guess, latestOpp.hint)
  }

  if (sameRoom && prevStatus !== 'finished' && next.status === 'finished' && next.result) {
    triggerResultFx(!!next.result.i_won)
  }
}

const refreshRoom = async () => {
  if (!room.value) return
  try {
    const { room: latest } = await getRoom(room.value.id)
    applyRoom(latest)
    if (latest.status === 'finished' || latest.status === 'cancelled') {
      stopPolling()
      if (latest.status === 'cancelled') {
        room.value = null
        uiStore.showToast('对局已结束', 'info')
      } else {
        loadStats()
      }
    }
  } catch (error) {
    console.warn('刷新对局失败', error)
  }
}

const startPolling = () => {
  stopPolling()
  pollTimer = window.setInterval(refreshRoom, 2000)
}

// ========================================
// 数据
// ========================================

const loadStats = async () => {
  try {
    stats.value = await getGameStats()
  } catch (error) {
    console.warn('加载战绩失败', error)
  }
}

const boot = async () => {
  loading.value = true
  try {
    const { room: current } = await getCurrentRoom()
    // 默认停在选玩法的大厅；有未结束的对局时给一张「继续」卡片，而不是直接把人拽进对局
    resumeRoom.value = current && current.status !== 'finished' ? current : null
  } catch (error) {
    console.warn('加载对局失败', error)
  } finally {
    loading.value = false
    loadStats()
  }
}

const continueRoom = () => {
  if (!resumeRoom.value) return
  room.value = resumeRoom.value
  resumeRoom.value = null
  if (room.value.status === 'playing' || room.value.status === 'waiting' || room.value.status === 'setup') {
    startPolling()
  }
}

const abandonResumeRoom = async () => {
  if (!resumeRoom.value) return
  const target = resumeRoom.value
  const ok = target.status === 'playing'
    ? window.confirm('这局还没打完，放弃会判你认输，确定吗？')
    : true
  if (!ok) return
  busy.value = true
  try {
    await cancelRoom(target.id)
  } catch (error) {
    console.warn('放弃对局失败', error)
  } finally {
    busy.value = false
    resumeRoom.value = null
    loadStats()
  }
}

// ========================================
// 操作
// ========================================

const randomSecret = () => {
  secretInput.value = String(Math.floor(Math.random() * 10000)).padStart(4, '0')
}

const beginPve = async () => {
  if (busy.value) return
  const secret = secretInput.value.trim()
  if (!isValidSecret(secret)) {
    uiStore.showToast('请输入 4 位数字（0000-9999）', 'warning')
    return
  }
  busy.value = true
  try {
    const { room: created } = await startPve(secret, difficulty.value)
    room.value = created
    pveSetup.value = false
    secretInput.value = ''
    startPolling()
    uiStore.showToast(`开局！${DIFFICULTY_LABEL[difficulty.value]}难度，先猜电脑的数字`, 'success')
  } catch (error: any) {
    uiStore.showToast(error?.response?.data?.message || '开局失败，请重试', 'error')
  } finally {
    busy.value = false
  }
}

const findOpponent = async () => {
  if (busy.value) return
  busy.value = true
  try {
    const { room: matchedRoom, matched } = await matchPvp()
    room.value = matchedRoom
    startPolling()
    uiStore.showToast(matched ? '匹配成功，设置你的数字' : '已进入匹配队列，等待对手…', 'success')
  } catch (error: any) {
    uiStore.showToast(error?.response?.data?.message || '匹配失败，请重试', 'error')
  } finally {
    busy.value = false
  }
}

const confirmSecret = async () => {
  if (busy.value || !room.value) return
  const secret = secretInput.value.trim()
  if (!isValidSecret(secret)) {
    uiStore.showToast('请输入 4 位数字（0000-9999）', 'warning')
    return
  }
  busy.value = true
  try {
    const { room: updated } = await submitSecret(room.value.id, secret)
    room.value = updated
    secretInput.value = ''
    if (updated.status === 'playing') {
      uiStore.showToast('双方已就位，开始猜！', 'success')
      startPolling()
    } else {
      uiStore.showToast('已出题，等待对手设置数字…', 'success')
    }
  } catch (error: any) {
    uiStore.showToast(error?.response?.data?.message || '设置失败，请重试', 'error')
  } finally {
    busy.value = false
  }
}

const showFeedback = (hits: number, guess: string) => {
  feedback.value = { hits, guess, key: Date.now() }
  if (feedbackTimer !== null) window.clearTimeout(feedbackTimer)
  feedbackTimer = window.setTimeout(() => {
    feedback.value = null
  }, hits === 4 ? 1800 : 1400)
}

const sendGuess = async () => {
  if (busy.value || !room.value) return
  const guess = guessInput.value.trim()
  if (!isValidSecret(guess)) {
    uiStore.showToast('请输入 4 位数字（0000-9999）', 'warning')
    return
  }
  busy.value = true
  try {
    const { room: updated, results } = await submitGuess(room.value.id, guess)
    applyRoom(updated)
    guessInput.value = ''

    const mine = results.find((item) => item.side === updated.my_side) || { side: updated.my_side, guess, hits: 0 }
    showFeedback(mine.hits, mine.guess)

    if (updated.status === 'finished') {
      stopPolling()
      loadStats()
      uiStore.showToast(updated.result?.i_won ? '你赢了！' : '这局输了，再来一局？', updated.result?.i_won ? 'success' : 'warning')
    } else if (mine.hits === 0) {
      triggerShake()
      playGameBoom()
    } else {
      playGameHit(mine.hits)
      emitFx({ type: 'ripple', x: window.innerWidth / 2, y: window.innerHeight * 0.45 })
    }
  } catch (error: any) {
    uiStore.showToast(error?.response?.data?.message || '出错了，请重试', 'error')
  } finally {
    busy.value = false
  }
}

const leaveRoom = async (resign = true) => {
  const current = room.value
  if (!current) return
  if (resign && current.status === 'playing') {
    const ok = window.confirm('对局还没结束，退出将视为认输，确定吗？')
    if (!ok) return
  }
  busy.value = true
  try {
    if (['waiting', 'setup', 'playing'].includes(current.status)) {
      await cancelRoom(current.id)
    }
  } catch (error) {
    console.warn('退出对局失败', error)
  } finally {
    busy.value = false
    stopPolling()
    room.value = null
    pveSetup.value = false
    secretInput.value = ''
    guessInput.value = ''
    loadStats()
  }
}

const backToLobby = () => {
  stopPolling()
  room.value = null
  pveSetup.value = false
  guessInput.value = ''
  loadStats()
}

const openPveSetup = () => {
  pveSetup.value = true
  secretInput.value = ''
}

const playAgain = () => {
  const mode = room.value?.mode
  stopPolling()
  room.value = null
  guessInput.value = ''
  secretInput.value = ''
  loadStats()
  if (mode === 'pvp') {
    findOpponent()
  } else {
    pveSetup.value = true
  }
}

// ========================================
// 生命周期
// ========================================

onMounted(() => {
  boot()
  clockTimer = window.setInterval(() => {
    tick.value = Date.now()
  }, 1000)
})

onUnmounted(() => {
  stopPolling()
  if (clockTimer !== null) window.clearInterval(clockTimer)
  if (feedbackTimer !== null) window.clearTimeout(feedbackTimer)
  if (oppFeedbackTimer !== null) window.clearTimeout(oppFeedbackTimer)
  if (shakeTimer !== null) window.clearTimeout(shakeTimer)
})
</script>

<template>
  <div class="games-page" :class="{ 'games-shake': isShaking }">
    <div v-if="loading" class="loading-state">
      <Loader2 :size="26" class="spin" />
      <span>加载中…</span>
    </div>

    <!-- ================= 大厅 ================= -->
    <template v-else-if="screen === 'lobby'">
      <header class="hero">
        <p class="eyebrow"><Flame :size="14" /> MINI GAME</p>
        <h1>数字炸弹</h1>
        <p class="lede">
          各自想一个 4 位数，轮流猜对方的数字。每次只告诉你“位置和数字都对的有几个”，
          先猜中 4 个的人赢。
        </p>
      </header>

      <section v-if="resumeRoom" class="resume-card">
        <div class="resume-info">
          <span class="resume-tag">{{ resumeRoom.mode === 'pve' ? '人机对战' : '玩家对战' }}</span>
          <span class="resume-text">
            你有一局还没结束：对手 {{ resumeRoom.opponent?.username || '电脑' }}，已猜 {{ resumeRoom.my_guess_count }} 次
          </span>
        </div>
        <div class="resume-actions">
          <button class="primary-btn" type="button" :disabled="busy" @click="continueRoom">继续这局</button>
          <button class="link-btn" type="button" :disabled="busy" @click="abandonResumeRoom">放弃并重开</button>
        </div>
      </section>

      <div class="lobby-head">
        <h2>选择玩法</h2>
        <p>第一次玩？人机对战可以先熟悉规则，玩家对战需要另一个人同时在线。</p>
      </div>

      <div class="mode-grid">
        <button class="mode-card pve" type="button" :disabled="busy || !!resumeRoom" @click="openPveSetup">
          <span class="mode-icon"><Bot :size="22" /></span>
          <span class="mode-title">人机对战</span>
          <span class="mode-desc">你出一个数，电脑也出一个数，轮流猜，先猜中者胜。</span>
          <span class="mode-cta">开始 <Swords :size="14" /></span>
        </button>

        <button class="mode-card pvp" type="button" :disabled="busy || !!resumeRoom" @click="findOpponent">
          <span class="mode-icon"><Users :size="22" /></span>
          <span class="mode-title">玩家对战</span>
          <span class="mode-desc">匹配另一位在线玩家，各自出题互相猜，先猜中者胜。</span>
          <span class="mode-cta">匹配 <Loader2 v-if="busy" :size="14" class="spin" /><Users v-else :size="14" /></span>
        </button>
      </div>

      <p v-if="resumeRoom" class="resume-hint">先继续或放弃上面那局，才能开新的一局。</p>

      <section v-if="stats" class="stats-panel">
        <div class="stat-card">
          <span class="stat-label"><Bot :size="14" /> 人机</span>
          <span class="stat-value">{{ stats.pve.wins }}<em>胜</em> {{ stats.pve.losses }}<em>负</em></span>
          <span class="stat-sub">共 {{ stats.pve.total }} 局<template v-if="stats.pve.best_guesses"> · 最好 {{ stats.pve.best_guesses }} 次猜中</template></span>
        </div>
        <div class="stat-card">
          <span class="stat-label"><Users :size="14" /> 玩家对战</span>
          <span class="stat-value">{{ stats.pvp.wins }}<em>胜</em> {{ stats.pvp.losses }}<em>负</em></span>
          <span class="stat-sub">共 {{ stats.pvp.total }} 局<template v-if="stats.pvp.best_guesses"> · 最好 {{ stats.pvp.best_guesses }} 次猜中</template></span>
        </div>
      </section>

      <section v-if="stats && stats.recent.length" class="recent-panel">
        <h2><Trophy :size="16" /> 最近对局</h2>
        <ul>
          <li v-for="item in stats.recent" :key="item.id">
            <span class="recent-mode">{{ item.mode === 'pve' ? '人机' : '对战' }}</span>
            <span class="recent-opponent">vs {{ item.opponent }}</span>
            <span class="recent-date">{{ formatDate(item.finished_at) }}</span>
            <span class="recent-result" :class="item.i_won ? 'win' : 'lose'">{{ item.i_won ? '胜' : '负' }}</span>
            <span class="recent-guesses">{{ item.my_guesses }} 次</span>
          </li>
        </ul>
      </section>
    </template>

    <!-- ================= 人机：设置数字 ================= -->
    <template v-else-if="screen === 'pve-setup'">
      <div class="screen-bar">
        <button class="link-btn" type="button" @click="backToLobby">← 玩法选择</button>
        <span class="mode-tag">人机对战</span>
      </div>
      <section v-tilt="3" class="panel setup-panel">
        <h1>出个题</h1>
        <p class="panel-sub">想一个 4 位数字（0000–9999，可以以 0 开头），让电脑来猜。别告诉它。</p>

        <div class="difficulty-row" role="radiogroup" aria-label="电脑难度">
          <button
            v-for="item in DIFFICULTY_OPTIONS"
            :key="item.value"
            type="button"
            class="difficulty-option"
            :class="{ active: difficulty === item.value }"
            role="radio"
            :aria-checked="difficulty === item.value"
            @click="difficulty = item.value"
          >
            <span class="difficulty-name">{{ item.label }}</span>
            <span class="difficulty-desc">{{ item.desc }}</span>
          </button>
        </div>

        <div class="secret-row">
          <input
            v-model="secretInput"
            class="secret-input"
            type="text"
            inputmode="numeric"
            maxlength="4"
            placeholder="0000"
            @keyup.enter="beginPve"
          />
          <button class="ghost-btn" type="button" @click="randomSecret"><Shuffle :size="15" /> 随机一个</button>
        </div>

        <button class="primary-btn" type="button" :disabled="busy" @click="beginPve">
          <Loader2 v-if="busy" :size="16" class="spin" />
          <span>{{ busy ? '开局中…' : '开始对战' }}</span>
        </button>
        <button class="link-btn" type="button" @click="backToLobby">返回大厅</button>
      </section>
    </template>

    <!-- ================= 等待匹配 ================= -->
    <template v-else-if="screen === 'waiting'">
      <section v-tilt="3" class="panel waiting-panel">
        <div class="radar">
          <span class="pulse" />
          <Hourglass :size="30" />
        </div>
        <h1>正在寻找对手…</h1>
        <p class="panel-sub">另一位在线玩家点击“玩家对战”时就会和你匹配上。</p>
        <button class="ghost-btn" type="button" :disabled="busy" @click="leaveRoom(false)">取消匹配</button>
      </section>
    </template>

    <!-- ================= 玩家对战：设置数字 ================= -->
    <template v-else-if="screen === 'setup'">
      <div class="screen-bar">
        <button class="link-btn" type="button" @click="leaveRoom(false)">← 玩法选择</button>
        <span class="mode-tag">玩家对战</span>
      </div>

      <section v-tilt="3" class="panel setup-panel">
        <p class="match-badge"><Check :size="14" /> 已匹配到 {{ opponentName }}</p>
        <h1>想一个数字</h1>
        <p class="panel-sub">你和对手各想一个 4 位数，互相来猜。双方都出好题后自动开始。</p>

        <div v-if="room?.my_secret_set" class="waiting-hint">
          <Loader2 :size="16" class="spin" />
          你的数字是 <strong>{{ room.my_secret }}</strong>，等待 {{ opponentName }} 出题…
        </div>

        <template v-else>
          <div class="secret-row">
            <input
              v-model="secretInput"
              class="secret-input"
              type="text"
              inputmode="numeric"
              maxlength="4"
              placeholder="0000"
              @keyup.enter="confirmSecret"
            />
            <button class="ghost-btn" type="button" @click="randomSecret"><Shuffle :size="15" /> 随机一个</button>
          </div>
          <button class="primary-btn" type="button" :disabled="busy" @click="confirmSecret">
            <Loader2 v-if="busy" :size="16" class="spin" />
            <span>{{ busy ? '提交中…' : '就是这个数' }}</span>
          </button>
        </template>
      </section>
    </template>

    <!-- ================= 对局中 ================= -->
    <template v-else-if="screen === 'playing' && room">
      <div class="screen-bar">
        <button class="link-btn" type="button" @click="leaveRoom(true)">← 玩法选择</button>
        <span class="mode-tag">
          {{ isPve ? `人机对战 · ${DIFFICULTY_LABEL[room.difficulty]}` : '玩家对战' }}
        </span>
      </div>

      <section class="game-head">
        <div class="player-card me" :class="{ active: room.my_turn }">
          <span class="player-role">你</span>
          <span class="player-name">{{ room.me.username }}</span>
          <span class="player-count">{{ room.my_guess_count }} 次</span>
        </div>
        <div class="versus">
          <Swords :size="18" />
          <span>{{ elapsed }}</span>
        </div>
        <div class="player-card opponent" :class="{ active: !room.my_turn }">
          <span class="player-role">{{ isPve ? '电脑' : '对手' }}</span>
          <span class="player-name">{{ opponentName }}</span>
          <span class="player-count">{{ room.opponent_guess_count }} 次</span>
        </div>
      </section>

      <p class="turn-banner" :class="{ mine: room.my_turn }">
        <template v-if="room.my_turn">轮到你猜 {{ opponentName }} 的数字</template>
        <template v-else>等待 {{ opponentName }} 出招…</template>
      </p>

      <div class="secret-reminder">
        你的数字：<strong>{{ room.my_secret }}</strong>
      </div>

      <form class="guess-form" @submit.prevent="sendGuess">
        <input
          v-model="guessInput"
          class="guess-input"
          type="text"
          inputmode="numeric"
          maxlength="4"
          placeholder="输入 4 位数"
          :disabled="!canGuess || busy"
        />
        <button class="primary-btn" type="submit" :disabled="!canGuess || busy">
          <Loader2 v-if="busy" :size="16" class="spin" />
          <span v-else>猜</span>
        </button>
      </form>

      <div class="boards">
        <section class="board">
          <h2>我的猜测</h2>
          <p v-if="!myGuesses.length" class="empty">还没猜过</p>
          <ul v-else>
            <li v-for="(item, index) in myGuesses" :key="`mine-${index}`">
              <span class="digits">{{ item.guess }}</span>
              <span class="hits" :class="{ perfect: item.hits === 4 }">{{ item.hits }} / 4</span>
            </li>
          </ul>
        </section>

        <section class="board">
          <h2>{{ opponentName }} 的猜测</h2>
          <p v-if="!opponentGuesses.length" class="empty">还没出手</p>
          <ul v-else>
            <li v-for="(item, index) in opponentGuesses" :key="`opp-${index}`">
              <span class="digits">{{ item.guess }}</span>
              <span class="hits" :class="{ perfect: item.hits === 4 }">{{ item.hits }} / 4</span>
            </li>
          </ul>
        </section>
      </div>

      <p class="foot-hint">想换玩法？点右上角「玩法选择」，正在进行的对局会判你认输。</p>
    </template>

    <!-- ================= 结算 ================= -->
    <template v-else-if="screen === 'finished' && room">
      <section v-tilt="3" class="panel result-panel" :class="room.result?.i_won ? 'win' : 'lose'">
        <span class="result-icon">
          <Trophy v-if="room.result?.i_won" :size="34" />
          <Flame v-else :size="34" />
        </span>
        <h1>{{ room.result?.i_won ? '你赢了' : '这局输了' }}</h1>
        <p class="panel-sub">
          {{ room.result?.winner_name }} 先猜中。
          你一共猜了 {{ room.my_guess_count }} 次，用时 {{ elapsed }}。
        </p>

        <div class="result-secret">
          对方的数字：<strong>{{ room.opponent_secret || '—' }}</strong>
        </div>

        <div class="result-actions">
          <button class="primary-btn" type="button" @click="playAgain"><RotateCcw :size="16" /> 再来一局</button>
          <button class="ghost-btn" type="button" @click="backToLobby">返回大厅</button>
        </div>
      </section>
    </template>

    <!-- ================= 猜测结果动画 ================= -->
    <Transition name="feedback">
      <div v-if="feedback" :key="feedback.key" class="feedback-overlay" aria-live="polite">
        <div
          class="feedback-card"
          :class="{ zero: feedback.hits === 0, perfect: feedback.hits === 4 }"
        >
          <span class="feedback-num">{{ feedback.hits }}</span>
          <span class="feedback-label">
            <template v-if="feedback.hits === 0">一个都没对</template>
            <template v-else-if="feedback.hits === 4">全中！</template>
            <template v-else>猜对 {{ feedback.hits }} 个</template>
          </span>
          <span class="feedback-guess">{{ feedback.guess }}</span>
        </div>
      </div>
    </Transition>
    <!-- ================= 对手猜测提示 ================= -->
    <Transition name="opp">
      <div v-if="oppFeedback" :key="oppFeedback.key" class="opp-feedback">
        <div class="opp-line">
          <span class="opp-who">{{ opponentName }} 猜了 {{ oppFeedback.guess }}</span>
          <span
            class="opp-hits"
            :class="{ zero: oppFeedback.hits === 0, perfect: oppFeedback.hits === 4 }"
          >
            {{ oppFeedback.hits === 0 ? '一个都没对' : `猜对 ${oppFeedback.hits} 个` }}
          </span>
        </div>
        <p v-if="oppFeedback.hint" class="opp-hint">{{ oppFeedback.hint }}</p>
      </div>
    </Transition>
  </div>
</template>

<style scoped>
.games-page {
  display: flex;
  flex-direction: column;
  gap: 1.25rem;
  max-width: 1080px;
  margin: 0 auto;
  padding: clamp(1rem, 3vw, 2rem) 0 3rem;
}

.loading-state {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.6rem;
  padding: 4rem 0;
  color: var(--ink-muted);
}

.spin {
  animation: spin 1s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

/* ---------- 大厅 ---------- */
.hero {
  padding: 0.5rem 0 0.25rem;
}

.eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  margin: 0 0 0.65rem;
  color: var(--gold);
  font-size: 0.72rem;
  font-weight: 700;
  letter-spacing: 0.22em;
}

.hero h1 {
  margin: 0 0 0.5rem;
  font-family: var(--font-serif);
  font-size: clamp(1.9rem, 4vw, 2.6rem);
  font-weight: 600;
  color: var(--ink);
  letter-spacing: 0.02em;
}

.lede {
  max-width: 46rem;
  margin: 0;
  color: var(--ink-soft);
  font-size: 0.92rem;
  line-height: 1.75;
}

.mode-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(260px, 1fr));
  gap: 1rem;
}

.lobby-head {
  display: flex;
  flex-direction: column;
  gap: 0.25rem;
  margin-top: 0.35rem;
}

.lobby-head h2 {
  margin: 0;
  color: var(--ink);
  font-size: 1rem;
  font-weight: 700;
}

.lobby-head p {
  margin: 0;
  color: var(--ink-muted);
  font-size: 0.82rem;
}

.screen-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  padding: 0 0.1rem;
}

.resume-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-4);
  flex-wrap: wrap;
  padding: var(--space-4) var(--space-5);
  border: 1px solid var(--line-strong);
  border-radius: var(--radius-lg);
  background: var(--rose-soft);
}

.resume-info {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  flex-wrap: wrap;
}

.resume-tag {
  padding: 0.18rem 0.65rem;
  border-radius: var(--radius-pill);
  background: var(--rose-container);
  color: var(--rose-on-container);
  font-size: var(--text-xs);
  font-weight: 600;
}

.resume-text {
  color: var(--ink-soft);
  font-size: var(--text-sm);
}

.resume-actions {
  display: flex;
  align-items: center;
  gap: var(--space-2);
}

.resume-actions .primary-btn {
  min-width: auto;
  padding: var(--space-2) var(--space-4);
  font-size: var(--text-xs);
}

.resume-hint {
  margin: -0.35rem 0 0;
  color: var(--ink-muted);
  font-size: var(--text-xs);
}

.mode-tag {
  padding: 0.2rem 0.65rem;
  border: 1px solid var(--line);
  border-radius: var(--radius-pill);
  color: var(--ink-muted);
  font-size: var(--text-xs);
  letter-spacing: 0.06em;
}

.foot-hint {
  margin: 0.2rem 0 0;
  color: var(--ink-muted);
  font-size: var(--text-xs);
  text-align: center;
}

.mode-card {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--space-2);
  padding: var(--space-6);
  border: 1px solid var(--line);
  border-radius: var(--radius-lg);
  background: var(--surface-lowest);
  box-shadow: var(--shadow-sm);
  color: var(--ink);
  text-align: left;
  cursor: pointer;
  transition: transform var(--dur-base) var(--ease-out), border-color var(--dur-base) var(--ease-out), box-shadow var(--dur-base) var(--ease-out);
}

[data-theme='dark'] .mode-card {
  background: var(--panel);
}

.mode-card:hover:not(:disabled) {
  transform: translateY(-2px);
  border-color: var(--line-strong);
  box-shadow: var(--shadow-md);
}

.mode-card:disabled {
  opacity: 0.6;
  cursor: progress;
}

.mode-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: var(--touch-min);
  height: var(--touch-min);
  border-radius: var(--radius-sm);
  color: var(--rose-on-container);
  background: var(--rose-container);
}

.mode-card.pvp .mode-icon {
  color: var(--gold);
  background: var(--gold-soft);
}

.mode-title {
  font-size: var(--text-lg);
  font-weight: 600;
}

.mode-desc {
  color: var(--ink-soft);
  font-size: var(--text-sm);
  line-height: var(--leading-normal);
}

.mode-cta {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
  margin-top: var(--space-2);
  color: var(--rose);
  font-size: var(--text-xs);
  font-weight: 600;
}

.stats-panel {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
  gap: var(--space-3);
}

.stat-card {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
  padding: var(--space-4) var(--space-5);
  border: 1px solid var(--line);
  border-radius: var(--radius-md);
  background: var(--surface-lowest);
  box-shadow: var(--shadow-sm);
}

[data-theme='dark'] .stat-card {
  background: var(--panel);
}

.stat-label {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
  color: var(--ink-muted);
  font-size: var(--text-xs);
}

.stat-value {
  font-family: var(--font-num);
  font-size: var(--text-lg);
  font-weight: 600;
  color: var(--ink);
  font-variant-numeric: tabular-nums lining-nums;
}

.stat-value em {
  margin: 0 0.2rem 0 0.1rem;
  color: var(--ink-muted);
  font-size: var(--text-xs);
  font-style: normal;
  font-weight: 500;
}

.stat-sub {
  color: var(--ink-muted);
  font-size: var(--text-xs);
}

.recent-panel {
  padding: var(--space-5);
  border: 1px solid var(--line);
  border-radius: var(--radius-lg);
  background: var(--surface-lowest);
  box-shadow: var(--shadow-sm);
}

[data-theme='dark'] .recent-panel {
  background: var(--panel);
}

.recent-panel h2 {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  margin: 0 0 var(--space-3);
  color: var(--ink-soft);
  font-size: var(--text-sm);
  font-weight: 600;
}

.recent-panel ul {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  margin: 0;
  padding: 0;
  list-style: none;
}

.recent-panel li {
  display: grid;
  grid-template-columns: 3rem minmax(0, 1fr) auto 1.5rem 3rem;
  align-items: center;
  gap: var(--space-2);
  padding: var(--space-2) var(--space-3);
  border-radius: var(--radius-sm);
  background: var(--surface-low);
  font-size: var(--text-xs);
  color: var(--ink-soft);
}

.recent-date {
  color: var(--ink-muted);
  font-size: var(--text-xs);
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

.recent-mode {
  color: var(--ink-muted);
  font-size: var(--text-xs);
}

.recent-result.win {
  color: var(--success);
  font-weight: 600;
}

.recent-result.lose {
  color: var(--danger);
  font-weight: 600;
}

.recent-guesses {
  color: var(--ink-muted);
  text-align: right;
  font-size: var(--text-xs);
}

/* ---------- 通用面板 ---------- */
.panel {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--space-4);
  padding: clamp(var(--space-6), 4vw, var(--space-10));
  border: 1px solid var(--line);
  border-radius: var(--radius-xl);
  background: var(--surface-lowest);
  box-shadow: var(--shadow-sm);
  text-align: center;
}

[data-theme='dark'] .panel {
  background: var(--panel);
}

.panel h1 {
  margin: 0;
  color: var(--ink);
  font-family: var(--font-serif);
  font-size: var(--text-2xl);
  font-weight: 600;
}

.panel-sub {
  max-width: 32rem;
  margin: 0;
  color: var(--ink-soft);
  font-size: var(--text-sm);
  line-height: var(--leading-normal);
}

.match-badge {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
  margin: 0;
  padding: var(--space-1) var(--space-3);
  border-radius: var(--radius-pill);
  background: var(--success-soft);
  color: var(--success);
  font-size: var(--text-xs);
  font-weight: 600;
}

.secret-row {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  flex-wrap: wrap;
  justify-content: center;
}

.difficulty-row {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--space-2);
  width: min(26rem, 100%);
}

.difficulty-option {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--space-1);
  min-height: var(--touch-min);
  padding: var(--space-2) var(--space-2);
  border: 1px solid var(--line);
  border-radius: var(--radius-md);
  background: var(--surface-low);
  color: var(--ink-soft);
  cursor: pointer;
  transition: border-color var(--dur-fast) var(--ease-out), background-color var(--dur-fast) var(--ease-out), color var(--dur-fast) var(--ease-out);
}

.difficulty-option:hover {
  border-color: var(--line-strong);
  color: var(--ink);
}

.difficulty-option.active {
  border-color: var(--rose);
  background: var(--rose-container);
  color: var(--rose-on-container);
}

.difficulty-name {
  font-size: var(--text-sm);
  font-weight: 600;
}

.difficulty-desc {
  color: var(--ink-muted);
  font-size: 0.7rem;
  line-height: 1.4;
  text-align: center;
}

.difficulty-option.active .difficulty-desc {
  color: var(--rose-on-container);
  opacity: 0.85;
}

.secret-input,
.guess-input {
  width: 9.5rem;
  min-height: 56px;
  padding: var(--space-3) var(--space-4);
  border: 1px solid var(--line-strong);
  border-radius: var(--radius-md);
  background: var(--surface-low);
  color: var(--ink);
  font-family: var(--font-num);
  font-size: var(--text-2xl);
  font-weight: 600;
  font-variant-numeric: tabular-nums lining-nums;
  letter-spacing: 0.35em;
  text-align: center;
  outline: none;
  transition: border-color var(--dur-fast) var(--ease-out), box-shadow var(--dur-fast) var(--ease-out), background-color var(--dur-fast) var(--ease-out);
}

.secret-input:focus,
.guess-input:focus {
  border-color: var(--rose);
  background: var(--surface-lowest);
  box-shadow: var(--shadow-focus);
}

.secret-input::placeholder,
.guess-input::placeholder {
  color: var(--ink-dim);
  letter-spacing: 0.2em;
}

.primary-btn,
.ghost-btn,
.link-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: var(--space-2);
  min-height: var(--touch-min);
  border-radius: var(--radius-sm);
  font-size: var(--text-sm);
  font-weight: 600;
  cursor: pointer;
  transition: transform var(--dur-fast) var(--ease-out), opacity var(--dur-fast) var(--ease-out), border-color var(--dur-fast) var(--ease-out), background-color var(--dur-fast) var(--ease-out);
}

.primary-btn {
  min-width: 9rem;
  padding: var(--space-2) var(--space-5);
  border: none;
  background: var(--rose);
  color: var(--on-accent);
  box-shadow: var(--shadow-sm);
}

.primary-btn:hover:not(:disabled) {
  background: var(--rose-bright);
  box-shadow: var(--shadow-glow);
  transform: translateY(-1px);
}

.primary-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.ghost-btn {
  padding: var(--space-2) var(--space-4);
  border: 1px solid var(--line);
  background: var(--surface-low);
  color: var(--ink);
}

.ghost-btn:hover:not(:disabled) {
  border-color: var(--line-strong);
  background: var(--surface-container);
  color: var(--rose-bright);
}

.link-btn {
  padding: var(--space-1) var(--space-2);
  border: none;
  background: none;
  color: var(--ink-muted);
  font-size: var(--text-xs);
}

.link-btn:hover {
  color: var(--ink);
}

.link-btn.danger {
  color: var(--danger);
}

.link-btn.danger:hover {
  opacity: 0.8;
}

/* ---------- 等待匹配 ---------- */
.radar {
  position: relative;
  display: grid;
  place-items: center;
  width: 84px;
  height: 84px;
  border-radius: var(--radius-pill);
  color: var(--rose);
  background: var(--rose-soft);
}

.pulse {
  position: absolute;
  inset: 0;
  border-radius: var(--radius-pill);
  border: 1px solid var(--line-strong);
  animation: pulse 1.8s ease-out infinite;
}

@keyframes pulse {
  0% {
    transform: scale(0.9);
    opacity: 0.9;
  }
  100% {
    transform: scale(1.6);
    opacity: 0;
  }
}

.waiting-hint {
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
  padding: var(--space-2) var(--space-4);
  border-radius: var(--radius-md);
  background: var(--rose-soft);
  color: var(--ink-soft);
  font-size: var(--text-sm);
}

.waiting-hint strong {
  color: var(--rose);
  letter-spacing: 0.18em;
}

/* ---------- 对局 ---------- */
.game-head {
  display: grid;
  grid-template-columns: 1fr auto 1fr;
  align-items: center;
  gap: var(--space-3);
}

.player-card {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
  padding: var(--space-3) var(--space-4);
  border: 1px solid var(--line);
  border-radius: var(--radius-md);
  background: var(--surface-lowest);
  box-shadow: var(--shadow-sm);
  transition: border-color var(--dur-base) var(--ease-out), box-shadow var(--dur-base) var(--ease-out);
}

[data-theme='dark'] .player-card {
  background: var(--panel);
}

.player-card.opponent {
  align-items: flex-end;
  text-align: right;
}

.player-card.active {
  border-color: var(--rose);
  box-shadow: var(--shadow-focus);
}

.player-role {
  color: var(--ink-muted);
  font-size: 0.7rem;
  letter-spacing: 0.14em;
}

.player-name {
  color: var(--ink);
  font-size: var(--text-base);
  font-weight: 600;
}

.player-count {
  color: var(--ink-muted);
  font-size: var(--text-xs);
}

.versus {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--space-1);
  color: var(--gold);
  font-size: var(--text-xs);
  font-variant-numeric: tabular-nums;
}

.turn-banner {
  margin: 0;
  padding: var(--space-2) var(--space-4);
  border-radius: var(--radius-md);
  background: var(--surface-container);
  color: var(--ink-soft);
  font-size: var(--text-sm);
  text-align: center;
}

.turn-banner.mine {
  background: var(--rose-container);
  color: var(--rose-on-container);
  font-weight: 600;
}

.secret-reminder {
  color: var(--ink-muted);
  font-size: var(--text-xs);
  text-align: center;
}

.secret-reminder strong {
  margin-left: var(--space-1);
  color: var(--ink);
  letter-spacing: 0.22em;
  font-weight: 600;
}

.guess-form {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--space-3);
}

.boards {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(260px, 1fr));
  gap: var(--space-4);
}

.board {
  padding: var(--space-4) var(--space-5);
  border: 1px solid var(--line);
  border-radius: var(--radius-lg);
  background: var(--surface-lowest);
  box-shadow: var(--shadow-sm);
  min-height: 9rem;
}

[data-theme='dark'] .board {
  background: var(--panel);
}

.board h2 {
  margin: 0 0 var(--space-3);
  color: var(--ink-soft);
  font-size: var(--text-sm);
  font-weight: 600;
}

.board ul {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  margin: 0;
  padding: 0;
  list-style: none;
  max-height: 15rem;
  overflow-y: auto;
}

.board li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-2);
  padding: var(--space-2) var(--space-3);
  border-radius: var(--radius-sm);
  background: var(--surface-low);
}

.digits {
  color: var(--ink);
  font-family: var(--font-num);
  font-size: var(--text-lg);
  font-weight: 600;
  font-variant-numeric: tabular-nums lining-nums;
  letter-spacing: 0.26em;
}

.hits {
  padding: 0.15rem 0.55rem;
  border-radius: var(--radius-pill);
  background: var(--surface-container);
  color: var(--ink-soft);
  font-size: var(--text-xs);
  font-variant-numeric: tabular-nums;
}

.hits.perfect {
  background: var(--success-soft);
  color: var(--success);
  font-weight: 600;
}

.empty {
  margin: 0;
  color: var(--ink-muted);
  font-size: var(--text-xs);
}

/* ---------- 结算 ---------- */
.result-panel.win {
  border-color: var(--gold);
  background: radial-gradient(circle at 50% 0%, var(--gold-soft), transparent 60%), var(--surface-lowest);
}

[data-theme='dark'] .result-panel.win {
  background: radial-gradient(circle at 50% 0%, var(--gold-soft), transparent 60%), var(--panel);
}

.result-panel.lose {
  border-color: var(--danger);
  background: radial-gradient(circle at 50% 0%, var(--danger-soft), transparent 60%), var(--surface-lowest);
}

[data-theme='dark'] .result-panel.lose {
  background: radial-gradient(circle at 50% 0%, var(--danger-soft), transparent 60%), var(--panel);
}

.result-icon {
  display: grid;
  place-items: center;
  width: 74px;
  height: 74px;
  border-radius: var(--radius-pill);
  background: var(--gold-soft);
  color: var(--gold);
}

.result-panel.lose .result-icon {
  background: var(--danger-soft);
  color: var(--danger);
}

.result-secret {
  color: var(--ink-muted);
  font-size: var(--text-sm);
}

.result-secret strong {
  color: var(--ink);
  letter-spacing: 0.25em;
  font-family: var(--font-num);
  font-variant-numeric: tabular-nums lining-nums;
}

.result-actions {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  flex-wrap: wrap;
  justify-content: center;
}

/* ---------- 猜测结果动画 ---------- */
.feedback-overlay {
  position: fixed;
  inset: 0;
  z-index: 70;
  display: grid;
  place-items: center;
  pointer-events: none;
}

.feedback-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--space-1);
  min-width: 11rem;
  padding: var(--space-6) var(--space-8) var(--space-5);
  border: 1px solid var(--line-strong);
  border-radius: var(--radius-lg);
  background: var(--panel-strong);
  box-shadow: var(--shadow-lg);
  backdrop-filter: blur(20px);
  animation: feedback-pop 420ms cubic-bezier(0.2, 1.35, 0.4, 1) both;
}

.feedback-num {
  font-family: var(--font-num);
  font-size: 3.4rem;
  font-weight: 600;
  line-height: 1;
  letter-spacing: -0.03em;
  font-variant-numeric: tabular-nums lining-nums;
  color: var(--rose);
}

.feedback-label {
  color: var(--ink);
  font-size: var(--text-base);
  font-weight: 600;
  letter-spacing: 0.04em;
}

.feedback-guess {
  color: var(--ink-muted);
  font-family: var(--font-num);
  font-size: var(--text-xs);
  font-variant-numeric: tabular-nums lining-nums;
  letter-spacing: 0.34em;
}

.feedback-card.zero {
  border-color: var(--line);
  background: var(--panel-strong);
  box-shadow: var(--shadow-lg);
  animation: feedback-pop 300ms var(--ease-out) both, feedback-shake 460ms 160ms var(--ease-out) both;
}

.feedback-card.zero .feedback-num {
  color: var(--ink-muted);
}

.feedback-card.perfect {
  border-color: var(--gold);
  background: var(--panel-strong);
  box-shadow: var(--shadow-lg), var(--shadow-gold);
}

.feedback-card.perfect .feedback-num,
.feedback-card.perfect .feedback-guess {
  color: var(--gold);
}

@keyframes feedback-pop {
  0% {
    opacity: 0;
    transform: scale(0.55) rotate(-7deg);
  }
  60% {
    opacity: 1;
    transform: scale(1.06) rotate(1.5deg);
  }
  100% {
    opacity: 1;
    transform: scale(1) rotate(0deg);
  }
}

@keyframes feedback-shake {
  0%,
  100% {
    transform: translateX(0);
  }
  20% {
    transform: translateX(-9px);
  }
  40% {
    transform: translateX(8px);
  }
  60% {
    transform: translateX(-5px);
  }
  80% {
    transform: translateX(3px);
  }
}

.feedback-leave-active {
  transition: opacity 220ms var(--ease-out), transform 220ms var(--ease-out);
}

.feedback-leave-to {
  opacity: 0;
  transform: translateY(-8px) scale(0.96);
}

@media (prefers-reduced-motion: reduce) {
  .feedback-card,
  .feedback-card.zero {
    animation: none;
  }
}

/* ---------- 对手猜测提示 ---------- */
.opp-feedback {
  position: fixed;
  top: max(84px, calc(var(--safe-top) + 64px));
  left: 50%;
  z-index: 65;
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
  max-width: min(28rem, calc(100vw - 2rem));
  padding: var(--space-2) var(--space-4);
  border: 1px solid var(--line);
  border-radius: var(--radius-md);
  background: var(--panel-strong);
  box-shadow: var(--shadow-md);
  backdrop-filter: blur(20px);
  pointer-events: none;
  animation: opp-in 260ms var(--ease-out) both;
}

.opp-line {
  display: flex;
  align-items: center;
  gap: var(--space-2);
}

.opp-hint {
  margin: 0;
  color: var(--ink-muted);
  font-size: var(--text-xs);
  line-height: 1.5;
}

.opp-who {
  color: var(--ink-muted);
  font-size: var(--text-xs);
}

.opp-hits {
  color: var(--ink);
  font-size: var(--text-sm);
  font-weight: 600;
  white-space: nowrap;
}

.opp-hits.zero {
  color: var(--ink-muted);
}

.opp-hits.perfect {
  color: var(--gold);
}

@keyframes opp-in {
  from {
    opacity: 0;
    transform: translate(-50%, -8px);
  }
  to {
    opacity: 1;
    transform: translate(-50%, 0);
  }
}

.opp-leave-active {
  transition: opacity 200ms var(--ease-out);
}

.opp-leave-to {
  opacity: 0;
}

@media (prefers-reduced-motion: reduce) {
  .opp-feedback {
    animation: none;
    transform: translate(-50%, 0);
  }
}

@media (max-width: 599px) {
  .game-head {
    grid-template-columns: 1fr;
    gap: var(--space-2);
  }

  .player-card.opponent {
    align-items: flex-start;
    text-align: left;
  }

  .versus {
    flex-direction: row;
    justify-content: center;
    gap: var(--space-2);
  }
}

.games-shake {
  animation: games-shake-kf 380ms cubic-bezier(0.36, 0.07, 0.19, 0.97) both;
}

@keyframes games-shake-kf {
  10%, 90% { transform: translate3d(-2px, 0, 0); }
  20%, 80% { transform: translate3d(4px, 0, 0); }
  30%, 50%, 70% { transform: translate3d(-6px, 0, 0); }
  40%, 60% { transform: translate3d(6px, 0, 0); }
}

@media (prefers-reduced-motion: reduce) {
  .games-shake {
    animation: none;
  }
}
</style>
