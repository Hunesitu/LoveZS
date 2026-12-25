<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { Heart, LogIn } from 'lucide-vue-next'
import { useUserStore } from '@/stores/user'
import { useUiStore } from '@/stores/ui'
import { login } from '@/api/auth'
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
    <section class="auth-card">
      <div class="auth-header">
        <span class="brand-mark"><Heart :size="20" fill="currentColor" /></span>
        <div class="logo">LoveZs</div>
        <p class="romance-kicker">Private Premiere</p>
        <h1>欢迎回来</h1>
        <p>今晚的放映即将开始，<br />登录回到你们的回忆空间。</p>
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
  padding: 1.5rem;
  overflow: hidden;
}

.auth-page::before {
  content: '';
  position: absolute;
  inset: 0;
  background:
    radial-gradient(circle at 20% 18%, rgba(255, 154, 200, 0.18), transparent 26%),
    radial-gradient(circle at 82% 22%, rgba(245, 200, 143, 0.12), transparent 28%),
    linear-gradient(135deg, rgba(5, 5, 11, 0.2), rgba(42, 18, 42, 0.28));
  animation: filmDrift 9s ease-in-out infinite alternate;
}

.auth-card {
  position: relative;
  width: min(100%, 420px);
  padding: 2.4rem;
  border: 1px solid rgba(245, 200, 143, 0.16);
  border-radius: var(--radius-xl);
  background:
    linear-gradient(135deg, rgba(28, 18, 38, 0.92), rgba(7, 7, 13, 0.92)),
    radial-gradient(circle at 50% 0%, rgba(245, 200, 143, 0.15), transparent 42%);
  box-shadow: var(--shadow-lg), var(--shadow-glow);
  backdrop-filter: blur(20px);
  animation: revealIn 520ms ease both;
}

.auth-header {
  margin-bottom: 2rem;
  text-align: center;
}

.brand-mark {
  display: inline-grid;
  width: 42px;
  height: 42px;
  margin-bottom: 0.8rem;
  place-items: center;
  border-radius: 50%;
  color: #fff;
  background: radial-gradient(circle at 36% 30%, #ffe2ef 0 20%, #ff7cb7 45%, #ee4fa1 100%);
  box-shadow: var(--shadow-glow);
}

.logo {
  color: #fff;
  font-size: 1.35rem;
  font-weight: 900;
}

.auth-header h1 {
  margin: 0.75rem 0 0.45rem;
  color: var(--ink);
  font-family: var(--font-serif);
  font-size: 1.7rem;
}

.auth-header .romance-kicker {
  justify-content: center;
  margin-top: var(--space-3);
}

.auth-header .romance-kicker::after {
  content: '';
  width: 28px;
  height: 1px;
  background: linear-gradient(270deg, var(--gold), transparent);
}

.auth-header p,
.auth-link {
  margin: 0;
  color: var(--ink-soft);
}

.auth-header p {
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
  color: var(--rose-bright);
  background: transparent;
  font-size: var(--text-xs);
  font-weight: 800;
  transform: translateY(-50%);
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
  color: var(--rose-bright);
  background: transparent;
  font-weight: 800;
}
</style>
