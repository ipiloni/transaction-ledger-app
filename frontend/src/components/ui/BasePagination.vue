<script setup lang="ts">
/**
 * Pagination for every table: the visible range, a page size choice and previous/next. `maxPage` is the
 * deepest page the API serves; past it, narrowing the filters is the way on.
 */
import { computed } from 'vue'

const props = defineProps<{ page: number; size: number; total: number; sizes: readonly number[]; maxPage?: number }>()
const emit = defineEmits<{ page: [page: number]; size: [size: number] }>()

const from = computed(() => (props.total === 0 ? 0 : props.page * props.size + 1))
const to = computed(() => Math.min(props.total, (props.page + 1) * props.size))
const lastPage = computed(() =>
  Math.min(props.maxPage ?? Infinity, Math.max(0, Math.ceil(props.total / props.size) - 1)),
)
const number = new Intl.NumberFormat('en-GB')
</script>

<template>
  <nav class="flex flex-wrap items-center justify-between gap-3" aria-label="Pagination">
    <p class="num text-muted" aria-live="polite">
      <template v-if="total > 0">{{ number.format(from) }}–{{ number.format(to) }} of {{ number.format(total) }}</template>
      <template v-else>0 results</template>
    </p>
    <div class="flex items-center gap-2">
      <label class="flex items-center gap-2 text-muted">
        <span class="hidden sm:inline">Rows</span>
        <select
          class="h-9 cursor-pointer rounded-control border border-control bg-surface px-2 text-ink"
          :value="size"
          aria-label="Rows per page"
          @change="emit('size', Number(($event.target as HTMLSelectElement).value))"
        >
          <option v-for="option in sizes" :key="option" :value="option">{{ option }}</option>
        </select>
      </label>
      <button
        type="button"
        class="h-9 rounded-control border border-control bg-surface px-3 transition-colors duration-(--duration-fast) hover:bg-hover disabled:cursor-not-allowed disabled:opacity-50"
        :disabled="page === 0"
        @click="emit('page', page - 1)"
      >
        <span class="block text-trim">Previous</span>
      </button>
      <button
        type="button"
        class="h-9 rounded-control border border-control bg-surface px-3 transition-colors duration-(--duration-fast) hover:bg-hover disabled:cursor-not-allowed disabled:opacity-50"
        :disabled="page >= lastPage"
        @click="emit('page', page + 1)"
      >
        <span class="block text-trim">Next</span>
      </button>
    </div>
  </nav>
</template>
