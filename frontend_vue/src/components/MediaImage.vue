<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ImageOff } from 'lucide-vue-next'

interface Props {
  src?: string
  alt?: string
  /** 加载失败时显示的文字，默认「图片暂时无法显示」 */
  fallbackText?: string
  /** 主 src 加载失败时回退的备用地址（例如小尺寸缩略图缺失时回退到标准缩略图） */
  fallbackSrc?: string
  /** 图片加载完成后淡入（默认 true；设 false 则加载完直接显示） */
  fade?: boolean
  /** 立即加载并提高优先级（用于首屏主图） */
  eager?: boolean
  /** 响应式候选（w 描述符），与 sizes 配合使用；回退到 fallbackSrc 时忽略 */
  srcset?: string
  sizes?: string
}

const props = withDefaults(defineProps<Props>(), {
  src: '',
  alt: '',
  fallbackText: '图片暂时无法显示',
  fallbackSrc: '',
  fade: true,
  eager: false,
  srcset: '',
  sizes: '',
})

const failed = ref(false)
const usedFallback = ref(false)
const loaded = ref(false)
const imgEl = ref<HTMLImageElement | null>(null)

watch(
  () => props.src,
  () => {
    failed.value = false
    usedFallback.value = false
    loaded.value = false
  },
)

const currentSrc = computed(() => {
  if (usedFallback.value && props.fallbackSrc) return props.fallbackSrc
  return props.src
})

const showFallback = computed(() => !currentSrc.value || failed.value)

const onError = () => {
  if (props.fallbackSrc && !usedFallback.value && props.fallbackSrc !== props.src) {
    usedFallback.value = true
    return
  }
  failed.value = true
}

const onLoad = () => {
  loaded.value = true
}

onMounted(() => {
  // 缓存命中时图片可能已经完成解码：直接标记为已加载，避免淡入动画白跑
  const el = imgEl.value
  if (el && el.complete && el.naturalWidth > 0) loaded.value = true
})
</script>

<template>
  <div v-if="showFallback" class="media-fallback" role="img" :aria-label="alt || fallbackText">
    <ImageOff :size="20" />
    <span>{{ fallbackText }}</span>
  </div>
  <img
    v-else
    ref="imgEl"
    :src="currentSrc"
    :srcset="usedFallback ? undefined : srcset || undefined"
    :sizes="usedFallback ? undefined : sizes || undefined"
    :alt="alt"
    class="media-img"
    :class="{ 'mi-fade': fade, 'is-loaded': loaded }"
    :loading="eager ? 'eager' : 'lazy'"
    :fetchpriority="eager ? 'high' : undefined"
    decoding="async"
    @load="onLoad"
    @error="onError"
  />
</template>

<style scoped>
.media-img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
  /* 图片数据到达前的柔和占位底色（父容器也会透出） */
  background: linear-gradient(135deg, var(--surface-low), var(--surface-container));
}

/* 加载完成前保持透明，加载后淡入（只动 opacity，不触发布局） */
.media-img.mi-fade {
  opacity: 0;
}

.media-img.mi-fade.is-loaded {
  opacity: 1;
  transition: opacity 380ms var(--ease-out);
}

.media-fallback {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--space-2);
  width: 100%;
  height: 100%;
  min-height: 4rem;
  padding: var(--space-2);
  color: var(--ink-muted);
  background: var(--surface-low);
  font-size: var(--text-xs);
  text-align: center;
}

@media (prefers-reduced-motion: reduce) {
  .media-img.mi-fade {
    opacity: 1;
  }

  .media-img.mi-fade.is-loaded {
    transition: none;
  }
}
</style>
