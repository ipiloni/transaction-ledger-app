<script setup lang="ts">
/**
 * Text input with its label, hint and error (BaseField). Password inputs get an eye button that shows
 * or hides what is typed; it never submits and stays out of the way of the browser's password manager.
 */
import { computed, ref, useAttrs } from 'vue'
import AppIcon from './AppIcon.vue'
import BaseField from './BaseField.vue'

defineOptions({ inheritAttrs: false })
defineProps<{ label: string; error?: string; hint?: string; optional?: boolean; mono?: boolean }>()
const model = defineModel<string>({ required: true })

const attrs = useAttrs()
const isPassword = computed(() => attrs.type === 'password')
const revealed = ref(false)
const type = computed(() => (isPassword.value && revealed.value ? 'text' : (attrs.type as string | undefined)))
</script>

<template>
  <BaseField v-slot="{ id, describedBy, invalid }" :label="label" :error="error" :hint="hint" :optional="optional">
    <div class="relative">
      <input
        :id="id"
        v-model="model"
        v-bind="$attrs"
        :type="type"
        :aria-describedby="describedBy"
        :aria-invalid="invalid || undefined"
        class="h-10 w-full rounded-control border bg-surface px-3 text-sm text-ink transition-colors duration-(--duration-fast) placeholder:text-muted focus:outline-none focus-visible:outline-2 focus-visible:outline-offset-0 focus-visible:outline-primary"
        :class="[invalid ? 'border-negative' : 'border-control', mono && 'font-mono', isPassword && 'pr-11']"
      />
      <button
        v-if="isPassword"
        type="button"
        class="absolute inset-y-0 right-0 grid w-10 place-items-center rounded-r-control text-muted transition-colors duration-(--duration-fast) hover:text-ink"
        :aria-label="revealed ? 'Hide password' : 'Show password'"
        :aria-pressed="revealed"
        :aria-controls="id"
        @click="revealed = !revealed"
      >
        <AppIcon :name="revealed ? 'eye-off' : 'eye'" :size="18" />
      </button>
    </div>
  </BaseField>
</template>
