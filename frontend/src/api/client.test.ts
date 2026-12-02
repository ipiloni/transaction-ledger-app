import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError, jsonWithExactAmount, readJson, request, requestFile, setUnauthorizedHandler } from './client'

function mockFetch(status: number, body = '', headers: Record<string, string> = {}) {
  const fetchMock = vi.fn().mockResolvedValue(new Response(status === 204 ? null : body, { status, headers }))
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

afterEach(() => {
  vi.unstubAllGlobals()
  document.cookie = 'XSRF-TOKEN=; max-age=0'
  setUnauthorizedHandler(() => {})
})

describe('exact amounts', () => {
  it('reads amounts as their exact text instead of doubles', () => {
    const page = readJson<{ content: { amount: string }[] }>('{"content":[{"amount":999999999999999.99},{"amount":1000}]}')
    expect(page.content.map((row) => row.amount)).toEqual(['999999999999999.99', '1000'])
    const summary = readJson<{ currencies: { received: string; sent: string; sentCount: number }[] }>(
      '{"currencies":[{"received":999999999999999.99,"sent":0.10,"sentCount":3}]}',
    )
    expect(summary.currencies[0]).toEqual({ received: '999999999999999.99', sent: '0.10', sentCount: 3 })
  })

  it('sends the typed digits unquoted', () => {
    expect(jsonWithExactAmount({ currency: 'EUR' }, '999999999999999.99')).toBe('{"currency":"EUR","amount":999999999999999.99}')
  })

  it('refuses an unvalidated amount', () => {
    expect(() => jsonWithExactAmount({}, '1e3')).toThrow()
    expect(() => jsonWithExactAmount({}, '"1"}')).toThrow()
  })

  it('handles an empty body', () => {
    expect(readJson('')).toBeUndefined()
  })
})

describe('field errors', () => {
  async function failWith(body: string): Promise<ApiError> {
    mockFetch(400, body)
    return (await request('POST', '/transactions', { body: '{}' }).catch((e: unknown) => e)) as ApiError
  }

  it('maps every entry of the errors list to its field, keeping the first message per field', async () => {
    const error = await failWith(
      '{"code":"VALIDATION_FAILED","message":"amount: must be greater than 0; amount: is too big; currency: is invalid",' +
        '"errors":[{"field":"amount","message":"must be greater than 0"},{"field":"amount","message":"is too big"},' +
        '{"field":"currency","message":"is invalid"}]}',
    )
    expect(error.fieldErrors).toEqual({ amount: 'must be greater than 0', currency: 'is invalid' })
  })

  it('never guesses fields from the message text', async () => {
    const error = await failWith('{"code":"INVALID_DATE_RANGE","message":"from: looks like a field"}')
    expect(error.fieldErrors).toEqual({})
    expect(error.message).toBe('from: looks like a field')
  })
})

describe('request', () => {
  it('sends JSON with the CSRF token on writes and parses the response', async () => {
    document.cookie = 'XSRF-TOKEN=csrf-123'
    const fetchMock = mockFetch(201, '{"id":"1","amount":10.50}')

    const result = await request<{ amount: string }>('POST', '/transactions', { body: '{}', query: { page: 0, from: undefined } })

    expect(result.amount).toBe('10.50')
    const [url, init] = fetchMock.mock.calls[0]!
    expect(url).toBe('/api/v1/transactions?page=0')
    expect(init.headers['X-XSRF-TOKEN']).toBe('csrf-123')
    expect(init.headers['Content-Type']).toBe('application/json')
    expect(init.credentials).toBe('same-origin')
  })

  it('does not send the CSRF header on reads', async () => {
    document.cookie = 'XSRF-TOKEN=csrf-123'
    const fetchMock = mockFetch(200, '[]')
    await request('GET', '/currencies')
    expect(fetchMock.mock.calls[0]![1].headers['X-XSRF-TOKEN']).toBeUndefined()
  })

  it('returns nothing for 204', async () => {
    mockFetch(204)
    await expect(request('POST', '/auth/logout')).resolves.toBeUndefined()
  })

  it('turns the uniform error body into an ApiError with field errors and Retry-After', async () => {
    mockFetch(429, '{"code":"TOO_MANY_REQUESTS","statusCode":429,"message":"Too many requests, retry later"}', { 'Retry-After': '60' })
    const error = await request('GET', '/transactions').catch((e: unknown) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ code: 'TOO_MANY_REQUESTS', status: 429, retryAfterSeconds: 60 })

    mockFetch(
      400,
      '{"code":"VALIDATION_FAILED","message":"amount: must be greater than 0","errors":[{"field":"amount","message":"must be greater than 0"}]}',
    )
    const validation = (await request('POST', '/transactions', { body: '{}' }).catch((e: unknown) => e)) as ApiError
    expect(validation.fieldErrors).toEqual({ amount: 'must be greater than 0' })
  })

  it('downloads a file, asking for JSON too so that a failure is still a readable error', async () => {
    const csv = 'date,direction\r\nCREDIT\r\n'
    const fetchMock = mockFetch(200, csv, { 'Content-Type': 'text/csv;charset=UTF-8' })
    const file = await requestFile('/transactions/export', 'text/csv', { direction: 'CREDIT', from: undefined })
    expect(await file.text()).toBe(csv)
    const [url, init] = fetchMock.mock.calls[0]!
    expect(url).toBe('/api/v1/transactions/export?direction=CREDIT')
    expect(init.method).toBe('GET')
    expect(init.headers.Accept).toBe('text/csv, application/json')
    expect(init.headers['X-XSRF-TOKEN']).toBeUndefined()

    mockFetch(422, '{"code":"EXPORT_TOO_LARGE","statusCode":422,"message":"Too many transactions to export at once"}')
    await expect(requestFile('/transactions/export', 'text/csv')).rejects.toMatchObject({ code: 'EXPORT_TOO_LARGE', status: 422 })

    const handler = vi.fn()
    setUnauthorizedHandler(handler)
    mockFetch(401, '{"code":"UNAUTHORIZED","message":"Authentication is required"}')
    await requestFile('/transactions/export', 'text/csv').catch(() => {})
    expect(handler).toHaveBeenCalledTimes(1)
  })

  it('rewords a technical CSRF rejection for the user', async () => {
    mockFetch(403, '{"code":"CSRF_TOKEN_INVALID","statusCode":403,"message":"Missing or invalid CSRF token"}')
    const error = (await request('POST', '/recipients', { body: '{}' }).catch((e: unknown) => e)) as ApiError
    expect(error).toMatchObject({ code: 'CSRF_TOKEN_INVALID', status: 403 })
    expect(error.message).toBe('Your session could not be verified. Reload the page and try again.')
  })

  it('falls back to a generic message when the body is not ours', async () => {
    mockFetch(502, '<html>Bad gateway</html>')
    const error = (await request('GET', '/transactions').catch((e: unknown) => e)) as ApiError
    expect(error).toMatchObject({ code: 'UNKNOWN_ERROR', status: 502, message: 'Something went wrong. Please try again.' })
  })

  it('reports a network failure', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('offline')))
    await expect(request('GET', '/users/me')).rejects.toMatchObject({ code: 'NETWORK_ERROR', status: 0 })
  })

  it('calls the session-expired handler on 401, except where 401 means wrong credentials', async () => {
    const handler = vi.fn()
    setUnauthorizedHandler(handler)
    mockFetch(401, '{"code":"UNAUTHORIZED","message":"Authentication is required"}')
    await request('GET', '/users/me').catch(() => {})
    expect(handler).toHaveBeenCalledTimes(1)

    mockFetch(401, '{"code":"INVALID_CREDENTIALS","message":"Invalid email or password"}')
    await request('POST', '/auth/login', { body: '{}', expectUnauthorized: true }).catch(() => {})
    expect(handler).toHaveBeenCalledTimes(1)
  })
})
