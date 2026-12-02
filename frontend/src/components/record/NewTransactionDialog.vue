<script setup lang="ts">
/**
 * Record a transaction in three short steps (counterparty, amount, description) and a confirmation.
 * Mounted once in the app shell and driven by the `newTransaction` store. Server answers land back on
 * the step they concern: a rejected IBAN on the counterparty, a rejected amount on the amount.
 *
 * Idempotency: one key per distinct payload. Retrying the same entry (double click, a timeout) reuses
 * the key, so it is never recorded twice; changing any field gets a new key.
 */
import { computed, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError } from '@/api/client'
import { transactionsApi } from '@/api/endpoints'
import AmountStep, { type AmountChoice } from '@/components/record/AmountStep.vue'
import CounterpartyStep, { type ChosenCounterparty } from '@/components/record/CounterpartyStep.vue'
import RecordedStep from '@/components/record/RecordedStep.vue'
import ReviewStep from '@/components/record/ReviewStep.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import BaseDialog from '@/components/ui/BaseDialog.vue'
import { useCurrencies } from '@/composables/useCurrencies'
import { useRecipients } from '@/composables/useRecipients'
import { useNewTransaction } from '@/stores/newTransaction'
import { useToasts } from '@/stores/toasts'
import { formatMoney, groupIban } from '@/utils/format'

type Step = 'counterparty' | 'amount' | 'review' | 'done'
const ORDER: Step[] = ['counterparty', 'amount', 'review', 'done']
const SUBTITLES: Record<Step, string> = {
  counterparty: 'Step 1 of 3 · Who with',
  amount: 'Step 2 of 3 · How much',
  review: 'Step 3 of 3 · Describe and record',
  done: 'Recorded',
}
const START: AmountChoice = { direction: 'DEBIT', amount: '', currency: 'EUR' }

const store = useNewTransaction()
const toasts = useToasts()
const router = useRouter()
const recipients = useRecipients()
const { minorUnits } = useCurrencies()

const step = ref<Step>('counterparty')
const forward = ref(true)
const counterparty = ref<ChosenCounterparty | null>(null)
const movement = ref<AmountChoice>({ ...START })
const description = ref('')
const saving = ref(false)
const errors = reactive({ counterparty: '', amount: '', description: '', form: '' })
let attempt: { payload: string; key: string } | null = null

const progress = computed(() => Math.min(ORDER.indexOf(step.value) + 1, 3))
const summary = computed(() => {
  const sign = movement.value.direction === 'CREDIT' ? '+' : '−'
  return sign + formatMoney(movement.value.amount, movement.value.currency, minorUnits(movement.value.currency))
})

function go(next: Step) {
  forward.value = ORDER.indexOf(next) >= ORDER.indexOf(step.value)
  step.value = next
}

function clearErrors() {
  Object.assign(errors, { counterparty: '', amount: '', description: '', form: '' })
}

function start() {
  clearErrors()
  attempt = null
  movement.value = { ...START }
  description.value = ''
  counterparty.value = store.prefill ? { ...store.prefill, saveAs: null } : null
  forward.value = true
  step.value = counterparty.value ? 'amount' : 'counterparty'
}

watch(
  () => store.isOpen,
  (isOpen) => {
    if (!isOpen) return
    start()
    void recipients.load()
  },
  { immediate: true },
)

const open = computed({
  get: () => store.isOpen,
  set: (value: boolean) => (value ? store.open() : store.close()),
})

function onChoose(chosen: ChosenCounterparty) {
  counterparty.value = chosen
  errors.counterparty = ''
  go('amount')
}

function onAmount(choice: AmountChoice) {
  movement.value = choice
  errors.amount = ''
  go('review')
}

function back() {
  const index = ORDER.indexOf(step.value)
  if (index > 0) go(ORDER[index - 1] as Step)
}

async function onConfirm(text: string) {
  if (!counterparty.value) return
  description.value = text
  clearErrors()
  const transaction = { ...movement.value, description: text, counterpartyIban: counterparty.value.iban }
  const payload = JSON.stringify(transaction)
  if (attempt?.payload !== payload) attempt = { payload, key: crypto.randomUUID() }
  saving.value = true
  try {
    // A newly saved recipient first, so the entry is stored with its name. It is a convenience: if it
    // cannot be saved, the transaction is still recorded, and the user is told only once it is.
    const recipientSaved = await saveRecipientIfAsked(counterparty.value)
    await transactionsApi.create(transaction, attempt.key)
    if (!recipientSaved) toasts.info('The transaction is recorded, but the recipient could not be saved.')
    store.markRecorded()
    go('done')
  } catch (failure) {
    if (!(failure instanceof ApiError)) throw failure
    routeError(failure)
  } finally {
    saving.value = false
  }
}

/** False only when saving was asked for and failed (an already saved recipient counts as saved). */
async function saveRecipientIfAsked(chosen: ChosenCounterparty): Promise<boolean> {
  if (!chosen.saveAs) return true
  let saved = true
  try {
    await recipients.add(chosen.saveAs, chosen.iban)
  } catch (failure) {
    saved = failure instanceof ApiError && failure.code === 'RECIPIENT_ALREADY_SAVED'
  }
  chosen.saveAs = null // a retry must not try to save it again
  return saved
}

function routeError(error: ApiError) {
  if (error.fieldErrors.counterpartyIban) {
    errors.counterparty = `IBAN ${error.fieldErrors.counterpartyIban}`
    go('counterparty')
  } else if (error.fieldErrors.amount || error.fieldErrors.currency) {
    errors.amount = error.fieldErrors.amount ? `Amount ${error.fieldErrors.amount}` : `Currency ${error.fieldErrors.currency}`
    go('amount')
  } else if (error.fieldErrors.description) {
    errors.description = `Description ${error.fieldErrors.description}`
  } else {
    errors.form = error.message
  }
}

function recordAnother() {
  store.prefill = null
  start()
}

function viewActivity() {
  store.close()
  void router.push({ name: 'activity' })
}
</script>

<template>
  <BaseDialog v-model:open="open" title="New transaction" :description="SUBTITLES[step]" tall>
    <div v-if="step !== 'done'" class="-mt-3 mb-5 flex items-center gap-3">
      <button
        v-if="step !== 'counterparty'"
        type="button"
        class="-ml-2 flex h-8 items-center gap-1 rounded-control pr-2 pl-1 text-muted transition-colors duration-(--duration-fast) hover:bg-hover hover:text-ink"
        @click="back"
      >
        <AppIcon name="chevron-left" :size="18" />
        <span class="text-trim">Back</span>
      </button>
      <div class="flex flex-1 gap-1.5" aria-hidden="true">
        <span
          v-for="index in 3"
          :key="index"
          class="h-1 flex-1 rounded-full transition-colors duration-(--duration-slow)"
          :class="index <= progress ? 'bg-primary' : 'bg-line'"
        />
      </div>
    </div>

    <Transition :name="forward ? 'step-forward' : 'step-back'" mode="out-in">
      <CounterpartyStep
        v-if="step === 'counterparty'"
        :saved="recipients.saved.value"
        :recent="recipients.recent.value"
        :error="errors.counterparty"
        @choose="onChoose"
      />
      <AmountStep v-else-if="step === 'amount'" :initial="movement" :error="errors.amount" @submit="onAmount" />
      <ReviewStep
        v-else-if="step === 'review' && counterparty"
        :counterparty="counterparty"
        :movement="movement"
        :initial-description="description"
        :saving="saving"
        :description-error="errors.description"
        :error="errors.form"
        @confirm="onConfirm"
        @edit-counterparty="go('counterparty')"
        @edit-amount="go('amount')"
      />
      <RecordedStep
        v-else-if="step === 'done' && counterparty"
        :summary="summary"
        :counterparty="counterparty.name || groupIban(counterparty.iban)"
        :received="movement.direction === 'CREDIT'"
        @done="store.close()"
        @another="recordAnother"
        @view-activity="viewActivity"
      />
    </Transition>
  </BaseDialog>
</template>
