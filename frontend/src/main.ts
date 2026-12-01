import { createPinia } from 'pinia'
import { createApp } from 'vue'
import App from './App.vue'
import { setUnauthorizedHandler } from './api/client'
import { createAppRouter } from './router'
import { useAuth } from './stores/auth'
import { useToasts } from './stores/toasts'
import './styles/theme.css'

const app = createApp(App)
const pinia = createPinia()
const router = createAppRouter()
app.use(pinia).use(router)

// A 401 on any call means the session cookie expired or was removed: go back to sign in and return here after.
setUnauthorizedHandler(() => {
  const auth = useAuth(pinia)
  const wasSignedIn = auth.isAuthenticated
  auth.sessionExpired()
  const current = router.currentRoute.value
  if (current.meta.requiresAuth) {
    if (wasSignedIn) useToasts(pinia).info('Your session has expired. Please sign in again.')
    void router.replace({ name: 'login', query: { redirect: current.fullPath } })
  }
})

app.mount('#app')
