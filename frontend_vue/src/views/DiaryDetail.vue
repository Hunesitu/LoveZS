<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowLeft,
  ChevronLeft,
  ChevronRight,
  Edit2,
  Heart,
  Pin,
  Reply,
  RotateCcw,
  Send,
  Trash2,
  X,
  ZoomIn,
  ZoomOut,
} from 'lucide-vue-next'
import dayjs from 'dayjs'
import { useUiStore } from '@/stores/ui'
import { useUserStore } from '@/stores/user'
import { getGridThumbUrl, getMediaUrl, getMidThumbUrl, getPreviewUrl, isVideo } from '@/utils/media'
import { diaryQuoteAt } from '@/utils/diaryQuotes'
import MediaImage from '@/components/MediaImage.vue'
import diaryService, { favoriteDiary, pinDiary, unfavoriteDiary, unpinDiary } from '@/api/diary'
import { invalidateCache } from '@/api/cache'
import { api } from '@/api/client'
import { MOOD_EMOJIS, type Diary, type DiaryComment, type Photo } from '@/types'

const route = useRoute()
const router = useRouter()
const uiStore = useUiStore()
const userStore = useUserStore()

const diary = ref<Diary | null>(null)
const isLoading = ref(false)
const previewIndex = ref(-1)
const scale = ref(1)
const minScale = 0.5
const maxScale = 3
const commentContent = ref('')
const isSubmittingComment = ref(false)
const comments = ref<DiaryComment[]>([])
const replyingTo = ref<DiaryComment | null>(null)
const replyContent = ref('')
const isSubmittingReply = ref(false)

const diaryId = computed(() => Number(route.params.id))
const photoCount = computed(() => diary.value?.attached_photos?.length ?? 0)
const previewPhoto = computed(() =>
  previewIndex.value >= 0 ? diary.value?.attached_photos?.[previewIndex.value] ?? null : null
)
const totalCommentCount = computed(() =>
  comments.value.reduce((sum, comment) => sum + 1 + (comment.replies?.length ?? 0), 0)
)

/* ───────── 日记题记：每篇一句（互不相同），每 6 小时整体轮换 ───────── */
const quoteText = ref('')
let quoteTimer: ReturnType<typeof setInterval> | null = null
const refreshQuote = () => {
  if (diary.value) quoteText.value = diaryQuoteAt(diary.value.id)
}

/* ───────── 预览大图：预览档 + 模糊占位 + 相邻预加载 + 放大按需高分 ───────── */

/** 预览候选链：预览档(1600px WebP) → compressed → 原图；加载失败自动换下一档 */
const previewCandidates = computed<string[]>(() => {
  const p = previewPhoto.value
  if (!p) return []
  const urls = [getPreviewUrl(p), getMediaUrl(p, 'display'), getMediaUrl(p, 'original')]
  return [...new Set(urls.filter((u): u is string => !!u))]
})
const previewCandidateIdx = ref(0)
const previewSrc = computed(() => previewCandidates.value[previewCandidateIdx.value] || '')
const previewLoaded = ref(false)

const onPreviewError = () => {
  if (previewCandidateIdx.value < previewCandidates.value.length - 1) {
    previewCandidateIdx.value += 1
    previewLoaded.value = false
  }
}

/** 预览盒子的宽高：用缩略图的宽高比在打开瞬间就算好，加载中不塌陷、不跳版 */
const previewAspect = ref(1)
const previewBox = ref({ width: 0, height: 0 })
const updatePreviewBox = () => {
  const maxW = Math.min(window.innerWidth * 0.96, 1400)
  const maxH = Math.max(200, window.innerHeight - 16)
  const ar = previewAspect.value || 1
  let w = maxW
  let h = w / ar
  if (h > maxH) {
    h = maxH
    w = h * ar
  }
  previewBox.value = { width: Math.round(w), height: Math.round(h) }
}

/** 放大到 1.5x 以上才按需加载 compressed 高分图，保证放大清晰 */
const zoomHiresSrc = ref('')
const zoomHiresReady = ref(false)

/** 打开预览后，后台预取上一张/下一张的预览档，翻页不用等 */
const preloadNeighbors = () => {
  const list = diary.value?.attached_photos ?? []
  for (const i of [previewIndex.value - 1, previewIndex.value + 1]) {
    const p = list[i]
    if (!p || isVideo(p)) continue
    const url = getPreviewUrl(p)
    if (!url) continue
    const img = new Image()
    img.decoding = 'async'
    img.src = url
  }
}

watch(previewPhoto, (p) => {
  previewCandidateIdx.value = 0
  previewLoaded.value = false
  zoomHiresSrc.value = ''
  zoomHiresReady.value = false
  if (!p) return
  // 缩略图已在照片网格里加载过：借它的 naturalWidth/Height 取宽高比
  const el = document.querySelectorAll<HTMLImageElement>('.photo-item img')[previewIndex.value]
  previewAspect.value = el && el.naturalWidth > 0 && el.naturalHeight > 0 ? el.naturalWidth / el.naturalHeight : 1
  updatePreviewBox()
  preloadNeighbors()
})

watch(scale, (s) => {
  const p = previewPhoto.value
  if (s >= 1.5 && p && !isVideo(p) && !zoomHiresSrc.value) {
    const hi = getMediaUrl(p, 'display')
    if (hi && hi !== previewSrc.value) zoomHiresSrc.value = hi
  }
})

const resetZoom = () => {
  scale.value = 1
}

const zoomIn = () => {
  scale.value = Math.min(scale.value + 0.25, maxScale)
}

const zoomOut = () => {
  scale.value = Math.max(scale.value - 0.25, minScale)
}

/** 照片网格响应式候选：DPR1（格子 283px）用 320w，2x 屏用 640w */
const gridSrcset = (p: Photo): string | undefined => {
  const grid = getGridThumbUrl(p)
  const mid = getMidThumbUrl(p)
  if (!grid || !mid) return undefined
  return `${grid} 320w, ${mid} 640w`
}

const loadDiary = async () => {
  if (!Number.isFinite(diaryId.value)) {
    uiStore.showToast('日记参数错误', 'error')
    router.push('/diaries')
    return
  }

  isLoading.value = true
  try {
    const response = await diaryService.getDiary(diaryId.value)
    diary.value = response.diary
    quoteText.value = diaryQuoteAt(response.diary.id)
    comments.value = response.diary.comments || []
  } catch (error) {
    console.error('Load diary detail error:', error)
    uiStore.showToast('加载日记失败', 'error')
    router.push('/diaries')
  } finally {
    isLoading.value = false
  }
}

const handleTogglePin = async () => {
  if (!diary.value) return

  try {
    if (diary.value.is_pinned) {
      await unpinDiary(diary.value.id)
      diary.value.is_pinned = false
      uiStore.showToast('已取消置顶', 'success')
    } else {
      await pinDiary(diary.value.id)
      diary.value.is_pinned = true
      uiStore.showToast('日记已置顶', 'success')
    }
  } catch (error) {
    console.error('Failed to toggle pin:', error)
    uiStore.showToast('操作失败，请稍后重试', 'error')
  }
}

const handleToggleFavorite = async () => {
  if (!diary.value) return
  const previous = diary.value.is_favorited
  diary.value.is_favorited = !previous
  try {
    if (diary.value.is_favorited) await favoriteDiary(diary.value.id)
    else await unfavoriteDiary(diary.value.id)
    uiStore.showToast(diary.value.is_favorited ? '已收藏日记' : '已取消收藏', 'success')
  } catch (error) {
    diary.value.is_favorited = previous
    console.error('Failed to toggle favorite:', error)
    uiStore.showToast('收藏操作失败，请稍后重试', 'error')
  }
}

const openPreview = (photo: Photo) => {
  const index = diary.value?.attached_photos?.findIndex(p => p.id === photo.id) ?? -1
  previewIndex.value = index
  resetZoom()
}

const closePreview = () => {
  previewIndex.value = -1
  resetZoom()
}

const prevPhoto = () => {
  if (previewIndex.value > 0) {
    previewIndex.value--
    resetZoom()
  }
}

const nextPhoto = () => {
  if (previewIndex.value < photoCount.value - 1) {
    previewIndex.value++
    resetZoom()
  }
}

const submitComment = async () => {
  if (!commentContent.value.trim()) return

  isSubmittingComment.value = true
  try {
    const response = await api.post(`/diaries/${diaryId.value}/comments/`, {
      content: commentContent.value.trim(),
    })
    comments.value.unshift(response.data.comment)
    invalidateCache(`diary:detail:${String(userStore.user?.id ?? 'anon')}:${diaryId.value}`)
    commentContent.value = ''
    uiStore.showToast('评论发表成功', 'success')
  } catch (error) {
    console.error('Submit comment error:', error)
    uiStore.showToast('评论发表失败', 'error')
  } finally {
    isSubmittingComment.value = false
  }
}

const deleteComment = async (commentId: number, parentId?: number | null) => {
  if (!window.confirm('确定要删除这条评论吗？')) return

  try {
    await api.delete(`/diaries/${diaryId.value}/comments/${commentId}/`)
    if (parentId) {
      const parent = comments.value.find(c => c.id === parentId)
      if (parent?.replies) parent.replies = parent.replies.filter(r => r.id !== commentId)
    } else {
      comments.value = comments.value.filter(c => c.id !== commentId)
    }
    invalidateCache(`diary:detail:${String(userStore.user?.id ?? 'anon')}:${diaryId.value}`)
    uiStore.showToast('评论已删除', 'success')
  } catch (error) {
    console.error('Delete comment error:', error)
    uiStore.showToast('删除评论失败', 'error')
  }
}

const startReply = (comment: DiaryComment) => {
  replyingTo.value = comment
  replyContent.value = ''
}

const cancelReply = () => {
  replyingTo.value = null
  replyContent.value = ''
}

const submitReply = async () => {
  if (!replyContent.value.trim() || !replyingTo.value) return

  isSubmittingReply.value = true
  try {
    const response = await api.post(`/diaries/${diaryId.value}/comments/`, {
      content: replyContent.value.trim(),
      parent: replyingTo.value.id,
    })
    const newReply = response.data.comment
    const parent = comments.value.find(c => c.id === newReply.parent)
    if (parent) {
      if (!parent.replies) parent.replies = []
      parent.replies.push(newReply)
    }
    cancelReply()
    uiStore.showToast('回复发表成功', 'success')
  } catch (error) {
    console.error('Submit reply error:', error)
    uiStore.showToast('回复发表失败', 'error')
  } finally {
    isSubmittingReply.value = false
  }
}

const onKeydown = (event: KeyboardEvent) => {
  if (!previewPhoto.value) return
  if (event.key === 'ArrowLeft') prevPhoto()
  if (event.key === 'ArrowRight') nextPhoto()
  if (event.key === 'Escape') closePreview()
}

onMounted(() => {
  loadDiary()
  window.addEventListener('keydown', onKeydown)
  window.addEventListener('resize', updatePreviewBox)
  // 每分钟看一眼：跨过时间槽后题记自动换一句（当前时间槽变 → diaryQuoteAt 返回新句）
  quoteTimer = setInterval(refreshQuote, 60_000)
})

onUnmounted(() => {
  window.removeEventListener('keydown', onKeydown)
  window.removeEventListener('resize', updatePreviewBox)
  if (quoteTimer) clearInterval(quoteTimer)
})
</script>

<template>
  <div class="diary-detail-page page-narrow">
    <div class="detail-header">
      <button class="btn-secondary" type="button" @click="router.push('/diaries')">
        <ArrowLeft :size="16" />
        返回列表
      </button>
      <div class="header-actions">
        <button
          v-if="diary"
          class="btn-secondary favorite-button"
          :class="{ favorited: diary.is_favorited }"
          :aria-pressed="diary.is_favorited"
          type="button"
          @click="handleToggleFavorite"
        >
          <Heart :size="18" :fill="diary.is_favorited ? 'currentColor' : 'none'" />
          {{ diary.is_favorited ? '取消收藏' : '收藏' }}
        </button>
        <button
          v-if="diary && (diary.created_by === userStore.user?.id || userStore.isAdmin)"
          class="btn-secondary"
          type="button"
          @click="handleTogglePin"
        >
          <Pin :size="16" :class="{ pinned: diary.is_pinned }" />
          {{ diary.is_pinned ? '取消置顶' : '置顶' }}
        </button>
        <button
          v-if="diary && diary.created_by === userStore.user?.id"
          class="btn-primary"
          type="button"
          @click="router.push(`/diaries/${diary.id}/edit`)"
        >
          <Edit2 :size="16" />
          编辑
        </button>
      </div>
    </div>

    <div v-if="isLoading" class="loading-container glass-card">
      <div class="spinner"></div>
    </div>

    <article v-else-if="diary" class="detail-card cinematic-frame">
      <header class="card-header">
        <p class="romance-kicker">Scene Detail</p>
        <div class="title-wrap">
          <span class="mood-emoji">{{ MOOD_EMOJIS[diary.mood] }}</span>
          <h1 class="title">
            <span v-if="diary.is_public === false" class="inline-badge">私密</span>
            <span v-if="diary.is_pinned" class="inline-badge">置顶</span>
            {{ diary.title }}
          </h1>
        </div>
        <div class="meta-line">
          <span>{{ dayjs(diary.created_at).format('YYYY-MM-DD HH:mm') }}</span>
          <span>·</span>
          <span>{{ diary.category }}</span>
          <span v-if="diary.created_by_details">· {{ diary.created_by_details.username }}</span>
          <span v-if="diary.word_count">· {{ diary.word_count }} 字</span>
        </div>
        <p class="cinematic-quote">
          <Transition name="quote-swap" mode="out-in">
            <span :key="quoteText">“{{ quoteText }}”</span>
          </Transition>
        </p>
      </header>

      <section class="content-section">
        <pre class="content-text">{{ diary.content }}</pre>
      </section>

      <section v-if="diary.attached_photos?.length" class="photos-section">
        <h2 class="section-title">关联胶片（{{ diary.attached_photos.length }}）</h2>
        <div class="photos-grid">
          <button
            v-for="photo in diary.attached_photos"
            :key="photo.id"
            type="button"
            class="photo-item"
            @click="openPreview(photo)"
          >
            <video
              v-if="isVideo(photo)"
              :src="getMediaUrl(photo, 'thumbnail')"
              class="photo-image"
              muted
              preload="metadata"
            />
            <MediaImage
              v-else
              :src="getGridThumbUrl(photo) || getMidThumbUrl(photo) || getMediaUrl(photo, 'thumbnail')"
              :srcset="gridSrcset(photo)"
              sizes="(max-width: 767px) 40vw, 283px"
              :fallback-src="getMidThumbUrl(photo) || getMediaUrl(photo, 'thumbnail')"
              :alt="photo.original_name"
              fallback-text="图片暂时无法显示"
              class="photo-image"
            />
            <span v-if="isVideo(photo)" class="video-badge">▶</span>
          </button>
        </div>
      </section>

      <section class="comments-section">
        <h2 class="section-title">片尾留言（{{ totalCommentCount }}）</h2>

        <div v-if="userStore.isAuthenticated" class="comment-form">
          <textarea
            v-model="commentContent"
            class="comment-input"
            placeholder="写下一句片尾留言..."
            rows="3"
            maxlength="1000"
          />
          <div class="comment-form-actions">
            <span class="char-count">{{ commentContent.length }}/1000</span>
            <button class="btn-primary btn-sm" type="button" :disabled="!commentContent.trim() || isSubmittingComment" @click="submitComment">
              <Send :size="14" />
              {{ isSubmittingComment ? '发送中...' : '发表' }}
            </button>
          </div>
        </div>

        <div v-if="comments.length > 0" class="comments-list">
          <article v-for="comment in comments" :key="comment.id" class="comment-item">
            <div class="comment-header">
              <strong>{{ comment.created_by_details?.username || '匿名' }}</strong>
              <span>{{ dayjs(comment.created_at).format('YYYY-MM-DD HH:mm') }}</span>
            </div>
            <p class="comment-content">{{ comment.content }}</p>
            <div class="comment-actions">
              <button v-if="userStore.isAuthenticated" type="button" class="comment-reply-btn" @click="startReply(comment)">
                <Reply :size="13" />
                回复
              </button>
              <button v-if="comment.created_by === userStore.user?.id" type="button" class="comment-delete-btn" @click="deleteComment(comment.id)">
                <Trash2 :size="13" />
                删除
              </button>
            </div>

            <div v-if="replyingTo?.id === comment.id" class="reply-form">
              <textarea
                v-model="replyContent"
                class="comment-input"
                :placeholder="`回复 ${comment.created_by_details?.username || '匿名'}...`"
                rows="2"
                maxlength="1000"
              />
              <div class="comment-form-actions">
                <span class="char-count">{{ replyContent.length }}/1000</span>
                <div class="reply-form-btns">
                  <button class="btn-secondary btn-sm" type="button" @click="cancelReply">取消</button>
                  <button class="btn-primary btn-sm" type="button" :disabled="!replyContent.trim() || isSubmittingReply" @click="submitReply">
                    <Send :size="14" />
                    {{ isSubmittingReply ? '发送中...' : '回复' }}
                  </button>
                </div>
              </div>
            </div>

            <div v-if="comment.replies?.length" class="replies-list">
              <article v-for="reply in comment.replies" :key="reply.id" class="reply-item">
                <div class="comment-header">
                  <strong>{{ reply.created_by_details?.username || '匿名' }}</strong>
                  <span>{{ dayjs(reply.created_at).format('YYYY-MM-DD HH:mm') }}</span>
                </div>
                <p class="comment-content">{{ reply.content }}</p>
                <div class="comment-actions">
                  <button v-if="userStore.isAuthenticated" type="button" class="comment-reply-btn" @click="startReply(comment)">
                    <Reply :size="13" />
                    回复
                  </button>
                  <button v-if="reply.created_by === userStore.user?.id" type="button" class="comment-delete-btn" @click="deleteComment(reply.id, comment.id)">
                    <Trash2 :size="13" />
                    删除
                  </button>
                </div>
              </article>
            </div>
          </article>
        </div>
        <p v-else class="no-comments">暂无留言，第一句可以很轻，也可以很甜。</p>
      </section>
    </article>

    <div v-else class="empty-state-card">
      <div class="empty-state">未找到该日记</div>
    </div>

    <div v-if="previewPhoto" class="preview-overlay" role="dialog" aria-modal="true" @click="closePreview">
      <div class="preview-content" @click.stop>
        <button class="preview-close" type="button" aria-label="关闭预览" @click="closePreview">
          <X :size="18" />
        </button>

        <div class="zoom-controls">
          <button class="zoom-btn" type="button" :disabled="scale <= minScale" aria-label="缩小" @click="zoomOut">
            <ZoomOut :size="18" />
          </button>
          <span class="zoom-level">{{ Math.round(scale * 100) }}%</span>
          <button class="zoom-btn" type="button" :disabled="scale >= maxScale" aria-label="放大" @click="zoomIn">
            <ZoomIn :size="18" />
          </button>
          <button class="zoom-btn" type="button" aria-label="重置" @click="resetZoom">
            <RotateCcw :size="18" />
          </button>
        </div>

        <button v-if="previewIndex > 0" class="preview-nav preview-nav--prev" type="button" aria-label="上一张" @click.stop="prevPhoto">
          <ChevronLeft :size="28" />
        </button>

        <div class="preview-image-wrapper" :style="{ transform: `scale(${scale})` }">
          <video v-if="isVideo(previewPhoto)" :src="getMediaUrl(previewPhoto, 'original')" class="preview-image" controls autoplay />
          <div
            v-else
            class="preview-media"
            :style="previewBox.width ? { width: previewBox.width + 'px', height: previewBox.height + 'px' } : undefined"
          >
            <!-- 已加载的缩略图先做模糊占位（点开瞬间就有画面） -->
            <img
              class="preview-image preview-media__blur"
              :src="getMediaUrl(previewPhoto, 'thumbnail')"
              alt=""
              aria-hidden="true"
              draggable="false"
            />
            <!-- 预览档 1600px WebP，加载完淡入替换 -->
            <img
              v-if="previewSrc"
              class="preview-image preview-media__full"
              :class="{ 'is-ready': previewLoaded }"
              :src="previewSrc"
              :alt="previewPhoto.original_name"
              decoding="async"
              draggable="false"
              @load="previewLoaded = true"
              @error="onPreviewError"
            />
            <!-- 放大到 1.5x 以上才按需加载 compressed 高分图 -->
            <img
              v-if="zoomHiresSrc"
              class="preview-image preview-media__full preview-media__hires"
              :class="{ 'is-ready': zoomHiresReady }"
              :src="zoomHiresSrc"
              alt=""
              aria-hidden="true"
              decoding="async"
              draggable="false"
              @load="zoomHiresReady = true"
            />
          </div>
        </div>

        <button v-if="previewIndex < photoCount - 1" class="preview-nav preview-nav--next" type="button" aria-label="下一张" @click.stop="nextPhoto">
          <ChevronRight :size="28" />
        </button>

        <span v-if="photoCount > 1" class="preview-counter">{{ previewIndex + 1 }} / {{ photoCount }}</span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.detail-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  margin-bottom: 1rem;
}

.header-actions {
  display: flex;
  gap: 0.75rem;
}

.favorite-button {
  min-height: 44px;
}

.favorite-button.favorited {
  color: var(--rose-bright);
  border-color: var(--rose-bright);
}

.detail-card {
  padding: 1.25rem;
}

.card-header {
  margin-bottom: 1rem;
  position: relative;
}

.title-wrap {
  display: flex;
  align-items: center;
  gap: 0.6rem;
}

.mood-emoji {
  font-size: 1.4rem;
}

.title {
  display: flex;
  align-items: center;
  gap: 0.4rem;
  margin: 0;
  color: var(--ink);
  font-family: var(--font-serif);
  font-size: clamp(1.5rem, 3vw, 2rem);
}

.inline-badge {
  padding: 0.12rem 0.5rem;
  border-radius: var(--radius-pill);
  color: var(--rose-on-container);
  background: var(--rose-container);
  font-family: var(--font-sans);
  font-size: var(--text-xs);
  font-weight: 600;
}

.meta-line {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  margin-top: var(--space-2);
  color: var(--ink-soft);
  font-size: var(--text-sm);
}

.cinematic-quote {
  max-width: var(--container-reading);
  margin: var(--space-4) 0 0;
}

/* 题记轮换时的轻淡入淡出 */
.quote-swap-enter-active,
.quote-swap-leave-active {
  transition: opacity 260ms var(--ease-out), transform 260ms var(--ease-out);
}
.quote-swap-enter-from,
.quote-swap-leave-to {
  opacity: 0;
  transform: translateY(4px);
}

.pinned {
  color: var(--rose);
  transform: rotate(45deg);
}

.content-section {
  margin: var(--space-5) 0;
}

.content-text {
  margin: 0;
  color: var(--ink);
  font: inherit;
  font-size: var(--text-base);
  line-height: 1.85;
  white-space: pre-wrap;
  word-break: break-word;
}

.photos-section,
.comments-section {
  padding-top: var(--space-5);
  margin-top: var(--space-5);
  border-top: 1px solid var(--line);
}

.photos-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(220px, 100%), 1fr));
  gap: var(--space-3);
  margin-top: var(--space-3);
}

.photo-item {
  position: relative;
  overflow: hidden;
  padding: 0;
  border: 1px solid var(--line);
  border-radius: var(--radius-sm);
  background: var(--surface-container);
  transition: transform var(--dur-base) var(--ease-out), border-color var(--dur-base) var(--ease-out), box-shadow var(--dur-base) var(--ease-out);
}

.photo-item:hover {
  border-color: var(--line-strong);
  box-shadow: var(--shadow-md);
  transform: translateY(-2px);
}

.photo-image {
  width: 100%;
  aspect-ratio: 4 / 3;
  object-fit: cover;
}

.video-badge {
  position: absolute;
  top: 50%;
  left: 50%;
  display: grid;
  place-items: center;
  width: 2.5rem;
  height: 2.5rem;
  border-radius: var(--radius-pill);
  color: #ffffff;
  background: rgba(0, 0, 0, 0.56);
  transform: translate(-50%, -50%);
}

.comment-form {
  margin: var(--space-3) 0 var(--space-4);
}

.comment-form-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  margin-top: var(--space-2);
}

.char-count,
.no-comments {
  color: var(--ink-muted);
  font-size: var(--text-xs);
}

.btn-sm {
  min-height: 36px;
  padding: 0.4rem 0.85rem;
  font-size: var(--text-xs);
}

.comments-list {
  display: grid;
  gap: var(--space-3);
}

.comment-item,
.reply-item,
.reply-form {
  padding: var(--space-3) var(--space-4);
  border: 1px solid var(--line-subtle);
  border-radius: var(--radius-sm);
  background: var(--surface-low);
}

.comment-header {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  margin-bottom: var(--space-1);
  color: var(--ink-muted);
  font-size: var(--text-xs);
}

.comment-header strong {
  color: var(--rose-bright);
  font-weight: 600;
}

.comment-content {
  margin: 0;
  color: var(--ink);
  line-height: var(--leading-normal);
  white-space: pre-wrap;
}

.comment-actions,
.reply-form-btns {
  display: flex;
  gap: var(--space-2);
  margin-top: var(--space-2);
}

.comment-reply-btn,
.comment-delete-btn {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
  padding: 0.2rem 0.45rem;
  border: 1px solid transparent;
  color: var(--ink-muted);
  background: transparent;
  font-size: var(--text-xs);
}

.comment-reply-btn:hover {
  color: var(--rose-bright);
}

.comment-delete-btn:hover {
  color: var(--danger);
}

.replies-list {
  display: grid;
  gap: var(--space-2);
  margin-top: var(--space-3);
  margin-left: var(--space-5);
  padding-left: var(--space-3);
  border-left: 2px solid var(--line);
}

/* 全屏照片预览保持影院级暗底 */
.preview-overlay {
  position: fixed;
  inset: 0;
  z-index: 100;
  display: flex;
  align-items: center;
  justify-content: center;
  padding:
    max(var(--space-3), var(--safe-top))
    max(var(--space-3), var(--safe-right))
    max(var(--space-3), var(--safe-bottom))
    max(var(--space-3), var(--safe-left));
  background: var(--lightbox-bg);
  backdrop-filter: blur(14px);
}

.preview-content {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  width: min(96vw, 1400px);
  max-height: calc(100vh - 1rem);
}

.preview-image-wrapper {
  display: flex;
  align-items: center;
  justify-content: center;
  max-width: 100%;
  max-height: calc(100vh - 1rem);
  transition: transform var(--dur-slow) var(--ease-out);
}

.preview-image {
  max-width: 100%;
  max-height: calc(100vh - 1rem);
  border-radius: var(--radius-md);
  object-fit: contain;
}

/* 预览舞台：宽高在打开瞬间按缩略图比例算好，加载中不塌陷、不跳版 */
.preview-media {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  max-width: 100%;
  max-height: calc(100vh - 1rem);
  border-radius: var(--radius-md);
  overflow: hidden;
}

.preview-media .preview-image {
  width: 100%;
  height: 100%;
  max-width: 100%;
  max-height: 100%;
  border-radius: var(--radius-md);
}

/* 底层：已加载的缩略图模糊放大占位 */
.preview-media__blur {
  position: absolute;
  inset: 0;
  filter: blur(18px) saturate(1.05);
  transform: scale(1.04);
  opacity: 0.95;
  pointer-events: none;
}

/* 上层：预览档 / 高分图，加载完淡入 */
.preview-media__full {
  position: relative;
  opacity: 0;
  transition: opacity 320ms var(--ease-out);
}

.preview-media__full.is-ready {
  opacity: 1;
}

.preview-media__hires {
  position: absolute;
  inset: 0;
  z-index: 1;
}

@media (prefers-reduced-motion: reduce) {
  .preview-media__full {
    opacity: 1;
    transition: none;
  }
}

.preview-close,
.zoom-btn,
.preview-nav {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 1px solid rgba(255, 255, 255, 0.22);
  color: #ffffff;
  background: rgba(0, 0, 0, 0.52);
}

.preview-close {
  position: absolute;
  top: var(--space-2);
  right: var(--space-2);
  z-index: 3;
  width: var(--touch-min);
  height: var(--touch-min);
  border-radius: var(--radius-pill);
}

.zoom-controls {
  position: absolute;
  top: var(--space-2);
  left: 50%;
  z-index: 3;
  display: flex;
  align-items: center;
  gap: var(--space-1);
  padding: var(--space-1) var(--space-2);
  border-radius: var(--radius-pill);
  background: rgba(0, 0, 0, 0.58);
  transform: translateX(-50%);
}

.zoom-btn {
  width: 32px;
  height: 32px;
  border-radius: var(--radius-pill);
}

.zoom-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.zoom-level {
  min-width: 2.5rem;
  color: #ffffff;
  font-size: var(--text-xs);
  text-align: center;
}

.preview-nav {
  position: absolute;
  top: 50%;
  z-index: 2;
  width: var(--touch-min);
  height: var(--touch-min);
  border-radius: var(--radius-pill);
  transform: translateY(-50%);
}

.preview-nav--prev {
  left: var(--space-3);
}

.preview-nav--next {
  right: var(--space-3);
}

.preview-counter {
  position: absolute;
  bottom: var(--space-3);
  left: 50%;
  padding: 0.25rem 0.75rem;
  border-radius: var(--radius-pill);
  color: #ffffff;
  background: rgba(0, 0, 0, 0.56);
  font-size: var(--text-xs);
  transform: translateX(-50%);
}

@media (max-width: 599px) {
  .detail-header,
  .header-actions,
  .comment-form-actions {
    flex-direction: column;
    align-items: stretch;
  }

  .title-wrap {
    align-items: flex-start;
  }

  .photos-grid {
    grid-template-columns: repeat(auto-fit, minmax(min(150px, 100%), 1fr));
  }
}
</style>
