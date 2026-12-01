<script setup lang="ts">
import { useToasts } from '@/stores/toasts'

const toasts = useToasts()
</script>

<template>
  <div class="pointer-events-none fixed inset-x-0 bottom-0 z-[60] flex flex-col items-center gap-2 p-4 sm:items-end" aria-live="polite">
    <TransitionGroup name="rise">
      <div
        v-for="toast in toasts.toasts"
        :key="toast.id"
        :role="toast.kind === 'error' ? 'alert' : 'status'"
        class="pointer-events-auto flex w-full max-w-sm items-start gap-3 rounded-card bg-surface p-4 shadow-float"
      >
        <span
          class="mt-1.5 size-2 shrink-0 rounded-full"
          :class="{ 'bg-positive': toast.kind === 'success', 'bg-negative': toast.kind === 'error', 'bg-primary': toast.kind === 'info' }"
          aria-hidden="true"
        />
        <p class="flex-1">{{ toast.message }}</p>
        <button
          type="button"
          class="-m-1 rounded-chip p-1 text-muted transition-colors duration-(--duration-fast) hover:text-ink"
          aria-label="Dismiss"
          @click="toasts.dismiss(toast.id)"
        >
          <svg viewBox="0 0 16 16" class="size-4" fill="none" stroke="currentColor" stroke-width="1.5" aria-hidden="true">
            <path d="M3.5 3.5l9 9m0-9l-9 9" stroke-linecap="round" />
          </svg>
        </button>
      </div>
    </TransitionGroup>
  </div>
</template>
