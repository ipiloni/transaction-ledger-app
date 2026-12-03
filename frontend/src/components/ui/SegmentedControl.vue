<script setup lang="ts" generic="Value extends string">
/**
 * A small set of mutually exclusive options shown side by side ("I paid / I received", "All / Received
 * / Sent"). Built on native radio buttons, so arrow keys, Tab and screen readers behave as with any
 * radio group; only the look is custom.
 */
import { useId } from 'vue'

defineProps<{ label: string; options: { value: Value; label: string }[] }>()
const model = defineModel<Value>({ required: true })
const name = useId()
</script>

<template>
  <fieldset>
    <legend class="sr-only">{{ label }}</legend>
    <div class="inline-flex h-9 items-stretch rounded-control bg-ink/5 p-1">
      <label
        v-for="option in options"
        :key="option.value"
        class="flex cursor-pointer items-center rounded-[4px] px-3.5 font-medium whitespace-nowrap max-[374px]:px-2.5 max-[374px]:text-xs transition-colors duration-(--duration-fast) has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-primary"
        :class="model === option.value ? 'bg-surface text-ink shadow-sm' : 'text-muted hover:text-ink'"
      >
        <input v-model="model" type="radio" :name="name" :value="option.value" class="sr-only" />
        <span class="text-trim">{{ option.label }}</span>
      </label>
    </div>
  </fieldset>
</template>
