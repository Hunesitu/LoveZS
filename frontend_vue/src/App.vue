<script setup lang="ts">
import { RouterView } from 'vue-router'
import { useUiStore } from '@/stores/ui'

const uiStore = useUiStore()
</script>

<template>
  <RouterView />

  <Transition name="slide-up">
    <div v-if="uiStore.toast.show" class="toast" :class="uiStore.toast.type">
      <span>{{ uiStore.toast.message }}</span>
      <button class="toast-close" type="button" aria-label="关闭通知" @click="uiStore.hideToast">×</button>
    </div>
  </Transition>
</template>

<style>
.toast {
  position: fixed;
  right: 1.5rem;
  bottom: 1.5rem;
  z-index: 9999;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  width: min(92vw, 420px);
  padding: var(--space-4);
  border: 1px solid var(--line);
  border-radius: var(--radius-lg);
  color: var(--ink);
  background: rgba(18, 16, 36, 0.94);
  box-shadow: var(--shadow-lg);
  backdrop-filter: blur(18px);
}

.toast.success {
  border-color: rgba(139, 230, 189, 0.45);
}

.toast.error {
  border-color: rgba(255, 127, 154, 0.55);
}

.toast.info {
  border-color: rgba(159, 200, 255, 0.45);
}

.toast.warning {
  border-color: rgba(245, 200, 143, 0.5);
}

.toast-close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: var(--touch-min);
  height: var(--touch-min);
  margin: calc(var(--space-2) * -1) calc(var(--space-2) * -1) calc(var(--space-2) * -1) 0;
  padding: 0;
  border: 1px solid var(--line);
  border-radius: var(--radius-pill);
  color: var(--ink-soft);
  background: rgba(255, 255, 255, 0.06);
  font-size: var(--text-xl);
  line-height: 1;
}

.toast-close:hover {
  color: var(--rose-bright);
  border-color: var(--line-strong);
}

@media (max-width: 767px) {
  .toast {
    right: max(var(--space-4), var(--safe-right));
    bottom: max(var(--space-4), var(--safe-bottom));
    left: max(var(--space-4), var(--safe-left));
    width: auto;
  }
}
</style>
