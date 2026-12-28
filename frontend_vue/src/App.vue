<script setup lang="ts">
import { RouterView } from 'vue-router'
import AmbientCanvas from '@/components/AmbientCanvas.vue'
import { useUiStore } from '@/stores/ui'

const uiStore = useUiStore()
</script>

<template>
  <AmbientCanvas />

  <div class="app-view-layer">
    <RouterView />
  </div>

  <Transition name="slide-up">
    <div v-if="uiStore.toast.show" class="toast" :class="uiStore.toast.type" role="status" aria-live="polite">
      <span>{{ uiStore.toast.message }}</span>
      <button class="toast-close" type="button" aria-label="关闭通知" @click="uiStore.hideToast">×</button>
    </div>
  </Transition>
</template>

<style>
.app-view-layer {
  position: relative;
  z-index: 1;
}

.toast {
  position: fixed;
  right: var(--space-6);
  bottom: var(--space-6);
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
  background: var(--panel-strong);
  box-shadow: var(--shadow-lg);
  backdrop-filter: blur(24px) saturate(180%);
}

.toast.success {
  border-color: var(--success);
}

.toast.error {
  border-color: var(--danger);
}

.toast.info {
  border-color: var(--info);
}

.toast.warning {
  border-color: var(--warning);
}

.toast-close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 auto;
  width: var(--touch-min);
  height: var(--touch-min);
  margin: calc(var(--space-2) * -1) calc(var(--space-2) * -1) calc(var(--space-2) * -1) 0;
  padding: 0;
  border: 1px solid var(--line);
  border-radius: var(--radius-pill);
  color: var(--ink-soft);
  background: var(--surface-low);
  font-size: var(--text-xl);
  line-height: 1;
  transition: color var(--dur-base) var(--ease-out), border-color var(--dur-base) var(--ease-out), background-color var(--dur-base) var(--ease-out);
}

.toast-close:hover {
  color: var(--rose-bright);
  border-color: var(--line-strong);
  background: var(--surface-container);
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
