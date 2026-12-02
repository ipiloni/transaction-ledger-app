import { createRouter, createWebHistory, type RouteLocationNormalized, type Router } from 'vue-router'
import { useAuth } from '@/stores/auth'

declare module 'vue-router' {
  interface RouteMeta {
    title: string
    /** Only for signed-in users; others are sent to /login and brought back afterwards. */
    requiresAuth?: boolean
    /** Only for signed-out users (login, register); signed-in users go home. */
    guestOnly?: boolean
    /** Position in the main navigation: these screens live inside the app shell, and moving between
     * them slides left or right on phones following this order. */
    tab?: number
  }
}

export function createAppRouter(): Router {
  const router = createRouter({
    history: createWebHistory(),
    // The shell stays mounted between screens, so a new screen must start at the top.
    scrollBehavior: () => ({ top: 0 }),
    routes: [
      { path: '/', name: 'home', component: () => import('@/views/HomeView.vue'), meta: { title: 'Home', requiresAuth: true, tab: 0 } },
      { path: '/activity', name: 'activity', component: () => import('@/views/ActivityView.vue'), meta: { title: 'Activity', requiresAuth: true, tab: 1 } },
      { path: '/recipients', name: 'recipients', component: () => import('@/views/RecipientsView.vue'), meta: { title: 'Recipients', requiresAuth: true, tab: 2 } },
      { path: '/account', name: 'account', component: () => import('@/views/AccountView.vue'), meta: { title: 'Account', requiresAuth: true, tab: 3 } },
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
  // The service is down, so whether there is a session is unknown: stay on the address asked for, and
  // let the app show its "unavailable" screen until a retry settles it (see App.vue).
  if (auth.unavailable) return true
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
