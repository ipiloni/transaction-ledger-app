<script setup lang="ts">
/**
 * Records one transaction. Validates as the backend does; each submit attempt of the same open form
 * reuses one Idempotency-Key, so a double click or a retried request can never record it twice.
 */
import { computed, ref } from 'vue'
import type { Direction, Transaction } from '@/api/types'
import { transactionsApi } from '@/api/endpoints'
import FormError from '@/components/FormError.vue'
import BaseButton from '@/components/ui/BaseButton.vue'
import BaseInput from '@/components/ui/BaseInput.vue'
import BaseSelect from '@/components/ui/BaseSelect.vue'
import { useCurrencies } from '@/composables/useCurrencies'
import { useForm } from '@/composables/useForm'
import { DESCRIPTION_MAX, amount, description, iban, normalizeAmount, normalizeIban, normalizeText } from '@/validation/rules'

const emit = defineEmits<{ created: [transaction: Transaction]; cancel: [] }>()

const { currencies, minorUnits } = useCurrencies()
const idempotencyKey = ref(crypto.randomUUID())

const form = useForm(
  { direction: 'DEBIT', amount: '', currency: 'EUR', description: '', counterpartyIban: '' },
  {
    amount: (value, values) => amount(minorUnits(values.currency))(value),
    currency: (value) => (currencies.value.length === 0 || minorUnits(value) !== undefined ? null : 'is not supported'),
    description,
    counterpartyIban: iban,
  },
)

const currencyOptions = computed(() =>
  (currencies.value.length ? currencies.value : [{ code: 'EUR', minorUnits: 2 }]).map((currency) => ({
    value: currency.code,
    label: currency.code,
  })),
)

const amountHint = computed(() => {
  const units = minorUnits(form.values.currency)
  if (units === undefined) return undefined
  return units === 0 ? `${form.values.currency} has no decimals` : `Up to ${units} decimals for ${form.values.currency}`
})

async function onSubmit() {
  let created: Transaction | undefined
  const ok = await form.submit(async () => {
    created = await transactionsApi.create(
      {
        direction: form.values.direction as Direction,
        amount: normalizeAmount(form.values.amount),
        currency: form.values.currency,
        description: normalizeText(form.values.description),
        counterpartyIban: normalizeIban(form.values.counterpartyIban),
      },
      idempotencyKey.value,
    )
  })
  if (ok && created) emit('created', created)
}
</script>

<template>
  <form class="space-y-4" novalidate @submit.prevent="onSubmit">
    <fieldset>
      <legend class="mb-2 text-sm font-medium">Type</legend>
      <div class="grid grid-cols-2 gap-2" role="radiogroup">
        <label
          v-for="option in [{ value: 'DEBIT', label: 'Outgoing', hint: 'Money you pay' }, { value: 'CREDIT', label: 'Incoming', hint: 'Money you receive' }]"
          :key="option.value"
          class="flex cursor-pointer flex-col rounded-control border px-3 py-2 transition-colors duration-(--duration-fast) has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-primary"
          :class="form.values.direction === option.value ? 'border-primary bg-tint/50' : 'border-control hover:bg-hover'"
        >
          <input v-model="form.values.direction" type="radio" name="direction" :value="option.value" class="sr-only" />
          <span class="font-medium">{{ option.label }}</span>
          <span class="text-xs text-muted">{{ option.hint }}</span>
        </label>
      </div>
    </fieldset>

    <div class="grid grid-cols-[minmax(0,1fr)_7rem] gap-3">
      <BaseInput
        v-model="form.values.amount"
        label="Amount"
        inputmode="decimal"
        autocomplete="off"
        placeholder="0.00"
        class="num"
        :hint="amountHint"
        :error="form.errors.amount"
        @blur="form.validateField('amount')"
      />
      <BaseSelect
        v-model="form.values.currency"
        label="Currency"
        :options="currencyOptions"
        :error="form.errors.currency"
        @change="form.errors.amount && form.validateField('amount')"
      />
    </div>

    <BaseInput
      v-model="form.values.description"
      label="Description"
      autocomplete="off"
      :maxlength="DESCRIPTION_MAX + 50"
      :hint="`${normalizeText(form.values.description).length}/${DESCRIPTION_MAX}`"
      :error="form.errors.description"
      @blur="form.validateField('description')"
    />

    <BaseInput
      v-model="form.values.counterpartyIban"
      label="Counterparty IBAN"
      autocomplete="off"
      autocapitalize="characters"
      spellcheck="false"
      placeholder="DE89 3704 0044 0532 0130 00"
      mono
      hint="Format and checksum are verified. This does not confirm the account exists."
      :error="form.errors.counterpartyIban"
      @blur="form.validateField('counterpartyIban')"
    />

    <FormError :message="form.formError.value" />

    <div class="flex flex-col-reverse gap-2 pt-2 sm:flex-row sm:justify-end">
      <BaseButton @click="emit('cancel')">Cancel</BaseButton>
      <BaseButton type="submit" variant="primary" :loading="form.submitting.value">Record transaction</BaseButton>
    </div>
  </form>
</template>
