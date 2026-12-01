import { createRouter, createWebHistory, type RouteLocationNormalized, type Router } from 'vue-router'
import { useAuth } from '@/stores/auth'

declare module 'vue-router' {
  interface RouteMeta {
    title: string
    /** Only for signed-in users; others are sent to /login and brought back afterwards. */
    requiresAuth?: boolean
    /** Only for signed-out users (login, register); signed-in users go home. */
    guestOnly?: boolean
  }
}

export function createAppRouter(): Router {
  const router = createRouter({
    history: createWebHistory(),
    routes: [
      { path: '/', name: 'home', component: () => import('@/views/HomeView.vue'), meta: { title: 'Home', requiresAuth: true } },
      { path: '/activity', name: 'activity', component: () => import('@/views/ActivityView.vue'), meta: { title: 'Activity', requiresAuth: true } },
      { path: '/recipients', name: 'recipients', component: () => import('@/views/RecipientsView.vue'), meta: { title: 'Recipients', requiresAuth: true } },
      { path: '/account', name: 'account', component: () => import('@/views/AccountView.vue'), meta: { title: 'Account', requiresAuth: true } },
      { path: '/login', name: 'login', component: () => import('@/views/LoginView.vue'), meta: { title: 'Sign in', guestOnly: true } },
      { path: '/register', name: 'register', component: () => import('@/views/RegisterView.vue'), meta: { title: 'Create account', guestOnly: true } },
      { path: '/:pathMatch(.*)*', name: 'not-found', component: () => import('@/views/NotFoundView.vue'), meta: { title: 'Page not found' } },
    ],
  })

  router.beforeEach(authGuard)
  router.afterEach((to) => {
    document.title = `${to.meta.title} · Ledger`
  })
  return router
}

export async function authGuard(to: RouteLocationNormalized) {
  const auth = useAuth()
  await auth.ensureLoaded()
  if (to.meta.requiresAuth && !auth.isAuthenticated) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (to.meta.guestOnly && auth.isAuthenticated) {
    return { name: 'home' }
  }
  return true
}

/** Only same-app paths are followed after login, never an absolute URL (open redirect). */
export function safeRedirect(value: unknown): string {
  return typeof value === 'string' && value.startsWith('/') && !value.startsWith('//') ? value : '/'
}
