<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { Heart, UserPlus } from 'lucide-vue-next'
import { useUserStore } from '@/stores/user'
import { useUiStore } from '@/stores/ui'
import { register } from '@/api/auth'
import { emitFx } from '@/utils/fxBus'
import type { RegisterRequest } from '@/types'

const router = useRouter()
const userStore = useUserStore()
const uiStore = useUiStore()

const formData = ref<RegisterRequest>({ username: '', password: '' })
const confirmPassword = ref('')
const isSubmitting = ref(false)
const showPassword = ref(false)
const showConfirmPassword = ref(false)
const registrationNotice = ref('')

const validateForm = () => {
  if (!formData.value.username.trim()) {
    uiStore.showToast('请输入用户名', 'error')
    return false
  }
  if (formData.value.username.length < 3) {
    uiStore.showToast('用户名至少需要 3 个字符', 'error')
    return false
  }
  if (!formData.value.password) {
    uiStore.showToast('请输入密码', 'error')
    return false
  }
  if (formData.value.password.length < 6) {
    uiStore.showToast('密码至少需要 6 个字符', 'error')
    return false
  }
  if (formData.value.password !== confirmPassword.value) {
    uiStore.showToast('两次密码不一致', 'error')
    return false
  }
  return true
}

const handleRegister = async () => {
  if (!validateForm()) return

  isSubmitting.value = true
  registrationNotice.value = ''
  try {
    const response = await register(formData.value)
    if (response.success && response.data) {
      userStore.login(response.data.token, response.data.user)
      emitFx({ type: 'hearts', x: window.innerWidth / 2, y: window.innerHeight / 2, count: 24 })
      uiStore.showToast('注册成功', 'success')
      router.push('/')
    }
  } catch (error: any) {
    console.error('Register error:', error)
    const status = error.response?.status
    const data = error.response?.data
    const message =
      data?.errors?.username?.[0] ||
      data?.errors?.password?.[0] ||
      data?.message ||
      data?.detail ||
      (status === 403 ? '当前已关闭公开注册，请联系管理员' : '注册失败')
    if (status === 403) {
      registrationNotice.value = message
    }
    uiStore.showToast(message, 'error')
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
        <p class="romance-kicker">First Chapter</p>
        <h1>创建账号</h1>
        <p class="auth-subtitle">创建一间私人空间，<br />开始收藏你们的美好时光。</p>
      </div>

      <p v-if="registrationNotice" class="auth-notice" role="alert">
        {{ registrationNotice }}
      </p>

      <form class="auth-form" @submit.prevent="handleRegister">
        <div class="form-group">
          <label class="form-label" for="username">用户名</label>
          <input id="username" v-model="formData.username" type="text" class="form-input" placeholder="至少 3 个字符" autocomplete="username" :disabled="isSubmitting" />
        </div>

        <div class="form-group">
          <label class="form-label" for="password">密码</label>
          <div class="password-input">
            <input id="password" v-model="formData.password" :type="showPassword ? 'text' : 'password'" class="form-input" placeholder="至少 6 个字符" autocomplete="new-password" :disabled="isSubmitting" />
            <button type="button" class="toggle-password" tabindex="-1" @click="showPassword = !showPassword">
              {{ showPassword ? '隐藏' : '显示' }}
            </button>
          </div>
        </div>

        <div class="form-group">
          <label class="form-label" for="confirmPassword">确认密码</label>
          <div class="password-input">
            <input id="confirmPassword" v-model="confirmPassword" :type="showConfirmPassword ? 'text' : 'password'" class="form-input" placeholder="请再次输入密码" autocomplete="new-password" :disabled="isSubmitting" />
            <button type="button" class="toggle-password" tabindex="-1" @click="showConfirmPassword = !showConfirmPassword">
              {{ showConfirmPassword ? '隐藏' : '显示' }}
            </button>
          </div>
        </div>

        <button type="submit" class="btn-primary auth-submit" :disabled="isSubmitting">
          <UserPlus :size="18" />
          {{ isSubmitting ? '注册中...' : '注册' }}
        </button>
      </form>

      <p class="auth-link">
        已有账号？
        <button type="button" @click="router.push('/login')">立即登录</button>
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

.auth-notice {
  margin: 0 0 var(--space-5);
  padding: var(--space-3) var(--space-4);
  border: 1px solid var(--danger);
  border-radius: var(--radius-sm);
  background: var(--danger-soft);
  color: var(--danger);
  font-size: var(--text-sm);
  line-height: var(--leading-normal);
  text-align: center;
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
