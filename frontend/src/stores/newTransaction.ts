import { defineStore } from 'pinia'
import { ref } from 'vue'

export interface Counterparty {
  iban: string
  /** A saved recipient's name, or empty for an IBAN that is not saved. */
  name: string
}

/**
 * The "new transaction" form is one dialog for the whole app, opened from the bottom bar, the top bar,
 * Home or a recipient row. Screens that list transactions watch `recorded` to refresh after a save.
 */
export const useNewTransaction = defineStore('newTransaction', () => {
  const isOpen = ref(false)
  const prefill = ref<Counterparty | null>(null)
  /** Bumped after every recorded transaction. */
  const recorded = ref(0)

  function open(counterparty?: Counterparty) {
    prefill.value = counterparty ?? null
    isOpen.value = true
  }

  function close() {
    isOpen.value = false
  }

  function markRecorded() {
    recorded.value++
  }

  return { isOpen, prefill, recorded, open, close, markRecorded }
})
