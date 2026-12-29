<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Save, Upload, X } from 'lucide-vue-next'
import dayjs from 'dayjs'
import { useDiaries } from '@/composables/useDiaries'
import { useUiStore } from '@/stores/ui'
import diaryService from '@/api/diary'
import photoService from '@/api/photo'
import { getMediaUrl, getSmallThumbUrl, isVideo } from '@/utils/media'
import { MOOD_EMOJIS, MOOD_LABELS, type CreateDiaryRequest, type Diary, type Mood, type Photo } from '@/types'

const router = useRouter()
const route = useRoute()
const uiStore = useUiStore()
const { createDiary, updateDiary } = useDiaries()

const isEditMode = computed(() => Boolean(route.params.id))
const diaryId = computed(() => Number(route.params.id))
const formData = ref<CreateDiaryRequest>({
  title: '',
  content: '',
  mood: 'happy',
  category: '生活',
  date: dayjs().format('YYYY-MM-DD'),
  is_public: true,
  photo_ids: [],
})

const isSubmitting = ref(false)
const isPageLoading = ref(false)
const uploadedPhotos = ref<Photo[]>([])
const isUploading = ref(false)
const isSelectMode = ref(false)
const selectedPhotoIds = ref<Set<number>>(new Set())
const showMoveDialog = ref(false)
const targetDiaryId = ref<number | null>(null)
const availableDiaries = ref<Diary[]>([])
const isMoving = ref(false)
const draggedPhotoId = ref<number | null>(null)
const dragOverPhotoId = ref<number | null>(null)
let longPressTimer: ReturnType<typeof setTimeout> | null = null
let pressStartX = 0
let pressStartY = 0

const moodOptions = Object.entries(MOOD_LABELS).map(([value, label]) => ({
  value: value as Mood,
  label,
  emoji: MOOD_EMOJIS[value as Mood],
}))
const categoryOptions = ['生活', '工作', '学习', '旅行', '美食', '运动', '娱乐', '其他']
const selectedCount = computed(() => selectedPhotoIds.value.size)
const uploadProgressText = ref('')

const MAX_IMAGE_SIZE = 10 * 1024 * 1024
const MAX_VIDEO_SIZE = 100 * 1024 * 1024
const MAX_BATCH_FILES = 8
const MAX_BATCH_SIZE = 80 * 1024 * 1024

const validateMediaFiles = (files: File[]) => {
  const validFiles: File[] = []
  const rejectedFiles: string[] = []

  files.forEach((file) => {
    const isImage = file.type.startsWith('image/')
    const isVideoFile = file.type.startsWith('video/')

    if (!isImage && !isVideoFile) {
      rejectedFiles.push(`${file.name} 不是图片或视频`)
      return
    }

    const maxSize = isImage ? MAX_IMAGE_SIZE : MAX_VIDEO_SIZE
    if (file.size > maxSize) {
      rejectedFiles.push(`${file.name} 超过 ${isImage ? '10MB' : '100MB'}`)
      return
    }

    validFiles.push(file)
  })

  return { validFiles, rejectedFiles }
}

const chunkFiles = (files: File[]) => {
  const batches: File[][] = []
  let currentBatch: File[] = []
  let currentSize = 0

  files.forEach((file) => {
    const wouldExceedFiles = currentBatch.length >= MAX_BATCH_FILES
    const wouldExceedSize = currentSize > 0 && currentSize + file.size > MAX_BATCH_SIZE

    if (wouldExceedFiles || wouldExceedSize) {
      batches.push(currentBatch)
      currentBatch = []
      currentSize = 0
    }

    currentBatch.push(file)
    currentSize += file.size
  })

  if (currentBatch.length) {
    batches.push(currentBatch)
  }

  return batches
}

const loadDiaryForEdit = async () => {
  if (!isEditMode.value) return
  if (!Number.isFinite(diaryId.value)) {
    uiStore.showToast('日记参数错误', 'error')
    router.push('/diaries')
    return
  }

  isPageLoading.value = true
  try {
    const response = await diaryService.getDiary(diaryId.value)
    const diary = response.diary
    formData.value = {
      title: diary.title,
      content: diary.content,
      mood: diary.mood,
      category: diary.category,
      date: diary.date,
      is_public: diary.is_public !== false,
      photo_ids: (diary.attached_photos || []).map(photo => photo.id),
    }
    uploadedPhotos.value = [...(diary.attached_photos || [])]
  } catch (error) {
    console.error('Load diary detail error:', error)
    uiStore.showToast('加载日记失败', 'error')
    router.push('/diaries')
  } finally {
    isPageLoading.value = false
  }
}

const uploadMediaFiles = async (files: File[]) => {
  if (!files.length) return

  const { validFiles, rejectedFiles } = validateMediaFiles(files)
  if (rejectedFiles.length) {
    uiStore.showToast(`已跳过 ${rejectedFiles.length} 个文件：${rejectedFiles[0]}`, 'warning')
  }
  if (!validFiles.length) return

  const batches = chunkFiles(validFiles)
  let uploadedCount = 0

  isUploading.value = true
  try {
    for (const [index, batch] of batches.entries()) {
      uploadProgressText.value = batches.length > 1
        ? `正在上传第 ${index + 1}/${batches.length} 批`
        : '上传中...'

      const uploadFormData = new FormData()
      batch.forEach(file => uploadFormData.append('photos', file))
      const response = await photoService.uploadPhotos(uploadFormData)
      const newPhotos = response.photos || []
      uploadedPhotos.value = [...uploadedPhotos.value, ...newPhotos]
      const ids = new Set(formData.value.photo_ids || [])
      newPhotos.forEach(photo => ids.add(photo.id))
      formData.value.photo_ids = Array.from(ids)
      uploadedCount += newPhotos.length
    }

    uiStore.showToast(`已上传 ${uploadedCount} 个文件`, 'success')
  } catch (error) {
    console.error('Upload media error:', error)
    uiStore.showToast('文件上传失败，请稍后重试', 'error')
  } finally {
    isUploading.value = false
    uploadProgressText.value = ''
  }
}

const handleSelectPhotos = async (event: Event) => {
  const input = event.target as HTMLInputElement
  await uploadMediaFiles(input.files ? Array.from(input.files) : [])
  input.value = ''
}

const handlePaste = async (event: ClipboardEvent) => {
  const items = event.clipboardData?.items
  if (!items) return
  const files: File[] = []
  for (const item of Array.from(items)) {
    if (item.type.startsWith('image/') || item.type.startsWith('video/')) {
      const file = item.getAsFile()
      if (file) files.push(file)
    }
  }
  if (files.length) {
    event.preventDefault()
    await uploadMediaFiles(files)
  }
}

const removeAttachedPhoto = (photoId: number) => {
  uploadedPhotos.value = uploadedPhotos.value.filter(photo => photo.id !== photoId)
  formData.value.photo_ids = (formData.value.photo_ids || []).filter(id => id !== photoId)
}

const syncPhotoOrder = () => {
  formData.value.photo_ids = uploadedPhotos.value.map(photo => photo.id)
}

const startPhotoPress = (photoId: number, event: PointerEvent) => {
  if (isSelectMode.value || event.button !== 0) return
  endPhotoPress()
  pressStartX = event.clientX
  pressStartY = event.clientY
  window.addEventListener('pointermove', movePhotoPress, { passive: false })
  window.addEventListener('pointerup', endPhotoPress, { once: true })
  window.addEventListener('pointercancel', endPhotoPress, { once: true })
  longPressTimer = setTimeout(() => {
    draggedPhotoId.value = photoId
    dragOverPhotoId.value = photoId
  }, 350)
}

const movePhotoPress = (event: PointerEvent) => {
  if (draggedPhotoId.value === null) {
    const distance = Math.hypot(event.clientX - pressStartX, event.clientY - pressStartY)
    if (distance > 10) endPhotoPress()
    return
  }
  event.preventDefault()
  const target = document.elementFromPoint(event.clientX, event.clientY)?.closest<HTMLElement>('[data-photo-id]')
  const targetId = Number(target?.dataset.photoId)
  if (!Number.isFinite(targetId) || targetId === draggedPhotoId.value) return

  const fromIndex = uploadedPhotos.value.findIndex(photo => photo.id === draggedPhotoId.value)
  const toIndex = uploadedPhotos.value.findIndex(photo => photo.id === targetId)
  if (fromIndex < 0 || toIndex < 0) return
  const reordered = [...uploadedPhotos.value]
  const [moved] = reordered.splice(fromIndex, 1)
  if (!moved) return
  reordered.splice(toIndex, 0, moved)
  uploadedPhotos.value = reordered
  dragOverPhotoId.value = targetId
  syncPhotoOrder()
}

const endPhotoPress = () => {
  if (longPressTimer) clearTimeout(longPressTimer)
  longPressTimer = null
  draggedPhotoId.value = null
  dragOverPhotoId.value = null
  window.removeEventListener('pointermove', movePhotoPress)
  window.removeEventListener('pointerup', endPhotoPress)
  window.removeEventListener('pointercancel', endPhotoPress)
}

const toggleSelectMode = () => {
  isSelectMode.value = !isSelectMode.value
  if (!isSelectMode.value) selectedPhotoIds.value = new Set()
}

const togglePhotoSelect = (id: number) => {
  const selected = new Set(selectedPhotoIds.value)
  selected.has(id) ? selected.delete(id) : selected.add(id)
  selectedPhotoIds.value = selected
}

const deleteSelected = () => {
  const ids = selectedPhotoIds.value
  uploadedPhotos.value = uploadedPhotos.value.filter(photo => !ids.has(photo.id))
  formData.value.photo_ids = (formData.value.photo_ids || []).filter(id => !ids.has(id))
  selectedPhotoIds.value = new Set()
  isSelectMode.value = false
}

const openMoveDialog = async () => {
  try {
    const response = await diaryService.getDiaries({ page_size: 100 })
    availableDiaries.value = response.diaries.filter(diary => diary.id !== diaryId.value)
  } catch {
    availableDiaries.value = []
  }
  targetDiaryId.value = null
  showMoveDialog.value = true
}

const confirmMove = async () => {
  if (!targetDiaryId.value) return
  isMoving.value = true
  try {
    const ids = [...selectedPhotoIds.value]
    await diaryService.attachPhotos(targetDiaryId.value, ids)
    uploadedPhotos.value = uploadedPhotos.value.filter(photo => !selectedPhotoIds.value.has(photo.id))
    formData.value.photo_ids = (formData.value.photo_ids || []).filter(id => !selectedPhotoIds.value.has(id))
    selectedPhotoIds.value = new Set()
    isSelectMode.value = false
    showMoveDialog.value = false
    uiStore.showToast(`已移动 ${ids.length} 个文件`, 'success')
  } catch {
    uiStore.showToast('移动失败，请重试', 'error')
  } finally {
    isMoving.value = false
  }
}

const saveDiary = async () => {
  if (!formData.value.title.trim()) {
    uiStore.showToast('请输入日记标题', 'warning')
    return
  }

  isSubmitting.value = true
  try {
    const payload = {
      ...formData.value,
      photo_ids: [...(formData.value.photo_ids || [])],
    }
    const savedDiary = isEditMode.value
      ? await updateDiary(diaryId.value, payload)
      : await createDiary(payload)
    uiStore.showToast(isEditMode.value ? '日记更新成功' : '日记保存成功', 'success')
    router.push(`/diaries/${savedDiary.id}`)
  } catch (error) {
    console.error('Save diary error:', error)
    uiStore.showToast('保存失败，请稍后重试', 'error')
  } finally {
    isSubmitting.value = false
  }
}

const goBack = () => {
  if (isEditMode.value && Number.isFinite(diaryId.value)) {
    router.push(`/diaries/${diaryId.value}`)
    return
  }
  router.push('/diaries')
}

onMounted(loadDiaryForEdit)
onUnmounted(endPhotoPress)
</script>

<template>
  <div class="diary-editor-page page-narrow">
    <div class="page-header">
      <div>
        <p class="romance-kicker">Write The Next Scene</p>
        <h1 class="page-title">{{ isEditMode ? '编辑日记' : '写日记' }}</h1>
        <p class="page-subtitle">把今天的光、声音和心跳，慢慢写进这一幕。</p>
      </div>
      <div class="header-actions">
        <button type="button" class="btn-secondary" @click="goBack">
          <X :size="16" />
          取消
        </button>
        <button type="button" class="btn-primary" :disabled="isSubmitting" @click="saveDiary">
          <Save :size="16" />
          {{ isSubmitting ? '保存中...' : '保存' }}
        </button>
      </div>
    </div>

    <div v-if="isPageLoading" class="loading-container glass-card">
      <div class="spinner"></div>
    </div>

    <form v-else class="editor-form cinematic-frame" @submit.prevent="saveDiary">
      <div class="form-group">
        <label class="form-label" for="diary-title">标题</label>
        <input id="diary-title" v-model="formData.title" type="text" class="input-field" placeholder="比如：今晚的风也很温柔" />
      </div>

      <div class="form-row">
        <div class="form-group">
          <label class="form-label" for="diary-date">日期</label>
          <input id="diary-date" v-model="formData.date" type="date" class="input-field" />
        </div>
        <div class="form-group">
          <label class="form-label" for="diary-mood">心情</label>
          <select id="diary-mood" v-model="formData.mood" class="input-field">
            <option v-for="mood in moodOptions" :key="mood.value" :value="mood.value">
              {{ mood.emoji }} {{ mood.label }}
            </option>
          </select>
        </div>
      </div>

      <div class="form-row">
        <div class="form-group">
          <label class="form-label" for="diary-category">分类</label>
          <select id="diary-category" v-model="formData.category" class="input-field">
            <option v-for="category in categoryOptions" :key="category" :value="category">{{ category }}</option>
          </select>
        </div>
        <div class="form-group">
          <label class="form-label">可见性</label>
          <div class="visibility-toggle">
            <label class="radio-option" :class="{ active: formData.is_public !== false }">
              <input v-model="formData.is_public" type="radio" :value="true" />
              <span>公开</span>
            </label>
            <label class="radio-option" :class="{ active: formData.is_public === false }">
              <input v-model="formData.is_public" type="radio" :value="false" />
              <span>私密</span>
            </label>
          </div>
        </div>
      </div>

      <div class="form-group">
        <label class="form-label" for="diary-content">内容</label>
        <textarea
          id="diary-content"
          v-model="formData.content"
          class="content-textarea"
          placeholder="写下这一幕发生了什么，也写下你想留住的心情..."
          rows="12"
          @paste="handlePaste"
        />
        <p class="help-text">支持 Markdown，可直接粘贴图片或视频上传；素材会成为这篇日记的电影胶片。</p>
      </div>

      <div class="form-group">
        <div class="photo-toolbar">
          <label class="form-label">添加图片或视频胶片</label>
          <div v-if="isEditMode && uploadedPhotos.length > 0" class="photo-actions">
            <button v-if="!isSelectMode" type="button" class="btn-secondary btn-compact" @click="toggleSelectMode">选择</button>
            <template v-else>
              <button type="button" class="btn-secondary btn-compact danger-text" :disabled="selectedCount === 0" @click="deleteSelected">
                删除 {{ selectedCount }}
              </button>
              <button type="button" class="btn-secondary btn-compact" :disabled="selectedCount === 0" @click="openMoveDialog">
                移动 {{ selectedCount }}
              </button>
              <button type="button" class="btn-secondary btn-compact" @click="toggleSelectMode">取消</button>
            </template>
          </div>
        </div>

        <div class="upload-card">
          <input id="diary-photo-input" type="file" accept="image/*,video/*" multiple class="photo-input" @change="handleSelectPhotos" />
          <label for="diary-photo-input" class="btn-upload" :class="{ disabled: isUploading }">
            <Upload :size="16" />
            {{ isUploading ? uploadProgressText || '上传中...' : '选择图片或视频，让画面入镜' }}
          </label>
        </div>

        <div v-if="uploadedPhotos.length > 0" class="attached-list">
          <div
            v-for="photo in uploadedPhotos"
            :key="photo.id"
            class="attached-item"
            :class="{ selected: selectedPhotoIds.has(photo.id), 'select-mode': isSelectMode, dragging: draggedPhotoId === photo.id, 'drag-over': dragOverPhotoId === photo.id }"
            :data-photo-id="photo.id"
            @click="isSelectMode ? togglePhotoSelect(photo.id) : undefined"
            @pointerdown="event => startPhotoPress(photo.id, event)"
            @contextmenu.prevent
          >
            <video v-if="isVideo(photo)" :src="getMediaUrl(photo, 'thumbnail')" class="attached-image" muted preload="metadata" draggable="false" @dragstart.prevent />
            <img v-else :src="getSmallThumbUrl(photo) || getMediaUrl(photo, 'thumbnail')" :alt="photo.original_name" class="attached-image" loading="lazy" decoding="async" draggable="false" @dragstart.prevent />
            <div v-if="isSelectMode" class="select-overlay">
              <span class="select-check">{{ selectedPhotoIds.has(photo.id) ? '✓' : '' }}</span>
            </div>
            <button v-if="!isSelectMode" type="button" class="attached-remove" @pointerdown.stop @click="removeAttachedPhoto(photo.id)">移除</button>
          </div>
        </div>
      </div>
    </form>

    <div v-if="showMoveDialog" class="move-dialog-overlay" @click.self="showMoveDialog = false">
      <div class="move-dialog">
        <h2 class="section-title">选择目标日记</h2>
        <div class="diary-select-list">
          <button
            v-for="diary in availableDiaries"
            :key="diary.id"
            type="button"
            class="diary-select-item"
            :class="{ active: targetDiaryId === diary.id }"
            @click="targetDiaryId = diary.id"
          >
            <span>{{ diary.title }}</span>
            <small>{{ diary.date }}</small>
          </button>
          <p v-if="availableDiaries.length === 0" class="no-diaries">暂无其他日记</p>
        </div>
        <div class="move-dialog-actions">
          <button type="button" class="btn-secondary" @click="showMoveDialog = false">取消</button>
          <button type="button" class="btn-primary" :disabled="!targetDiaryId || isMoving" @click="confirmMove">
            {{ isMoving ? '移动中...' : '确认移动' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.header-actions {
  display: flex;
  gap: 0.75rem;
}

.editor-form {
  padding: 1.25rem;
}

.editor-form::before {
  opacity: 0.34;
}

.content-textarea {
  min-height: 220px;
  resize: vertical;
  line-height: 1.7;
}

.help-text {
  margin: 0.5rem 0 0;
  color: var(--ink-soft);
  font-size: 0.78rem;
}

.visibility-toggle,
.photo-actions,
.move-dialog-actions {
  display: flex;
  gap: 0.6rem;
}

.radio-option {
  display: inline-flex;
  flex: 1;
  align-items: center;
  justify-content: center;
  min-height: var(--touch-min);
  border: 1px solid var(--line);
  border-radius: var(--radius-sm);
  color: var(--ink-soft);
  background: var(--surface-low);
  cursor: pointer;
}

.radio-option input {
  display: none;
}

.radio-option.active {
  color: var(--rose-on-container);
  border-color: var(--line-strong);
  background: var(--rose-container);
  font-weight: 600;
}

.photo-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  margin-bottom: var(--space-2);
}

.btn-compact {
  min-height: 36px;
  padding: 0.35rem 0.75rem;
  font-size: var(--text-xs);
}

.danger-text {
  color: var(--danger);
}

.photo-input {
  display: none;
}

.upload-card {
  display: flex;
  padding: var(--space-4);
  border: 1px dashed var(--line-strong);
  border-radius: var(--radius-md);
  background: var(--gold-soft);
}

.btn-upload.disabled {
  opacity: 0.55;
  cursor: not-allowed;
  pointer-events: none;
}

.attached-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(112px, 1fr));
  gap: var(--space-3);
  margin-top: var(--space-4);
}

.attached-item {
  position: relative;
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: var(--radius-sm);
  background: var(--surface-container);
  transition: transform var(--dur-base) var(--ease-out), border-color var(--dur-base) var(--ease-out), box-shadow var(--dur-base) var(--ease-out);
  touch-action: pan-y;
  user-select: none;
}

.attached-item:hover {
  border-color: var(--line-strong);
  box-shadow: var(--shadow-sm);
  transform: translateY(-2px);
}

.attached-item.select-mode {
  cursor: pointer;
}

.attached-item.selected {
  border-color: var(--rose);
  box-shadow: var(--shadow-focus);
}

.attached-item.dragging {
  z-index: 2;
  cursor: grabbing;
  opacity: 0.72;
  border-color: var(--rose);
  transform: scale(1.03);
  touch-action: none;
}

.attached-item.drag-over {
  box-shadow: var(--shadow-focus);
}

.attached-image {
  width: 100%;
  aspect-ratio: 1 / 1;
  object-fit: cover;
}

.attached-remove {
  width: 100%;
  min-height: 36px;
  border: 0;
  border-top: 1px solid var(--line);
  color: var(--ink-soft);
  background: var(--surface-low);
  font-size: var(--text-xs);
}

.attached-remove:hover {
  color: var(--danger);
  background: var(--danger-soft);
}

.select-overlay {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: flex-start;
  justify-content: flex-end;
  padding: var(--space-2);
  background: rgba(0, 0, 0, 0.22);
}

.select-check {
  display: grid;
  place-items: center;
  width: 1.5rem;
  height: 1.5rem;
  border: 2px solid #ffffff;
  border-radius: var(--radius-pill);
  color: var(--on-accent);
  background: var(--rose);
  font-size: var(--text-xs);
}

.move-dialog-overlay {
  position: fixed;
  inset: 0;
  z-index: 200;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: var(--space-4);
  background: var(--scrim);
  backdrop-filter: blur(8px);
}

.move-dialog {
  display: flex;
  flex-direction: column;
  width: min(100%, 420px);
  max-height: 80vh;
  padding: var(--space-5);
  border: 1px solid var(--line);
  border-radius: var(--radius-lg);
  background: var(--panel-strong);
  box-shadow: var(--shadow-lg);
}

.diary-select-list {
  display: grid;
  gap: var(--space-2);
  max-height: 48vh;
  margin: var(--space-4) 0;
  overflow-y: auto;
}

.diary-select-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  min-height: var(--touch-min);
  padding: var(--space-3) var(--space-4);
  border: 1px solid var(--line);
  border-radius: var(--radius-sm);
  color: var(--ink);
  background: var(--surface-low);
}

.diary-select-item.active,
.diary-select-item:hover {
  border-color: var(--line-strong);
  background: var(--rose-container);
  color: var(--rose-on-container);
}

.diary-select-item span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.diary-select-item small,
.no-diaries {
  color: var(--ink-muted);
}

@media (max-width: 599px) {
  .header-actions,
  .visibility-toggle,
  .photo-toolbar,
  .move-dialog-actions {
    flex-direction: column;
    align-items: stretch;
  }
}
</style>
