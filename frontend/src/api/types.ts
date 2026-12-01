import type { components } from './schema'

/** Domain types derived from the generated OpenAPI contract, so a backend change breaks the build here. */
type Schemas = components['schemas']

/** Amounts are kept as exact decimal text; see `readJson` in client.ts. */
type WithExactAmount<T> = Omit<Required<T>, 'amount'> & { amount: string }

export type Direction = Schemas['CreateTransactionRequest']['direction']
export type Transaction = WithExactAmount<Schemas['TransactionResponse']>
export type User = Required<Schemas['UserResponse']>
export type Currency = Required<Schemas['CurrencyResponse']>
export type Recipient = Required<Schemas['RecipientResponse']>

export interface Page<T> {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
  first: boolean
  last: boolean
}

export type NewTransaction = Omit<Schemas['CreateTransactionRequest'], 'amount'> & { amount: string }

export type SortOption = 'createdAt,desc' | 'createdAt,asc' | 'amount,desc' | 'amount,asc'

export interface TransactionQuery {
  page: number
  size: number
  sort: SortOption
  /** ISO-8601 instants, both inclusive. */
  from?: string
  to?: string
}
