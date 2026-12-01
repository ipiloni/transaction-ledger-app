import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { ApiError } from '@/api/client'
import { authApi, usersApi } from '@/api/endpoints'
import type { User } from '@/api/types'

/**
 * Who is signed in. The token itself lives in an HttpOnly cookie that JavaScript cannot read, so the
 * session is discovered by asking the backend (GET /users/me) rather than by inspecting a token.
 */
export const useAuth = defineStore('auth', () => {
  const user = ref<User | null>(null)
  let loaded: Promise<void> | null = null

  const isAuthenticated = computed(() => user.value !== null)

  /** Resolves the session once per page load; later calls reuse the same answer. */
  function ensureLoaded(): Promise<void> {
    loaded ??= usersApi
      .me()
      .then((me) => {
        user.value = me
      })
      .catch((error: unknown) => {
        user.value = null
        if (!(error instanceof ApiError) || error.status !== 401) throw error
      })
    return loaded
  }

  async function login(email: string, password: string) {
    await authApi.login(email, password)
    user.value = await usersApi.me()
    loaded = Promise.resolve()
  }

  async function register(fullName: string, email: string, password: string) {
    await authApi.register(fullName, email, password)
    await login(email, password)
  }


  async function logout() {
    try {
      await authApi.logout()
    } finally {
      user.value = null
    }
  }

  /** Called when any request comes back 401: the cookie expired or was removed. */
  function sessionExpired() {
    user.value = null
    loaded = Promise.resolve()
  }

  return { user, isAuthenticated, ensureLoaded, login, register, logout, sessionExpired }
})
