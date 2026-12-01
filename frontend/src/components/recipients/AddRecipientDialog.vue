<script setup lang="ts">
/** Save a counterparty: its IBAN (format and check digits verified) and the name to show for it. */
import { watch } from 'vue'
import FormError from '@/components/FormError.vue'
import BaseButton from '@/components/ui/BaseButton.vue'
import BaseDialog from '@/components/ui/BaseDialog.vue'
import BaseInput from '@/components/ui/BaseInput.vue'
import { useForm } from '@/composables/useForm'
import { useRecipients } from '@/composables/useRecipients'
import { useToasts } from '@/stores/toasts'
import { IBAN_INPUT_MAX, NAME_MAX, filterIbanInput, iban, normalizeIban, normalizeText, recipientName } from '@/validation/rules'

const open = defineModel<boolean>('open', { required: true })

const toasts = useToasts()
const recipients = useRecipients()

const form = useForm(
  { iban: '', name: '' },
  {
    iban,
    name: recipientName,
  },
)

// Only letters, digits and spaces can be typed into the IBAN.
watch(
  () => form.values.iban,
  (typed) => {
    const filtered = filterIbanInput(typed)
    if (filtered !== typed) form.values.iban = filtered
  },
)

watch(open, (isOpen) => {
  if (!isOpen) return
  form.reset()
})

async function onSubmit() {
  const ok = await form.submit(async () => {
    await recipients.add(normalizeText(form.values.name), normalizeIban(form.values.iban))
  })
  if (ok) {
    toasts.success('Recipient saved.')
    open.value = false
  }
}
</script>

<template>
  <BaseDialog v-model:open="open" title="Add recipient" description="Save someone you deal with often to record their transactions in two taps.">
    <form class="flex flex-col gap-4" novalidate @submit.prevent="onSubmit">
      <BaseInput
        v-model="form.values.iban"
        label="IBAN"
        :maxlength="IBAN_INPUT_MAX"
        placeholder="DE89 3704 0044 0532 0130 00"
        autocomplete="off"
        autocapitalize="characters"
        spellcheck="false"
        mono
        hint="Format and check digits are verified."
        :error="form.errors.iban"
        @blur="form.validateField('iban')"
      />
      <BaseInput
        v-model="form.values.name"
        label="Name"
        :maxlength="NAME_MAX"
        placeholder="e.g. Northside Lettings"
        autocomplete="off"
        :error="form.errors.name"
        @blur="form.validateField('name')"
      />
      <FormError :message="form.formError.value" />
      <div class="flex flex-col-reverse gap-2 pt-2 sm:flex-row sm:justify-end">
        <BaseButton @click="open = false">Cancel</BaseButton>
        <BaseButton type="submit" variant="primary" :loading="form.submitting.value">Save recipient</BaseButton>
      </div>
    </form>
  </BaseDialog>
</template>
