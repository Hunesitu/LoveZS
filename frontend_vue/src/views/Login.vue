<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { Heart, LogIn } from 'lucide-vue-next'
import { useUserStore } from '@/stores/user'
import { useUiStore } from '@/stores/ui'
import { login } from '@/api/auth'
import { emitFx } from '@/utils/fxBus'
import type { LoginRequest } from '@/types'

const router = useRouter()
const userStore = useUserStore()
const uiStore = useUiStore()

const formData = ref<LoginRequest>({ username: '', password: '' })
const isSubmitting = ref(false)
const showPassword = ref(false)

const validateForm = () => {
  if (!formData.value.username.trim()) {
    uiStore.showToast('请输入用户名', 'error')
    return false
  }
  if (!formData.value.password) {
    uiStore.showToast('请输入密码', 'error')
    return false
  }
  return true
}

const handleLogin = async () => {
  if (!validateForm()) return

  isSubmitting.value = true
  try {
    const response = await login(formData.value)
    if (response.success && response.data) {
      userStore.login(response.data.token, response.data.user)
      emitFx({ type: 'hearts', x: window.innerWidth / 2, y: window.innerHeight / 2, count: 24 })
      uiStore.showToast('登录成功', 'success')
      const redirect = router.currentRoute.value.query.redirect as string
      router.push(redirect || '/')
    }
  } catch (error: any) {
    console.error('Login error:', error)
    uiStore.showToast(error.response?.data?.message || error.response?.data?.detail || '登录失败', 'error')
  } finally {
    isSubmitting.value = false
  }
}
</script>

<template>
  <main class="auth-page">
    <section v-tilt="4" class="auth-card">
      <div class="auth-header">
        <span class="brand-mark"><Heart :size="20" fill="currentColor" /></span>
        <div class="logo">LoveZs</div>
        <p class="romance-kicker">Private Journal</p>
        <h1>欢迎回来</h1>
        <p class="auth-subtitle">我们的私人空间已就绪，<br />登录继续翻阅点滴回忆。</p>
      </div>

      <form class="auth-form" @submit.prevent="handleLogin">
        <div class="form-group">
          <label class="form-label" for="username">用户名</label>
          <input id="username" v-model="formData.username" type="text" class="form-input" placeholder="请输入用户名" autocomplete="username" :disabled="isSubmitting" />
        </div>

        <div class="form-group">
          <label class="form-label" for="password">密码</label>
          <div class="password-input">
            <input id="password" v-model="formData.password" :type="showPassword ? 'text' : 'password'" class="form-input" placeholder="请输入密码" autocomplete="current-password" :disabled="isSubmitting" />
            <button type="button" class="toggle-password" tabindex="-1" @click="showPassword = !showPassword">
              {{ showPassword ? '隐藏' : '显示' }}
            </button>
          </div>
        </div>

        <button type="submit" class="btn-primary auth-submit" :disabled="isSubmitting">
          <LogIn :size="18" />
          {{ isSubmitting ? '登录中...' : '登录' }}
        </button>
      </form>

      <p class="auth-link">
        还没有账号？
        <button type="button" @click="router.push('/register')">立即注册</button>
      </p>
    </section>
  </main>
</template>

<style scoped>
.auth-page {
  position: relative;
  display: grid;
  min-height: 100vh;
  place-items: center;
  padding:
    max(var(--space-6), var(--safe-top))
    max(var(--space-6), var(--safe-right))
    max(var(--space-6), var(--safe-bottom))
    max(var(--space-6), var(--safe-left));
  overflow-x: clip;
}

.auth-card {
  position: relative;
  width: min(100%, 420px);
  padding: var(--space-10) var(--space-8);
  border: 1px solid var(--line);
  border-radius: var(--radius-xl);
  background: var(--surface-lowest);
  box-shadow: var(--shadow-lg);
  animation: revealIn var(--dur-reveal) var(--ease-out) both;
}

[data-theme='dark'] .auth-card {
  background: var(--panel);
  backdrop-filter: blur(24px) saturate(180%);
}

.auth-header {
  margin-bottom: var(--space-8);
  text-align: center;
}

.brand-mark {
  display: inline-grid;
  width: 44px;
  height: 44px;
  margin-bottom: var(--space-3);
  place-items: center;
  border-radius: var(--radius-pill);
  color: var(--on-accent);
  background: var(--rose);
  box-shadow: var(--shadow-glow);
}

.logo {
  color: var(--ink);
  font-family: var(--font-serif);
  font-size: var(--text-xl);
  font-weight: 600;
  letter-spacing: 0.02em;
}

.auth-header h1 {
  margin: var(--space-3) 0 var(--space-2);
  color: var(--ink);
  font-family: var(--font-serif);
  font-size: 1.75rem;
  font-weight: 600;
  line-height: var(--leading-tight);
}

.auth-header .romance-kicker {
  justify-content: center;
  margin: var(--space-3) 0 0;
}

.auth-header .romance-kicker::after {
  content: '';
  width: 24px;
  height: 1px;
  background: var(--gold);
  opacity: 0.55;
}

.auth-subtitle,
.auth-link {
  margin: 0;
  color: var(--ink-soft);
}

.auth-subtitle {
  font-size: var(--text-sm);
  line-height: var(--leading-normal);
  text-wrap: balance;
}

.auth-form {
  display: grid;
  gap: var(--space-4);
}

.password-input {
  position: relative;
}

.password-input .form-input {
  padding-right: 3.5rem;
}

.toggle-password {
  position: absolute;
  top: 50%;
  right: var(--space-1);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: var(--touch-min);
  min-height: var(--touch-min);
  padding: 0 var(--space-2);
  border: 0;
  color: var(--rose);
  background: transparent;
  font-size: var(--text-xs);
  font-weight: 600;
  transform: translateY(-50%);
}

.toggle-password:hover {
  color: var(--rose-bright);
}

.auth-submit {
  width: 100%;
  margin-top: var(--space-2);
}

.auth-link {
  margin-top: var(--space-4);
  text-align: center;
  font-size: var(--text-sm);
}

.auth-link button {
  display: inline-flex;
  align-items: center;
  min-height: var(--touch-min);
  padding: 0 var(--space-2);
  border: 0;
  color: var(--rose);
  background: transparent;
  font-weight: 600;
}

.auth-link button:hover {
  color: var(--rose-bright);
}

@media (max-width: 599px) {
  .auth-card {
    padding: var(--space-8) var(--space-6);
  }
}
</style>
