<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ImageOff } from 'lucide-vue-next'

interface Props {
  src?: string
  alt?: string
  /** 加载失败时显示的文字，默认「图片暂时无法显示」 */
  fallbackText?: string
  /** 主 src 加载失败时回退的备用地址（例如小尺寸缩略图缺失时回退到标准缩略图） */
  fallbackSrc?: string
}

const props = withDefaults(defineProps<Props>(), {
  src: '',
  alt: '',
  fallbackText: '图片暂时无法显示',
  fallbackSrc: '',
})

const failed = ref(false)
const usedFallback = ref(false)

watch(
  () => props.src,
  () => {
    failed.value = false
    usedFallback.value = false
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
</script>

<template>
  <div v-if="showFallback" class="media-fallback" role="img" :aria-label="alt || fallbackText">
    <ImageOff :size="20" />
    <span>{{ fallbackText }}</span>
  </div>
  <img
    v-else
    :src="currentSrc"
    :alt="alt"
    class="media-img"
    loading="lazy"
    decoding="async"
    @error="onError"
  />
</template>

<style scoped>
.media-img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.media-fallback {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.4rem;
  width: 100%;
  height: 100%;
  min-height: 4rem;
  padding: 0.5rem;
  color: var(--ink-dim, #6b6275);
  background: rgba(255, 255, 255, 0.03);
  font-size: 0.72rem;
  text-align: center;
}
</style>
