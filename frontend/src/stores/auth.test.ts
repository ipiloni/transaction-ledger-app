import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '@/api/client'
import { authApi, usersApi } from '@/api/endpoints'
import { authGuard, safeRedirect } from '@/router'
import { useAuth } from './auth'
import { useToasts } from './toasts'

const jane = {
  id: '1',
  fullName: 'Jane Doe',
  email: 'jane@example.com',
  createdAt: '2026-12-01T09:00:00Z',
}
const route = (meta: object, fullPath = '/') => ({ meta, fullPath }) as never

beforeEach(() => {
  setActivePinia(createPinia())
})

describe('auth store', () => {
  it('discovers an existing session once', async () => {
    const me = vi.spyOn(usersApi, 'me').mockResolvedValue(jane)
    const auth = useAuth()
    await auth.ensureLoaded()
    await auth.ensureLoaded()
    expect(auth.isAuthenticated).toBe(true)
    expect(me).toHaveBeenCalledTimes(1)
  })

  it('treats 401 as signed out, and any other failure as "unavailable" that a retry can clear', async () => {
    vi.spyOn(usersApi, 'me').mockRejectedValueOnce(new ApiError('UNAUTHORIZED', 401, 'x'))
    const auth = useAuth()
    await auth.ensureLoaded()
    expect(auth.isAuthenticated).toBe(false)
    expect(auth.unavailable).toBe('')

    setActivePinia(createPinia())
    vi.spyOn(usersApi, 'me')
      .mockRejectedValueOnce(new ApiError('SERVICE_UNAVAILABLE', 503, 'Service temporarily unavailable, retry later'))
      .mockRejectedValueOnce(new TypeError('offline'))
      .mockResolvedValue(jane)
    const down = useAuth()
    await expect(down.ensureLoaded()).resolves.toBeUndefined() // never breaks navigation
    expect(down.unavailable).toBe('Service temporarily unavailable, retry later')
    // While unknown, every navigation asks again (here it fails offline) and is let through: the app
    // shows its retry screen instead of guessing "signed out".
    expect(await authGuard(route({ requiresAuth: true }, '/activity'))).toBe(true)
    expect(down.unavailable).toBe('Something went wrong. Please try again.')

    expect(await down.retry()).toBe(true)
    expect(down.unavailable).toBe('')
    expect(down.isAuthenticated).toBe(true)
  })

  it('logs in, registers and logs out', async () => {
    const login = vi.spyOn(authApi, 'login').mockResolvedValue()
    const register = vi.spyOn(authApi, 'register').mockResolvedValue(jane)
    vi.spyOn(usersApi, 'me').mockResolvedValue(jane)
    const logout = vi.spyOn(authApi, 'logout').mockResolvedValue()
    const auth = useAuth()

    await auth.register('Jane Doe', 'jane@example.com', 'secret-passphrase')
    expect(register).toHaveBeenCalledWith('Jane Doe', 'jane@example.com', 'secret-passphrase')
    expect(login).toHaveBeenCalledWith('jane@example.com', 'secret-passphrase')
    expect(auth.user).toEqual(jane)

    await auth.logout()
    expect(logout).toHaveBeenCalled()
    expect(auth.isAuthenticated).toBe(false)
  })

  it('forgets the user when the session expires', async () => {
    vi.spyOn(usersApi, 'me').mockResolvedValue(jane)
    const auth = useAuth()
    await auth.ensureLoaded()
    auth.sessionExpired()
    expect(auth.isAuthenticated).toBe(false)
  })
})

describe('router guard', () => {
  it('sends signed-out users to login and back', async () => {
    vi.spyOn(usersApi, 'me').mockRejectedValue(new ApiError('UNAUTHORIZED', 401, 'x'))
    expect(await authGuard(route({ requiresAuth: true }, '/?page=2'))).toEqual({ name: 'login', query: { redirect: '/?page=2' } })
    expect(await authGuard(route({ guestOnly: true }))).toBe(true)
  })

  it('keeps signed-in users away from the login page', async () => {
    vi.spyOn(usersApi, 'me').mockResolvedValue(jane)
    expect(await authGuard(route({ guestOnly: true }))).toEqual({ name: 'home' })
    expect(await authGuard(route({ requiresAuth: true }))).toBe(true)
  })

  it('only follows in-app redirects', () => {
    expect(safeRedirect('/account')).toBe('/account')
    expect(safeRedirect('//evil.example')).toBe('/')
    expect(safeRedirect('https://evil.example')).toBe('/')
    expect(safeRedirect(undefined)).toBe('/')
  })
})

describe('toasts', () => {
  it('keeps at most three and dismisses on time', () => {
    vi.useFakeTimers()
    const toasts = useToasts()
    ;['a', 'b', 'c', 'd'].forEach((message) => toasts.info(message))
    expect(toasts.toasts.map((toast) => toast.message)).toEqual(['b', 'c', 'd'])
    toasts.success('saved')
    toasts.error('failed')
    vi.advanceTimersByTime(5000)
    expect(toasts.toasts).toEqual([])
    vi.useRealTimers()
  })
})
