<script setup lang="ts">
/** Live checklist of the password rules the client can verify; the common-password list is checked by the server. */
import { computed } from 'vue'
import { PASSWORD_MAX, PASSWORD_MIN, passwordChecks } from '@/validation/rules'

const props = defineProps<{ password: string; email?: string }>()

const items = computed(() => {
  const checks = passwordChecks(props.password, props.email)
  return [
    { ok: checks.length && checks.bytes, label: `${PASSWORD_MIN} to ${PASSWORD_MAX} characters` },
    { ok: props.password !== '' && checks.notEmail, label: 'Does not contain your email name' },
    { ok: null, label: 'Not one of the most common passwords (checked when you submit)' },
  ]
})
</script>

<template>
  <ul class="space-y-1 text-xs leading-5" aria-label="Password requirements">
    <li v-for="item in items" :key="item.label" class="flex items-center gap-2" :class="item.ok ? 'text-positive' : 'text-muted'">
      <svg viewBox="0 0 12 12" class="size-3 shrink-0" fill="none" stroke="currentColor" stroke-width="1.5" aria-hidden="true">
        <path v-if="item.ok" d="M2.5 6.5l2.2 2.2 4.8-5" stroke-linecap="round" stroke-linejoin="round" />
        <circle v-else cx="6" cy="6" r="2" />
      </svg>
      <span>{{ item.label }}<span class="sr-only">{{ item.ok ? ' (met)' : '' }}</span></span>
    </li>
  </ul>
</template>
