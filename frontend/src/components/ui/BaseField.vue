<script setup lang="ts">
/**
 * Label above, control in the slot, then either the error or the hint. The slot receives the ids to
 * wire aria-describedby and aria-invalid, so every input in the app is announced the same way.
 */
import { computed, useId } from 'vue'

const props = defineProps<{ label: string; error?: string; hint?: string; optional?: boolean }>()

const id = useId()
const messageId = `${id}-message`
const describedBy = computed(() => (props.error || props.hint ? messageId : undefined))
</script>

<template>
  <div class="flex flex-col gap-2">
    <label :for="id" class="text-sm font-medium text-ink">
      {{ label }}<span v-if="optional" class="font-normal text-muted"> (optional)</span>
    </label>
    <slot :id="id" :described-by="describedBy" :invalid="Boolean(error)" />
    <Transition name="fade" mode="out-in">
      <p v-if="error" :id="messageId" :key="error" class="text-xs leading-4 text-negative first-letter:uppercase" role="alert">{{ error }}</p>
      <p v-else-if="hint" :id="messageId" class="text-xs leading-4 text-muted">{{ hint }}</p>
    </Transition>
  </div>
</template>
