<script setup lang="ts" generic="Row extends Record<string, unknown>">
/**
 * The one table format of the app. Every table uses it, so they all look and behave alike:
 * - columns are declared once (label, alignment, sortability) and cells come from `cell-<key>` slots;
 * - sorting is driven from outside (server-side), shown with aria-sort; every sortable column shows an
 *   icon (a neutral up/down pair, or the arrow of the active direction) so it reads as clickable;
 * - loading keeps the layout (grey bars at the real row height), errors and empty results keep the frame;
 * - optional group rows (e.g. one per day, like a bank statement);
 * - below 768px the same rows become stacked cards with labels, instead of a table to scroll sideways.
 */
import { computed } from 'vue'
import AppIcon from './AppIcon.vue'

export interface Column {
  key: string
  label: string
  align?: 'left' | 'right'
  /** The sort field this column toggles, when it is sortable. */
  sortField?: string
  /** Hidden on the phone card layout when the information is already in another cell. */
  hideOnCard?: boolean
  /** Shown as the card's heading on phones instead of as a labelled line. */
  cardTitle?: boolean
  /** Shown on phones at the right of the card's heading (an amount, an action), like a list row. */
  cardAside?: boolean
  /** A shorter label for the phone cards, where the line is narrow. */
  cardLabel?: string
}

export interface SortState {
  field: string
  direction: 'asc' | 'desc'
}

const props = withDefaults(
  defineProps<{
    caption: string
    columns: Column[]
    rows: Row[]
    rowKey: keyof Row
    loading?: boolean
    error?: string
    emptyText?: string
    sort?: SortState
    groupBy?: (row: Row) => string
    highlight?: Set<unknown>
    skeletonRows?: number
  }>(),
  { loading: false, error: '', emptyText: 'Nothing here yet.', sort: undefined, groupBy: undefined, highlight: undefined, skeletonRows: 6 },
)

const emit = defineEmits<{ sort: [field: string]; retry: [] }>()

interface Group {
  label: string | null
  rows: Row[]
}

const groups = computed<Group[]>(() => {
  if (!props.groupBy) return [{ label: null, rows: props.rows }]
  const result: Group[] = []
  for (const row of props.rows) {
    const label = props.groupBy(row)
    const last = result[result.length - 1]
    if (last && last.label === label) last.rows.push(row)
    else result.push({ label, rows: [row] })
  }
  return result
})

const showSkeleton = computed(() => props.loading && props.rows.length === 0)
const isEmpty = computed(() => !props.loading && !props.error && props.rows.length === 0)

function ariaSort(column: Column): 'ascending' | 'descending' | 'none' | undefined {
  if (!column.sortField) return undefined
  if (props.sort?.field !== column.sortField) return 'none'
  return props.sort.direction === 'asc' ? 'ascending' : 'descending'
}

function sortIcon(column: Column) {
  if (!props.sort || props.sort.field !== column.sortField) return 'sort'
  return props.sort.direction === 'asc' ? 'arrow-up' : 'arrow-down'
}

const alignClass = (column: Column) => (column.align === 'right' ? 'text-right' : 'text-left')
</script>

<template>
  <div class="overflow-hidden rounded-card border border-line bg-surface" :aria-busy="loading">
    <!-- Desktop and tablet: a real table -->
    <table class="hidden w-full border-collapse md:table">
      <caption class="sr-only">{{ caption }}</caption>
      <thead>
        <tr>
          <th
            v-for="column in columns"
            :key="column.key"
            scope="col"
            :aria-sort="ariaSort(column)"
            class="h-10 px-4 align-middle text-xs font-normal text-muted first:pl-5 last:pr-5"
            :class="alignClass(column)"
          >
            <button
              v-if="column.sortField"
              type="button"
              class="group inline-flex items-center gap-1 align-middle rounded-chip transition-colors duration-(--duration-fast) hover:text-ink"
              :class="[column.align === 'right' && 'flex-row-reverse', sort?.field === column.sortField && 'font-medium text-ink']"
              @click="emit('sort', column.sortField)"
            >
              <span class="text-trim">{{ column.label }}</span>
              <AppIcon
                :name="sortIcon(column)"
                :size="14"
                :stroke-width="2"
                :class="sort?.field === column.sortField ? 'text-primary' : 'text-muted/70 group-hover:text-ink'"
              />
            </button>
            <template v-else>{{ column.label }}</template>
          </th>
        </tr>
      </thead>
      <tbody v-if="showSkeleton">
        <tr v-for="index in skeletonRows" :key="index" class="border-t border-rule">
          <td v-for="column in columns" :key="column.key" class="h-12 px-4 first:pl-5 last:pr-5" :class="alignClass(column)">
            <span class="inline-block h-3 w-3/5 rounded-chip bg-rule" />
          </td>
        </tr>
      </tbody>
      <template v-for="group in groups" v-else :key="group.label ?? 'all'">
        <tbody>
          <tr v-if="group.label">
            <th :colspan="columns.length" scope="rowgroup" class="border-t border-rule bg-ground/60 px-5 pt-4 pb-2 text-left text-xs font-medium text-muted">
              {{ group.label }}
            </th>
          </tr>
          <TransitionGroup name="row" appear>
            <tr
              v-for="row in group.rows"
              :key="String(row[rowKey])"
              class="border-t border-rule transition-colors duration-(--duration-fast) hover:bg-hover"
              :class="highlight?.has(row[rowKey]) && 'bg-tint/40'"
            >
              <td v-for="column in columns" :key="column.key" class="h-12 px-4 first:pl-5 last:pr-5" :class="alignClass(column)">
                <slot :name="`cell-${column.key}`" :row="row">{{ row[column.key] }}</slot>
              </td>
            </tr>
          </TransitionGroup>
        </tbody>
      </template>
    </table>

    <!-- Phone: the same rows as labelled cards -->
    <div class="md:hidden">
      <p class="sr-only">{{ caption }}</p>
      <div v-if="sort && columns.some((column) => column.sortField)" class="flex gap-2 overflow-x-auto px-4 pt-4 pb-1" role="group" aria-label="Sort by">
        <button
          v-for="column in columns.filter((candidate) => candidate.sortField)"
          :key="column.key"
          type="button"
          class="flex h-9 shrink-0 items-center gap-1.5 rounded-control border px-3 text-sm transition-colors duration-(--duration-fast)"
          :class="sort.field === column.sortField ? 'border-ink text-ink' : 'border-control text-muted'"
          :aria-pressed="sort.field === column.sortField"
          @click="emit('sort', column.sortField!)"
        >
          <span class="text-trim">{{ column.label }}</span>
          <span class="sr-only">{{ sort.field === column.sortField ? (sort.direction === 'asc' ? ', ascending' : ', descending') : '' }}</span>
          <AppIcon :name="sortIcon(column)" :size="14" :stroke-width="2" :class="sort.field === column.sortField ? 'text-primary' : 'text-muted/70'" />
        </button>
      </div>
      <ul v-if="showSkeleton">
        <li v-for="index in 4" :key="index" class="space-y-2 border-t border-rule px-4 py-4 first:border-t-0">
          <span class="block h-4 w-1/2 rounded-chip bg-rule" />
          <span class="block h-3 w-3/4 rounded-chip bg-rule" />
        </li>
      </ul>
      <template v-for="group in groups" v-else :key="group.label ?? 'all'">
        <p v-if="group.label" class="bg-ground/60 px-4 pt-4 pb-2 text-xs font-medium text-muted">{{ group.label }}</p>
        <TransitionGroup tag="ul" name="row" appear>
          <li
            v-for="row in group.rows"
            :key="String(row[rowKey])"
            class="border-t border-rule px-4 py-3"
            :class="highlight?.has(row[rowKey]) && 'bg-tint/40'"
          >
            <div class="flex items-start justify-between gap-4">
              <template v-for="column in columns" :key="column.key">
                <div v-if="column.cardTitle" class="min-w-0 font-medium">
                  <slot :name="`cell-${column.key}`" :row="row">{{ row[column.key] }}</slot>
                </div>
              </template>
              <template v-for="column in columns" :key="column.key">
                <div v-if="column.cardAside" class="shrink-0 text-right">
                  <slot :name="`cell-${column.key}`" :row="row">{{ row[column.key] }}</slot>
                </div>
              </template>
            </div>
            <dl v-if="columns.some((column) => !column.cardTitle && !column.cardAside && !column.hideOnCard)" class="mt-1 grid grid-cols-[auto_1fr] gap-x-4 gap-y-1">
              <template v-for="column in columns" :key="column.key">
                <template v-if="!column.cardTitle && !column.cardAside && !column.hideOnCard">
                  <dt class="text-xs leading-5 text-muted">{{ column.cardLabel ?? column.label }}</dt>
                  <dd class="min-w-0 text-right">
                    <slot :name="`cell-${column.key}`" :row="row">{{ row[column.key] }}</slot>
                  </dd>
                </template>
              </template>
            </dl>
          </li>
        </TransitionGroup>
      </template>
    </div>

    <!-- States that replace the rows but keep the frame -->
    <div v-if="error" class="flex flex-wrap items-center justify-between gap-3 border-t border-rule px-5 py-4" role="alert">
      <p class="text-negative">{{ error }}</p>
      <button type="button" class="font-medium underline-offset-4 hover:underline" @click="emit('retry')">Try again</button>
    </div>
    <p v-else-if="isEmpty" class="border-t border-rule px-5 py-10 text-center text-muted">{{ emptyText }}</p>

    <footer v-if="$slots.footer" class="border-t border-rule px-5 py-3">
      <slot name="footer" />
    </footer>
  </div>
</template>
