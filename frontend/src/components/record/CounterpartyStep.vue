<script setup lang="ts">
/**
 * Step 1: the other party. One field does both jobs: typing a name filters saved and recent
 * counterparties, typing an IBAN validates it as it is typed (format and check digits) and offers to
 * save it as a recipient for next time.
 */
import { computed, ref } from 'vue'
import type { Recipient } from '@/api/types'
import PayeeRow from '@/components/record/PayeeRow.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import BaseButton from '@/components/ui/BaseButton.vue'
import BaseInput from '@/components/ui/BaseInput.vue'
import type { Counterparty } from '@/stores/newTransaction'
import { groupIban } from '@/utils/format'
import { NAME_MAX, iban as ibanRule, normalizeIban, normalizeText, recipientName } from '@/validation/rules'

export interface ChosenCounterparty extends Counterparty {
  /** Save as a recipient with this name once the transaction is recorded. */
  saveAs: string | null
}

const props = defineProps<{ saved: Recipient[]; recent: Counterparty[]; error?: string }>()
const emit = defineEmits<{ choose: [counterparty: ChosenCounterparty] }>()

const query = ref('')
const save = ref(false)
const saveName = ref('')
const saveNameError = ref('')

const normalized = computed(() => normalizeIban(query.value))
/** Two letters and two digits: the user is typing an IBAN rather than searching by name. */
const typingIban = computed(() => /^[A-Z]{2}\d{2}/.test(normalized.value))
const ibanError = computed(() =>
  typingIban.value && normalized.value.length >= 15 && ibanRule(normalized.value)
    ? 'Check the IBAN: the format or the check digits are not valid'
    : '',
)
const validIban = computed(() => typingIban.value && normalized.value.length >= 15 && !ibanError.value)
const savedMatch = computed(() => props.saved.find((recipient) => recipient.iban === normalized.value))

function matches(name: string, iban: string) {
  const text = normalizeText(query.value).toLowerCase()
  return text === '' || name.toLowerCase().includes(text) || iban.includes(normalized.value)
}
const savedShown = computed(() => props.saved.filter((recipient) => matches(recipient.name, recipient.iban)))
const recentShown = computed(() => props.recent.filter((counterparty) => matches(counterparty.name, counterparty.iban)))

function choose(counterparty: Counterparty) {
  emit('choose', { ...counterparty, saveAs: null })
}

function continueWithIban() {
  if (!validIban.value) return
  if (savedMatch.value) return choose(savedMatch.value)
  saveNameError.value = save.value ? (recipientName(saveName.value) ?? '') : ''
  if (saveNameError.value) return
  const name = save.value ? normalizeText(saveName.value) : ''
  emit('choose', { iban: normalized.value, name, saveAs: save.value ? name : null })
}
</script>

<template>
  <form class="flex flex-1 flex-col gap-5" novalidate @submit.prevent="continueWithIban">
    <BaseInput
      v-model="query"
      label="Name or IBAN"
      autofocus
      maxlength="100"
      placeholder="Search recipients or paste an IBAN"
      autocomplete="off"
      autocapitalize="characters"
      spellcheck="false"
      :error="error || ibanError"
      :mono="typingIban"
    />

    <Transition name="rise" mode="out-in">
      <div v-if="validIban && !savedMatch" key="new" class="rounded-card border border-line p-4">
        <p class="font-mono text-[13px]">{{ groupIban(normalized) }}</p>
        <p class="mt-2 flex items-center gap-2 text-muted">
          <AppIcon name="check" :size="18" class="text-primary" />
          Valid IBAN. It is recorded as given; this does not confirm the account exists.
        </p>
        <label class="mt-4 flex cursor-pointer items-center gap-2.5">
          <input v-model="save" type="checkbox" class="size-4 accent-primary" />
          <span>Save to my recipients</span>
        </label>
        <div v-if="save" class="mt-3">
          <BaseInput v-model="saveName" label="Recipient name" autocomplete="off" :maxlength="NAME_MAX" :error="saveNameError" />
        </div>
      </div>
    </Transition>

    <section v-if="!typingIban || savedShown.length" aria-labelledby="saved-heading">
      <h3 id="saved-heading" class="mb-1 px-2 text-xs font-medium text-muted">Saved recipients</h3>
      <ul v-if="savedShown.length">
        <li v-for="recipient in savedShown" :key="recipient.id">
          <PayeeRow :name="recipient.name" :iban="recipient.iban" @select="choose(recipient)" />
        </li>
      </ul>
      <p v-else class="px-2 py-2 text-muted">
        {{ saved.length ? 'No saved recipient matches.' : 'No saved recipients yet. Paste an IBAN to start.' }}
      </p>
    </section>

    <section v-if="recentShown.length" aria-labelledby="recent-heading">
      <h3 id="recent-heading" class="mb-1 px-2 text-xs font-medium text-muted">Recent</h3>
      <ul>
        <li v-for="counterparty in recentShown" :key="counterparty.iban">
          <PayeeRow :name="counterparty.name" :iban="counterparty.iban" @select="choose(counterparty)" />
        </li>
      </ul>
    </section>

    <BaseButton v-if="validIban" type="submit" variant="primary" class="mt-auto" block>Continue</BaseButton>
  </form>
</template>
