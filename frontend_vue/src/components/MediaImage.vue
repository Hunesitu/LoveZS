<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ImageOff } from 'lucide-vue-next'

interface Props {
  src?: string
  alt?: string
  /** 加载失败时显示的文字，默认「图片暂时无法显示」 */
  fallbackText?: string
}

const props = withDefaults(defineProps<Props>(), {
  src: '',
  alt: '',
  fallbackText: '图片暂时无法显示',
})

const failed = ref(false)

watch(
  () => props.src,
  () => {
    failed.value = false
  },
)

const showFallback = computed(() => !props.src || failed.value)

const onError = () => {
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
    :src="src"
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
