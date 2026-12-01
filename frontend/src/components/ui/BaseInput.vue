<script setup lang="ts">
import BaseField from './BaseField.vue'

defineOptions({ inheritAttrs: false })
defineProps<{ label: string; error?: string; hint?: string; optional?: boolean; mono?: boolean }>()
const model = defineModel<string>({ required: true })
</script>

<template>
  <BaseField v-slot="{ id, describedBy, invalid }" :label="label" :error="error" :hint="hint" :optional="optional">
    <input
      :id="id"
      v-model="model"
      v-bind="$attrs"
      :aria-describedby="describedBy"
      :aria-invalid="invalid || undefined"
      class="h-10 w-full rounded-control border bg-surface px-3 text-sm text-ink transition-colors duration-(--duration-fast) placeholder:text-muted focus:outline-none focus-visible:outline-2 focus-visible:outline-offset-0 focus-visible:outline-primary"
      :class="[invalid ? 'border-negative' : 'border-control', mono && 'font-mono']"
    />
  </BaseField>
</template>
