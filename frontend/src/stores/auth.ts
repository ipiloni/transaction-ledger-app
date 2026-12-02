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
  /**
   * Set when the session could not be checked because the service is down (503, network): neither
   * "signed in" nor "signed out" is known, so the app shows a retry screen instead of guessing.
   */
  const unavailable = ref('')
  let loaded: Promise<void> | null = null

  const isAuthenticated = computed(() => user.value !== null)

  /**
   * Resolves the session once per page load; later calls reuse the same answer. It never rejects: a
   * 401 means signed out, and any other failure is kept in `unavailable` (and asked again on retry).
   */
  function ensureLoaded(): Promise<void> {
    loaded ??= usersApi
      .me()
      .then((me) => {
        user.value = me
        unavailable.value = ''
      })
      .catch((error: unknown) => {
        user.value = null
        if (error instanceof ApiError && error.status === 401) {
          unavailable.value = ''
          return
        }
        unavailable.value = error instanceof ApiError ? error.message : 'Something went wrong. Please try again.'
        loaded = null
      })
    return loaded
  }

  /** Asks again after the service was unavailable; true once the session is known. */
  async function retry(): Promise<boolean> {
    loaded = null
    await ensureLoaded()
    return unavailable.value === ''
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

  return { user, unavailable, isAuthenticated, ensureLoaded, retry, login, register, logout, sessionExpired }
})
