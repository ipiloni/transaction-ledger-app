<script setup lang="ts">
/** The end of the flow: what was recorded, and what to do next. */
import BaseButton from '@/components/ui/BaseButton.vue'

defineProps<{ summary: string; counterparty: string; received: boolean }>()
const emit = defineEmits<{ done: []; another: []; viewActivity: [] }>()
</script>

<template>
  <div class="flex flex-1 flex-col items-center gap-6 pt-2 text-center">
    <span class="success-mark grid size-16 place-items-center rounded-full bg-primary text-primary-ink">
      <svg viewBox="0 0 24 24" class="size-8" fill="none" stroke="currentColor" stroke-width="2.25" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
        <path class="success-check" d="m5 12.5 4.5 4.5L19 7.5" />
      </svg>
    </span>
    <div role="status">
      <p class="text-muted">Transaction recorded</p>
      <p class="num mt-1 text-3xl font-medium tracking-tight" :class="received && 'text-primary'">{{ summary }}</p>
      <p class="mt-1 text-muted">
        {{ received ? 'from' : 'to' }} <span class="font-medium text-ink">{{ counterparty }}</span>
      </p>
    </div>
    <div class="mt-auto flex w-full flex-col gap-2 sm:flex-row-reverse">
      <BaseButton variant="primary" block @click="emit('done')">Done</BaseButton>
      <BaseButton block @click="emit('another')">Record another</BaseButton>
      <BaseButton variant="ghost" block @click="emit('viewActivity')">View activity</BaseButton>
    </div>
  </div>
</template>
