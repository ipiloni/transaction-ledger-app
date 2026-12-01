<script setup lang="ts">
/**
 * The app's only button. One primary per screen; secondary and ghost for everything else.
 * The label is trimmed to its cap height (text-box), so it is centred by what the eye sees, the
 * capitals, instead of by the font's line box, which carries extra room above them and made labels
 * look low.
 */
withDefaults(
  defineProps<{
    variant?: 'primary' | 'secondary' | 'ghost' | 'danger'
    type?: 'button' | 'submit'
    loading?: boolean
    disabled?: boolean
    block?: boolean
  }>(),
  { variant: 'secondary', type: 'button', loading: false, disabled: false, block: false },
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
    <span :class="loading && 'invisible'" class="inline-flex items-center gap-2 [text-box:trim-both_cap_alphabetic]"><slot /></span>
    <span v-if="loading" class="absolute inset-0 flex items-center justify-center" aria-hidden="true">
      <span class="size-4 animate-spin rounded-full border-2 border-current border-r-transparent" />
    </span>
  </button>
</template>
