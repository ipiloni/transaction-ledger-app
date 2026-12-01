import { describe, expect, it } from 'vitest'
import { ApiError } from '@/api/client'
import { required } from '@/validation/rules'
import { useForm } from './useForm'

function makeForm() {
  return useForm(
    { email: '', password: '' },
    { email: required(), password: (value, values) => (value === values.email ? 'must differ from the email' : null) },
  )
}

describe('useForm', () => {
  it('runs every rule on submit and does not call the action when invalid', async () => {
    const form = makeForm()
    let called = false
    const ok = await form.submit(async () => {
      called = true
    })
    expect(ok).toBe(false)
    expect(called).toBe(false)
    expect(form.errors.email).toBe('is required')
    expect(form.errors.password).toBe('must differ from the email')
  })

  it('clears a field error once the field is valid, and rules can read other fields', () => {
    const form = makeForm()
    form.validateField('email')
    expect(form.errors.email).toBe('is required')
    form.values.email = 'jane@example.com'
    form.values.password = 'x'
    expect(form.validateField('email')).toBe(true)
    expect(form.validateField('password')).toBe(true)
    expect(form.errors.email).toBeUndefined()
  })

  it('places server field errors inline, by message or by code', async () => {
    const form = makeForm()
    form.values.email = 'jane@example.com'
    form.values.password = 'secret'

    await form.submit(() => Promise.reject(new ApiError('VALIDATION_FAILED', 400, 'password: is too common', { password: 'is too common' })))
    expect(form.errors.password).toBe('is too common')
    expect(form.formError.value).toBe('')

    await form.submit(() => Promise.reject(new ApiError('EMAIL_ALREADY_REGISTERED', 409, 'Email is already registered')))
    expect(form.errors.email).toBe('Email is already registered')
  })

  it('shows other server errors as the form message and reports the submit state', async () => {
    const form = makeForm()
    form.values.email = 'jane@example.com'
    form.values.password = 'secret'
    const pending = form.submit(() => Promise.reject(new ApiError('INVALID_CREDENTIALS', 401, 'Invalid email or password')))
    expect(form.submitting.value).toBe(true)
    expect(await pending).toBe(false)
    expect(form.submitting.value).toBe(false)
    expect(form.formError.value).toBe('Invalid email or password')
  })

  it('rethrows errors that are not API errors, and resets cleanly', async () => {
    const form = makeForm()
    form.values.email = 'jane@example.com'
    form.values.password = 'secret'
    await expect(form.submit(() => Promise.reject(new Error('bug')))).rejects.toThrow('bug')
    expect(await form.submit(async () => {})).toBe(true)

    form.errors.email = 'x'
    form.reset()
    expect(form.values.email).toBe('')
    expect(form.errors.email).toBeUndefined()
  })
})
