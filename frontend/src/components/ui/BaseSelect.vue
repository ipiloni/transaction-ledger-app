<script setup lang="ts" generic="T extends string | number">
import BaseField from './BaseField.vue'

defineOptions({ inheritAttrs: false })
defineProps<{ label: string; options: { value: T; label: string }[]; error?: string; hint?: string; srOnlyLabel?: boolean }>()
const model = defineModel<T>({ required: true })
</script>

<template>
  <BaseField v-slot="{ id, describedBy, invalid }" :label="label" :error="error" :hint="hint" :class="srOnlyLabel && '[&>label]:sr-only'">
    <select
      :id="id"
      v-model="model"
      v-bind="$attrs"
      :aria-describedby="describedBy"
      :aria-invalid="invalid || undefined"
      class="h-10 w-full cursor-pointer rounded-control border bg-surface px-3 text-sm text-ink focus:outline-none focus-visible:outline-2 focus-visible:outline-offset-0 focus-visible:outline-primary"
      :class="invalid ? 'border-negative' : 'border-control'"
    >
      <option v-for="option in options" :key="option.value" :value="option.value">{{ option.label }}</option>
    </select>
  </BaseField>
</template>
