<script setup lang="ts">
/**
 * The app's only button. One primary per screen; secondary and ghost for everything else.
 * The label sits in its own element trimmed to cap height (.text-trim), and the optional icon is
 * passed as a prop rather than in the slot, so the label is centred by its letters and level with
 * the icon.
 */
import AppIcon, { type IconName } from './AppIcon.vue'

withDefaults(
  defineProps<{
    variant?: 'primary' | 'secondary' | 'ghost' | 'danger'
    icon?: IconName
    iconSize?: number
    type?: 'button' | 'submit'
    loading?: boolean
    disabled?: boolean
    block?: boolean
  }>(),
  { variant: 'secondary', icon: undefined, iconSize: 18, type: 'button', loading: false, disabled: false, block: false },
)
</script>

<template>
  <button
    :type="type"
    :disabled="disabled || loading"
    :aria-busy="loading || undefined"
    class="relative inline-flex items-center justify-center gap-2 rounded-control px-4 text-sm font-medium whitespace-nowrap select-none transition-[background-color,border-color,color,transform] duration-(--duration-fast) ease-out active:scale-[0.98] disabled:cursor-not-allowed disabled:opacity-60 disabled:active:scale-100"
    :class="[
      block ? 'h-11 w-full sm:h-9' : 'h-9',
      variant === 'primary' && 'bg-primary text-primary-ink hover:bg-primary-hover',
      variant === 'secondary' && 'border border-control bg-surface text-ink hover:bg-hover',
      variant === 'ghost' && 'text-ink hover:bg-hover',
      variant === 'danger' && 'border border-control bg-surface text-negative hover:bg-negative-bg',
    ]"
  >
    <span :class="loading && 'invisible'" class="inline-flex items-center gap-2">
      <AppIcon v-if="icon" :name="icon" :size="iconSize" />
      <span class="text-trim"><slot /></span>
    </span>
    <span v-if="loading" class="absolute inset-0 flex items-center justify-center" aria-hidden="true">
      <span class="size-4 animate-spin rounded-full border-2 border-current border-r-transparent" />
    </span>
  </button>
</template>
