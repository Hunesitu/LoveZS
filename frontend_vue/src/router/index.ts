import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import Layout from '@/components/Layout.vue'
import { useUserStore } from '@/stores/user'

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/Login.vue'),
    meta: { title: '登录', public: true },
  },
  {
    path: '/register',
    name: 'register',
    component: () => import('@/views/Register.vue'),
    meta: { title: '注册', public: true },
  },
  {
    path: '/',
    component: Layout,
    children: [
      {
        path: '',
        redirect: '/dashboard',
      },
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('@/views/Dashboard.vue'),
        meta: { title: '首页' },
      },
      {
        path: 'diaries',
        name: 'diaries',
        component: () => import('@/views/Diaries.vue'),
        meta: { title: '日记' },
      },
      {
        path: 'diaries/new',
        name: 'diary-create',
        component: () => import('@/views/DiaryEditor.vue'),
        meta: { title: '新建日记' },
      },
      {
        path: 'diaries/:id',
        name: 'diary-detail',
        component: () => import('@/views/DiaryDetail.vue'),
        props: true,
        meta: { title: '日记详情' },
      },
      {
        path: 'diaries/:id/edit',
        name: 'diary-edit',
        component: () => import('@/views/DiaryEditor.vue'),
        props: true,
        meta: { title: '编辑日记' },
      },
      {
        path: 'countdowns',
        name: 'countdowns',
        component: () => import('@/views/Countdowns.vue'),
        meta: { title: '重要日' },
      },
      {
        path: 'games',
        name: 'games',
        component: () => import('@/views/Games.vue'),
        meta: { title: '数字炸弹' },
      },
      {
        path: 'notifications',
        name: 'notifications',
        component: () => import('@/views/Notifications.vue'),
        meta: { title: '消息' },
      },
      {
        path: 'settings',
        name: 'settings',
        component: () => import('@/views/Settings.vue'),
        meta: { title: '设置' },
      },
    ],
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/dashboard',
  },
]

export const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior(to, from, savedPosition) {
    return savedPosition || { top: 0 }
  },
})

router.beforeEach((to, from, next) => {
  document.title = to.meta.title ? `${to.meta.title} - LoveZs` : 'LoveZs'

  const userStore = useUserStore()
  const isAuthenticated = userStore.isAuthenticated
  const isPublicRoute = to.meta.public === true

  if (!isAuthenticated && !isPublicRoute) {
    next({
      name: 'login',
      query: { redirect: to.fullPath },
    })
    return
  }

  if (isAuthenticated && (to.name === 'login' || to.name === 'register')) {
    next({ name: 'dashboard' })
    return
  }

  next()
})

/** 浏览器空闲时逐个预取其余页面脚本，避免点击菜单时才下载 chunk */
const PREFETCH_LOADERS = [
  () => import('@/views/Diaries.vue'),
  () => import('@/views/DiaryDetail.vue'),
  () => import('@/views/DiaryEditor.vue'),
  () => import('@/views/Countdowns.vue'),
  () => import('@/views/Games.vue'),
  () => import('@/views/Notifications.vue'),
  () => import('@/views/Settings.vue'),
]
let prefetchStarted = false
export const prefetchRouteChunks = () => {
  if (prefetchStarted) return
  prefetchStarted = true
  const schedule = (cb: () => void) => {
    if (typeof window.requestIdleCallback === 'function') {
      window.requestIdleCallback(() => cb(), { timeout: 3000 })
    } else {
      setTimeout(cb, 800)
    }
  }
  const step = (queue: (() => Promise<unknown>)[]) => {
    const load = queue[0]
    if (!load) return
    load().catch(() => {}).then(() => schedule(() => step(queue.slice(1))))
  }
  schedule(() => step(PREFETCH_LOADERS))
}

export default router
