import { jsonWithExactAmount, request, requestFile } from './client'
import type { Currency, NewTransaction, Page, Recipient, Transaction, TransactionQuery, TransactionSummary, User } from './types'

/** Every backend call the frontend makes, one function each. Components never call fetch directly. */

export const authApi = {
  register: (fullName: string, email: string, password: string) =>
    request<User>('POST', '/auth/register', { body: JSON.stringify({ fullName, email, password }) }),

  /** Sets the HttpOnly session cookie; the token in the body is for API clients and is ignored here. */
  login: async (email: string, password: string): Promise<void> => {
    await request('POST', '/auth/login', { body: JSON.stringify({ email, password }), expectUnauthorized: true })
  },

  logout: () => request<void>('POST', '/auth/logout', { expectUnauthorized: true }),
}

export const usersApi = {
  me: () => request<User>('GET', '/users/me'),

  changePassword: (currentPassword: string, newPassword: string) =>
    request<void>('PUT', '/users/me/password', { body: JSON.stringify({ currentPassword, newPassword }) }),
}

export const transactionsApi = {
  list: (query: TransactionQuery) =>
    request<Page<Transaction>>('GET', '/transactions', { query: { ...query } }),

  /** Every transaction matching the filters (all pages) as a CSV file; at most 10,000 rows. */
  export: (query: Omit<TransactionQuery, 'page' | 'size'>) =>
    requestFile('/transactions/export', 'text/csv', { ...query }),

  /** Received and sent per currency in an optional, inclusive range of ISO-8601 instants. */
  summary: (range: { from?: string; to?: string } = {}) =>
    request<TransactionSummary>('GET', '/transactions/summary', { query: { ...range } }),

  /**
   * The same Idempotency-Key on a retry (double click, flaky network) returns the original
   * transaction instead of recording it twice.
   */
  create: (transaction: NewTransaction, idempotencyKey: string) => {
    const { amount, ...rest } = transaction
    return request<Transaction>('POST', '/transactions', {
      body: jsonWithExactAmount(rest, amount),
      headers: { 'Idempotency-Key': idempotencyKey },
    })
  },
}

export const recipientsApi = {
  list: () => request<Recipient[]>('GET', '/recipients'),
  create: (name: string, iban: string) =>
    request<Recipient>('POST', '/recipients', { body: JSON.stringify({ name, iban }) }),
  remove: (id: string) => request<void>('DELETE', `/recipients/${id}`),
}

export const currenciesApi = {
  list: () => request<Currency[]>('GET', '/currencies'),
}
