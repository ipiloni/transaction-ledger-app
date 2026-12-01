import { computed, ref } from 'vue'
import { currenciesApi } from '@/api/endpoints'
import type { Currency } from '@/api/types'

/** The backend's currency allowlist, fetched once per session and shared by every form. */
const currencies = ref<Currency[]>([])
let loading: Promise<void> | null = null

export function useCurrencies() {
  loading ??= currenciesApi
    .list()
    .then((list) => {
      currencies.value = list
    })
    .catch(() => {
      loading = null // allow a retry the next time a form opens
    })

  const minorUnits = (code: string): number | undefined =>
    currencies.value.find((currency) => currency.code === code)?.minorUnits

  return { currencies: computed(() => currencies.value), minorUnits, ready: () => loading ?? Promise.resolve() }
}

/** Test helper: forget the cached list. */
export function resetCurrencies() {
  currencies.value = []
  loading = null
}
