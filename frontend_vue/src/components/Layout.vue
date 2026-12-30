<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  Bell,
  Bomb,
  BookOpen,
  Calendar,
  ChevronRight,
  Heart,
  Home,
  LogOut,
  Menu,
  Moon,
  Settings,
  Sun,
  User,
  X,
} from 'lucide-vue-next'
import { useUiStore } from '@/stores/ui'
import { useUserStore } from '@/stores/user'
import { useNotificationStore } from '@/stores/notification'
import { logout } from '@/api/auth'
import { prefetchRouteChunks } from '@/router'

const route = useRoute()
const router = useRouter()
const uiStore = useUiStore()
const userStore = useUserStore()
const notificationStore = useNotificationStore()

const menuItems = [
  { name: 'dashboard', label: '首页', icon: Home, path: '/dashboard' },
  { name: 'diaries', label: '日记', icon: BookOpen, path: '/diaries' },
  { name: 'favorites', label: '收藏', icon: Heart, path: '/diaries?favorites=true' },
  { name: 'countdowns', label: '重要日', icon: Calendar, path: '/countdowns' },
  { name: 'games', label: '数字炸弹', icon: Bomb, path: '/games' },
  { name: 'notifications', label: '消息', icon: Bell, path: '/notifications', showBadge: true },
  { name: 'settings', label: '设置', icon: Settings, path: '/settings' },
]

const currentRouteName = computed(() => route.name as string)
const isFavoritesView = computed(() => route.name === 'diaries' && route.query.favorites === 'true')
const isDark = computed(() => uiStore.resolvedTheme === 'dark')
const themeActionLabel = computed(() => (isDark.value ? '切换到浅色模式' : '切换到深色模式'))
const isMobile = ref(window.innerWidth < 768)
const showUserMenu = ref(false)
let prefetchTimer = 0

const checkMobile = () => {
  isMobile.value = window.innerWidth < 768
}

onMounted(() => {
  window.addEventListener('resize', checkMobile)
  checkMobile()

  if (userStore.isAuthenticated) {
    notificationStore.fetchNotifications()
  }

  // 首屏资源先下载，3s 后再在浏览器空闲时逐个预取其他页面脚本
  prefetchTimer = window.setTimeout(prefetchRouteChunks, 3000)
})

onUnmounted(() => {
  window.removeEventListener('resize', checkMobile)
  window.clearTimeout(prefetchTimer)
})

const navigate = (path: string) => {
  router.push(path)
  if (isMobile.value) uiStore.closeSidebar()
}

const handleLogout = async () => {
  try {
    await logout()
    uiStore.showToast('已退出登录', 'success')
  } catch (error) {
    console.error('Logout error:', error)
  } finally {
    userStore.logout()
    showUserMenu.value = false
    router.push('/login')
  }
}
</script>

<template>
  <div class="layout">
    <Transition name="fade">
      <div
        v-if="isMobile && uiStore.isSidebarOpen"
        class="sidebar-overlay"
        @click="uiStore.closeSidebar"
      />
    </Transition>

    <aside class="sidebar" :class="{ mobile: isMobile, open: uiStore.isSidebarOpen }" aria-label="主导航">
      <div class="sidebar-header">
        <RouterLink class="logo" to="/dashboard" aria-label="LoveZS 首页" @click="isMobile && uiStore.closeSidebar()">
          <span class="heart-mark" aria-hidden="true">
            <Heart :size="16" fill="currentColor" />
          </span>
          <span class="logo-text">LoveZS</span>
        </RouterLink>
        <button v-if="isMobile" class="icon-btn" type="button" aria-label="关闭菜单" @click="uiStore.closeSidebar">
          <X :size="20" />
        </button>
      </div>

      <nav class="sidebar-nav">
        <button
          v-for="item in menuItems"
          :key="item.name"
          type="button"
          class="nav-item"
          :class="{ active: (item.name === 'favorites' && isFavoritesView) || (item.name === currentRouteName && !isFavoritesView) }"
          @click="navigate(item.path)"
        >
          <component :is="item.icon" :size="20" />
          <span class="nav-label">{{ item.label }}</span>
          <span v-if="item.showBadge && notificationStore.unreadCount > 0" class="badge">
            {{ notificationStore.unreadCount > 99 ? '99+' : notificationStore.unreadCount }}
          </span>
          <ChevronRight v-if="currentRouteName === item.name" :size="16" class="active-indicator" />
        </button>
      </nav>

      <div class="sidebar-footer">
        <button
          type="button"
          class="theme-row-btn"
          :aria-label="themeActionLabel"
          @click="uiStore.toggleTheme($event)"
        >
          <Sun v-if="isDark" :size="18" />
          <Moon v-else :size="18" />
          <span class="nav-label">{{ isDark ? '切换奶油暖白' : '切换深邃星海' }}</span>
        </button>

        <button class="user-info" type="button" @click="showUserMenu = !showUserMenu">
          <span class="user-avatar">
            <User :size="17" />
          </span>
          <span class="user-details">
            <span class="user-name">{{ userStore.username || '用户' }}</span>
            <span class="user-email">{{ userStore.email || '未设置邮箱' }}</span>
          </span>
        </button>
        <Transition name="fade">
          <div v-if="showUserMenu" class="user-menu">
            <button class="logout-btn" type="button" @click="handleLogout">
              <LogOut :size="16" />
              <span>退出登录</span>
            </button>
          </div>
        </Transition>
      </div>
    </aside>

    <main class="main-content">
      <header v-if="isMobile" class="top-bar">
        <button class="icon-btn" type="button" aria-label="打开菜单" @click="uiStore.toggleSidebar">
          <Menu :size="20" />
        </button>
        <div class="top-bar-title">{{ route.meta?.title || 'LoveZS' }}</div>
        <button
          class="icon-btn top-bar-theme"
          type="button"
          :aria-label="themeActionLabel"
          @click="uiStore.toggleTheme($event)"
        >
          <Sun v-if="isDark" :size="19" />
          <Moon v-else :size="19" />
        </button>
      </header>

      <div class="page-content">
        <router-view />
      </div>
    </main>
  </div>
</template>

<style scoped>
.layout {
  --sidebar-w: var(--sidebar-collapsed-w);
  --page-px: clamp(var(--space-4), 3vw, 2.75rem);
  display: flex;
  min-height: 100vh;
  overflow-x: clip;
}

.sidebar {
  position: fixed;
  inset: 0 auto 0 0;
  z-index: 50;
  display: flex;
  flex-direction: column;
  width: var(--sidebar-collapsed-w);
  overflow: hidden;
  background: var(--panel-glass);
  border-right: 1px solid var(--line);
  box-shadow: var(--shadow-sm);
  backdrop-filter: blur(24px) saturate(180%);
  transition:
    width var(--dur-slow) var(--ease-out),
    box-shadow var(--dur-slow) var(--ease-out),
    background-color var(--dur-base) var(--ease-out);
}

.sidebar:hover,
.sidebar:focus-within {
  width: var(--sidebar-expanded-w);
  box-shadow: var(--shadow-lg);
}

.sidebar-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 88px;
  width: var(--sidebar-expanded-w);
  padding: var(--space-6) 18px var(--space-4);
}

.logo {
  display: inline-flex;
  align-items: center;
  gap: var(--space-3);
  min-width: 180px;
  color: var(--ink);
  font-family: var(--font-serif);
  font-size: var(--text-xl);
  font-weight: 600;
  letter-spacing: 0.01em;
}

.heart-mark {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: var(--radius-pill);
  color: var(--on-accent);
  background: var(--rose);
  box-shadow: var(--shadow-glow);
}

.logo-text,
.sidebar-nav,
.sidebar-footer {
  opacity: 0;
  transform: translateX(-8px);
  transition: opacity var(--dur-base) var(--ease-out), transform var(--dur-base) var(--ease-out);
}

.sidebar:hover .logo-text,
.sidebar:focus-within .logo-text,
.sidebar:hover .sidebar-nav,
.sidebar:focus-within .sidebar-nav,
.sidebar:hover .sidebar-footer,
.sidebar:focus-within .sidebar-footer {
  opacity: 1;
  transform: translateX(0);
}

.sidebar:not(:hover):not(:focus-within) .sidebar-nav,
.sidebar:not(:hover):not(:focus-within) .sidebar-footer {
  pointer-events: none;
}

.sidebar-nav {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: var(--space-1);
  width: var(--sidebar-expanded-w);
  padding: var(--space-2) var(--space-4);
}

.nav-item {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  width: 100%;
  min-height: 48px;
  padding: 0 var(--space-4);
  border: 1px solid transparent;
  border-radius: var(--radius-pill);
  color: var(--ink-soft);
  background: transparent;
  font-size: var(--text-sm);
  font-weight: 500;
  text-align: left;
  transition:
    background-color var(--dur-base) var(--ease-out),
    border-color var(--dur-base) var(--ease-out),
    color var(--dur-base) var(--ease-out);
}

.nav-item svg {
  flex: 0 0 auto;
}

.nav-item:hover,
.nav-item:focus-visible {
  color: var(--ink);
  background: var(--surface-container);
  outline: none;
}

.nav-item.active {
  color: var(--rose-on-container);
  background: var(--rose-container);
  font-weight: 600;
}

.badge,
.active-indicator {
  margin-left: auto;
}

.badge {
  min-width: 20px;
  height: 20px;
  padding: 0 6px;
  border-radius: var(--radius-pill);
  color: var(--on-accent);
  background: var(--rose);
  font-size: 0.7rem;
  font-weight: 700;
  text-align: center;
  line-height: 20px;
}

.sidebar-footer {
  position: relative;
  display: grid;
  gap: var(--space-2);
  width: var(--sidebar-expanded-w);
  padding: var(--space-4) var(--space-4) var(--space-5);
  border-top: 1px solid var(--line-subtle);
}

.theme-row-btn {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  width: 100%;
  min-height: var(--touch-min);
  padding: 0 var(--space-4);
  border: 1px solid var(--line);
  border-radius: var(--radius-pill);
  color: var(--ink-soft);
  background: var(--surface-low);
  font-size: var(--text-sm);
  font-weight: 500;
  transition:
    color var(--dur-base) var(--ease-out),
    background-color var(--dur-base) var(--ease-out),
    border-color var(--dur-base) var(--ease-out);
}

.theme-row-btn:hover {
  color: var(--rose-bright);
  border-color: var(--line-strong);
  background: var(--surface-container);
}

.user-info {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  width: 100%;
  min-height: var(--touch-min);
  padding: var(--space-2) var(--space-3);
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  color: var(--ink);
  background: transparent;
  transition: background-color var(--dur-base) var(--ease-out);
}

.user-info:hover {
  background: var(--surface-container);
}

.user-avatar {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: var(--radius-pill);
  color: var(--rose-on-container);
  background: var(--rose-container);
}

.user-details {
  display: grid;
  min-width: 0;
  text-align: left;
}

.user-name {
  overflow: hidden;
  color: var(--ink);
  font-size: var(--text-sm);
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.user-email {
  overflow: hidden;
  color: var(--ink-muted);
  font-size: var(--text-xs);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.user-menu {
  position: absolute;
  right: var(--space-4);
  bottom: calc(100% + var(--space-2));
  left: var(--space-4);
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: var(--radius-md);
  background: var(--panel-strong);
  box-shadow: var(--shadow-md);
  backdrop-filter: blur(20px);
}

.logout-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--space-2);
  width: 100%;
  min-height: var(--touch-min);
  border: 0;
  color: var(--ink-soft);
  background: transparent;
  font-size: var(--text-sm);
  font-weight: 500;
}

.logout-btn:hover {
  color: var(--danger);
  background: var(--danger-soft);
}

.main-content {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-width: 0;
  margin-left: var(--sidebar-w);
}

.page-content {
  width: 100%;
  max-width: var(--container-max);
  margin: 0 auto;
  padding: clamp(var(--space-4), 2.4vw, var(--space-8)) var(--page-px) clamp(var(--space-6), 3vw, 3.5rem);
}

.top-bar {
  position: sticky;
  top: 0;
  z-index: 30;
  display: flex;
  align-items: center;
  gap: var(--space-3);
  min-height: calc(var(--topbar-h) + var(--safe-top));
  padding: var(--safe-top) max(var(--space-4), var(--safe-right)) 0 max(var(--space-4), var(--safe-left));
  border-bottom: 1px solid var(--line);
  background: var(--panel-glass);
  backdrop-filter: blur(24px) saturate(180%);
}

.top-bar-title {
  color: var(--ink);
  font-family: var(--font-serif);
  font-size: var(--text-lg);
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.top-bar-theme {
  margin-left: auto;
}

.icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 auto;
  width: var(--touch-min);
  height: var(--touch-min);
  padding: 0;
  border: 1px solid var(--line);
  border-radius: var(--radius-pill);
  color: var(--ink-soft);
  background: var(--surface-low);
  transition:
    transform var(--dur-fast) var(--ease-out),
    color var(--dur-base) var(--ease-out),
    border-color var(--dur-base) var(--ease-out),
    background-color var(--dur-base) var(--ease-out);
}

.icon-btn:hover {
  color: var(--rose-bright);
  border-color: var(--line-strong);
  background: var(--surface-container);
}

.sidebar-overlay {
  position: fixed;
  inset: 0;
  z-index: 40;
  background: var(--scrim);
  backdrop-filter: blur(4px);
}

@media (max-width: 767px) {
  .layout {
    --sidebar-w: 0px;
  }

  .sidebar {
    width: min(86vw, 312px);
    padding-bottom: var(--safe-bottom);
    transform: translateX(-100%);
    transition: transform var(--dur-slow) var(--ease-out);
  }

  .sidebar:hover,
  .sidebar:focus-within {
    width: min(86vw, 312px);
    box-shadow: var(--shadow-lg);
  }

  .sidebar.open {
    transform: translateX(0);
  }

  .sidebar-header,
  .sidebar-nav,
  .sidebar-footer {
    width: min(86vw, 312px);
  }

  .logo-text,
  .sidebar-nav,
  .sidebar-footer {
    opacity: 1;
    transform: none;
  }

  .sidebar:not(:hover):not(:focus-within) .sidebar-nav,
  .sidebar:not(:hover):not(:focus-within) .sidebar-footer {
    pointer-events: auto;
  }

  .main-content {
    margin-left: 0;
  }

  .page-content {
    padding: var(--space-4) max(var(--space-4), var(--safe-right)) calc(var(--space-6) + var(--safe-bottom)) max(var(--space-4), var(--safe-left));
  }
}
</style>
