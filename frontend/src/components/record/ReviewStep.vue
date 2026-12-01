<script setup lang="ts">
/** Step 3: what it was for, then one last look at the entry before it is recorded. */
import { computed, ref } from 'vue'
import FormError from '@/components/FormError.vue'
import type { AmountChoice } from '@/components/record/AmountStep.vue'
import type { ChosenCounterparty } from '@/components/record/CounterpartyStep.vue'
import BaseButton from '@/components/ui/BaseButton.vue'
import BaseInput from '@/components/ui/BaseInput.vue'
import { useCurrencies } from '@/composables/useCurrencies'
import { formatMoney, groupIban } from '@/utils/format'
import { DESCRIPTION_MAX, description as descriptionRule, normalizeText } from '@/validation/rules'

const props = defineProps<{
  counterparty: ChosenCounterparty
  movement: AmountChoice
  initialDescription: string
  saving: boolean
  descriptionError?: string
  error?: string
}>()
const emit = defineEmits<{ confirm: [description: string]; editCounterparty: []; editAmount: [] }>()

const { minorUnits } = useCurrencies()
const text = ref(props.initialDescription)
const localError = ref('')
const money = computed(() => formatMoney(props.movement.amount, props.movement.currency, minorUnits(props.movement.currency)))
const received = computed(() => props.movement.direction === 'CREDIT')

function onSubmit() {
  const message = descriptionRule(text.value)
  localError.value = message ? `Description ${message}` : ''
  if (!message) emit('confirm', normalizeText(text.value))
}
</script>

<template>
  <form class="flex flex-1 flex-col gap-5" novalidate @submit.prevent="onSubmit">
    <dl class="divide-y divide-rule rounded-card border border-line">
      <div class="flex items-start justify-between gap-4 p-4">
        <div class="min-w-0">
          <dt class="text-xs text-muted">{{ received ? 'From' : 'To' }}</dt>
          <dd class="mt-0.5 truncate font-medium">{{ counterparty.name || groupIban(counterparty.iban) }}</dd>
          <dd v-if="counterparty.name" class="truncate font-mono text-xs text-muted">{{ groupIban(counterparty.iban) }}</dd>
        </div>
        <button type="button" class="shrink-0 font-medium underline decoration-line underline-offset-4 hover:decoration-ink" @click="emit('editCounterparty')">
          Change
        </button>
      </div>
      <div class="flex items-center justify-between gap-4 p-4">
        <div>
          <dt class="text-xs text-muted">{{ received ? 'Received' : 'Paid' }}</dt>
          <dd class="num mt-0.5 text-xl font-medium" :class="received && 'text-primary'">{{ received ? '+' : '−' }}{{ money }}</dd>
        </div>
        <button type="button" class="font-medium underline decoration-line underline-offset-4 hover:decoration-ink" @click="emit('editAmount')">
          Change
        </button>
      </div>
    </dl>

    <BaseInput
      v-model="text"
      label="Description"
      :placeholder="received ? 'e.g. Salary, November' : 'e.g. Flat rent, December'"
      autocomplete="off"
      :maxlength="DESCRIPTION_MAX + 50"
      :hint="`${normalizeText(text).length}/${DESCRIPTION_MAX}`"
      :error="localError || descriptionError"
    />

    <FormError :message="error ?? ''" />

    <BaseButton type="submit" variant="primary" class="mt-auto" block :loading="saving">Record transaction</BaseButton>
  </form>
</template>
