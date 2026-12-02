/**
 * The only place that talks HTTP. Every call goes through `request` (JSON) or `requestFile` (downloads),
 * which:
 * - sends the session cookie (same origin) and, on writes, the CSRF token from the XSRF-TOKEN cookie;
 * - turns every failure into an ApiError carrying the backend's uniform error body;
 * - splits "field: message; field2: message" validation messages into per-field errors for forms;
 * - keeps money exact (see `readJson`).
 */

export const API_BASE = '/api/v1'
const CSRF_COOKIE = 'XSRF-TOKEN'
const CSRF_HEADER = 'X-XSRF-TOKEN'
const FIELD = /^[A-Za-z][A-Za-z0-9_.]*$/

export type FieldErrors = Record<string, string>

export class ApiError extends Error {
  constructor(
    readonly code: string,
    readonly status: number,
    message: string,
    readonly fieldErrors: FieldErrors = {},
    readonly retryAfterSeconds?: number,
  ) {
    super(message)
    this.name = 'ApiError'
  }
}

type UnauthorizedHandler = () => void
let onUnauthorized: UnauthorizedHandler = () => {}

/** Registered once by the app: what to do when a session turns out to be missing or expired. */
export function setUnauthorizedHandler(handler: UnauthorizedHandler): void {
  onUnauthorized = handler
}

export interface RequestOptions {
  body?: string
  query?: Record<string, string | number | undefined>
  headers?: Record<string, string>
  /** Requests whose 401 means "wrong credentials", not "session expired" (login). */
  expectUnauthorized?: boolean
}

export async function request<T>(method: string, path: string, options: RequestOptions = {}): Promise<T> {
  const response = await send(method, path, options)
  if (response.status === 204) return undefined as T
  return readJson<T>(await response.text())
}

/**
 * A file download (the CSV export): the body as a Blob. It goes through the same path as every call
 * (session cookie, 401 handling), and a failure is still the backend's JSON error, because `Accept`
 * also lists JSON.
 */
export async function requestFile(path: string, mediaType: string, query?: RequestOptions['query']): Promise<Blob> {
  const response = await send('GET', path, { query, headers: { Accept: `${mediaType}, application/json` } })
  return response.blob()
}

/** Sends the request; resolves with the response only when it succeeded, otherwise throws an ApiError. */
async function send(method: string, path: string, options: RequestOptions): Promise<Response> {
  const headers: Record<string, string> = { Accept: 'application/json', ...options.headers }
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  if (method !== 'GET') {
    const csrf = readCookie(CSRF_COOKIE)
    if (csrf) headers[CSRF_HEADER] = csrf
  }

  let response: Response
  try {
    response = await fetch(API_BASE + path + queryString(options.query), {
      method,
      headers,
      body: options.body,
      credentials: 'same-origin',
    })
  } catch {
    throw new ApiError('NETWORK_ERROR', 0, 'Could not reach the server. Check your connection and try again.')
  }

  if (!response.ok) {
    const error = await toApiError(response)
    if (error.status === 401 && !options.expectUnauthorized) onUnauthorized()
    throw error
  }
  return response
}

/**
 * Amounts are decimals (BigDecimal) on the server. JSON.parse would turn them into binary doubles and
 * silently change large values (999999999999999.99 becomes 999999999999999.9), so every money field
 * ("amount", and the summary's "received" and "sent") is captured as its exact text before parsing.
 * The UI formats that text; it never does float math on it.
 */
export function readJson<T>(text: string): T {
  if (text === '') return undefined as T
  const exact = text.replace(/"(amount|received|sent)":(-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?)/g, '"$1":"$2"')
  return JSON.parse(exact) as T
}

/**
 * The inverse for request bodies: `amount` is sent as a JSON number with exactly the digits the user
 * typed. It must already be validated (see validation/rules.ts), which guarantees plain decimal digits.
 */
export function jsonWithExactAmount(payload: Record<string, unknown>, amount: string): string {
  if (!/^\d+(\.\d+)?$/.test(amount)) throw new Error('Amount must be validated before sending')
  const marker = '"__exact_amount__"'
  return JSON.stringify({ ...payload, amount: '__exact_amount__' }).replace(marker, amount)
}

/** Server messages written for developers, reworded for the person using the app. */
const FRIENDLY: Record<string, string> = {
  CSRF_TOKEN_INVALID: 'Your session could not be verified. Reload the page and try again.',
}

async function toApiError(response: Response): Promise<ApiError> {
  const retryAfter = Number(response.headers.get('Retry-After')) || undefined
  let body: { code?: string; message?: string } = {}
  try {
    body = JSON.parse(await response.text())
  } catch {
    // Not our JSON error body (e.g. a proxy page): fall back to a generic message.
  }
  const code = body.code ?? 'UNKNOWN_ERROR'
  const message = FRIENDLY[code] ?? body.message ?? 'Something went wrong. Please try again.'
  return new ApiError(code, response.status, message, fieldErrorsOf(message), retryAfter)
}

/** "amount: must be greater than 0; currency: is invalid" → { amount: "...", currency: "..." }. */
export function fieldErrorsOf(message: string): FieldErrors {
  const errors: FieldErrors = {}
  for (const part of message.split('; ')) {
    const separator = part.indexOf(': ')
    if (separator <= 0) continue
    const field = part.slice(0, separator)
    if (FIELD.test(field) && !(field in errors)) errors[field] = part.slice(separator + 2)
  }
  return errors
}

function queryString(query: RequestOptions['query']): string {
  if (!query) return ''
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined && value !== '') params.set(key, String(value))
  }
  const text = params.toString()
  return text ? `?${text}` : ''
}

function readCookie(name: string): string | undefined {
  return document.cookie
    .split('; ')
    .find((cookie) => cookie.startsWith(`${name}=`))
    ?.slice(name.length + 1)
}
