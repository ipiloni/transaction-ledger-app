<script setup lang="ts">
/**
 * A date field in the app's own style: a trigger that looks like the other inputs and a month calendar
 * in a popover. The value is a local day, "YYYY-MM-DD", or "" for none.
 * - The range between `rangeStart` and `rangeEnd` is shaded, so From and To read as one period.
 * - `min` / `max` disable the days outside them (To can never end before From).
 * - Keyboard: arrows move by day and week, PageUp / PageDown by month, Home / End to the week's ends,
 *   Enter picks, Escape closes and returns focus to the trigger.
 */
import { computed, nextTick, onBeforeUnmount, ref, useId, watch } from 'vue'
import AppIcon from './AppIcon.vue'

const props = withDefaults(
  defineProps<{
    label: string
    min?: string
    max?: string
    rangeStart?: string
    rangeEnd?: string
    placeholder?: string
    /** Where the popover lines up with the trigger on phones, so it never runs off the screen. */
    align?: 'start' | 'end'
  }>(),
  { min: '', max: '', rangeStart: '', rangeEnd: '', placeholder: 'Any date', align: 'start' },
)
const model = defineModel<string>({ required: true })

const LOCALE = 'en-GB'
const WEEKDAYS = ['Mo', 'Tu', 'We', 'Th', 'Fr', 'Sa', 'Su']
const id = useId()
const open = ref(false)
const root = ref<HTMLElement | null>(null)
const trigger = ref<HTMLButtonElement | null>(null)
const grid = ref<HTMLElement | null>(null)

const pad = (value: number) => String(value).padStart(2, '0')
const toValue = (date: Date) => `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
function fromValue(value: string): Date | null {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value)
  return match ? new Date(Number(match[1]), Number(match[2]) - 1, Number(match[3])) : null
}

const today = toValue(new Date())
/** The day that holds keyboard focus inside the calendar; its month is the month shown. */
const focused = ref(fromValue(model.value) ?? new Date())

const shown = computed(() => new Date(focused.value.getFullYear(), focused.value.getMonth(), 1))
const monthLabel = computed(() => new Intl.DateTimeFormat(LOCALE, { month: 'long', year: 'numeric' }).format(shown.value))
const display = computed(() => {
  const date = fromValue(model.value)
  return date ? new Intl.DateTimeFormat(LOCALE, { day: 'numeric', month: 'short', year: 'numeric' }).format(date) : ''
})

interface Day {
  value: string
  day: number
  label: string
  disabled: boolean
}

/** The month's days, preceded by blanks so the 1st falls under its weekday (weeks start on Monday). */
const cells = computed<(Day | null)[]>(() => {
  const year = shown.value.getFullYear()
  const month = shown.value.getMonth()
  const blanks = (shown.value.getDay() + 6) % 7
  const length = new Date(year, month + 1, 0).getDate()
  const name = new Intl.DateTimeFormat(LOCALE, { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })
  const days: Day[] = Array.from({ length }, (_, index) => {
    const date = new Date(year, month, index + 1)
    const value = toValue(date)
    return { value, day: index + 1, label: name.format(date), disabled: (props.min !== '' && value < props.min) || (props.max !== '' && value > props.max) }
  })
  return [...Array<null>(blanks).fill(null), ...days]
})

function inRange(value: string) {
  return props.rangeStart !== '' && props.rangeEnd !== '' && value > props.rangeStart && value < props.rangeEnd
}

async function focusDay() {
  await nextTick()
  grid.value?.querySelector<HTMLButtonElement>(`[data-date="${toValue(focused.value)}"]`)?.focus()
}

/** A day kept inside min / max, so the calendar never opens on a month where nothing can be picked. */
function withinLimits(value: string): string {
  if (props.min !== '' && value < props.min) return props.min
  if (props.max !== '' && value > props.max) return props.max
  return value
}

function show() {
  focused.value = fromValue(model.value || withinLimits(today)) ?? new Date()
  open.value = true
  void focusDay()
}

function close(returnFocus = true) {
  open.value = false
  if (returnFocus) trigger.value?.focus()
}

function pick(day: Day) {
  if (day.disabled) return
  model.value = day.value
  close()
}

function moveMonth(delta: number) {
  const date = new Date(focused.value)
  const target = new Date(date.getFullYear(), date.getMonth() + delta, 1)
  const lastDay = new Date(target.getFullYear(), target.getMonth() + 1, 0).getDate()
  focused.value = new Date(target.getFullYear(), target.getMonth(), Math.min(date.getDate(), lastDay))
}

function onGridKeydown(event: KeyboardEvent) {
  const date = new Date(focused.value)
  const weekday = (date.getDay() + 6) % 7
  const moves: Record<string, () => void> = {
    ArrowLeft: () => date.setDate(date.getDate() - 1),
    ArrowRight: () => date.setDate(date.getDate() + 1),
    ArrowUp: () => date.setDate(date.getDate() - 7),
    ArrowDown: () => date.setDate(date.getDate() + 7),
    Home: () => date.setDate(date.getDate() - weekday),
    End: () => date.setDate(date.getDate() + 6 - weekday),
  }
  if (event.key === 'PageUp' || event.key === 'PageDown') {
    event.preventDefault()
    moveMonth(event.key === 'PageUp' ? -1 : 1)
    void focusDay()
    return
  }
  const move = moves[event.key]
  if (!move) return
  event.preventDefault()
  move()
  focused.value = date
  void focusDay()
}

function onDocumentClick(event: MouseEvent) {
  if (root.value && !root.value.contains(event.target as Node)) close(false)
}
watch(open, (isOpen) => {
  if (isOpen) document.addEventListener('click', onDocumentClick)
  else document.removeEventListener('click', onDocumentClick)
})
onBeforeUnmount(() => document.removeEventListener('click', onDocumentClick))
</script>

<template>
  <div ref="root" class="relative flex flex-col gap-2" @keydown.esc.stop="open && close()">
    <span :id="`${id}-label`" class="text-sm font-medium">{{ label }}</span>
    <button
      ref="trigger"
      type="button"
      class="flex h-9 min-w-[10rem] items-center gap-2 rounded-control border bg-surface px-3 text-left transition-colors duration-(--duration-fast) hover:border-ink/40"
      :class="open ? 'border-primary' : 'border-control'"
      :aria-labelledby="`${id}-label ${id}-value`"
      aria-haspopup="dialog"
      :aria-expanded="open"
      @click="open ? close() : show()"
    >
      <AppIcon name="calendar" :size="16" class="text-muted" />
      <span :id="`${id}-value`" class="num text-trim" :class="display ? 'text-ink' : 'text-muted'">{{ display || placeholder }}</span>
    </button>

    <Transition name="rise">
      <div
        v-if="open"
        role="dialog"
        :aria-label="`Choose the ${label.toLowerCase()} date`"
        class="absolute top-full z-40 mt-2 w-[18rem] rounded-card border border-line bg-surface p-3 shadow-float"
        :class="align === 'end' ? 'right-0 sm:right-auto sm:left-0' : 'left-0'"
      >
        <div class="mb-2 flex items-center justify-between">
          <button type="button" class="grid size-8 place-items-center rounded-control text-muted hover:bg-hover hover:text-ink" aria-label="Previous month" @click="moveMonth(-1)">
            <AppIcon name="chevron-left" :size="18" />
          </button>
          <p class="font-medium" aria-live="polite">{{ monthLabel }}</p>
          <button type="button" class="grid size-8 place-items-center rounded-control text-muted hover:bg-hover hover:text-ink" aria-label="Next month" @click="moveMonth(1)">
            <AppIcon name="chevron-right" :size="18" />
          </button>
        </div>

        <div class="grid grid-cols-7 text-center text-xs text-muted" aria-hidden="true">
          <span v-for="weekday in WEEKDAYS" :key="weekday" class="py-1">{{ weekday }}</span>
        </div>
        <div ref="grid" class="grid grid-cols-7 gap-y-1" role="group" :aria-label="monthLabel" @keydown="onGridKeydown">
          <template v-for="(cell, index) in cells" :key="cell?.value ?? `blank-${index}`">
            <span v-if="!cell" />
            <button
              v-else
              type="button"
              :data-date="cell.value"
              :tabindex="cell.value === toValue(focused) ? 0 : -1"
              :disabled="cell.disabled"
              :aria-label="cell.label"
              :aria-pressed="cell.value === model"
              :aria-current="cell.value === today ? 'date' : undefined"
              class="num mx-auto grid size-9 place-items-center rounded-control text-sm transition-colors duration-(--duration-fast) disabled:cursor-not-allowed disabled:text-line"
              :class="[
                cell.value === model
                  ? 'bg-primary font-medium text-primary-ink'
                  : inRange(cell.value) || cell.value === rangeStart || cell.value === rangeEnd
                    ? 'bg-tint text-ink'
                    : 'text-ink enabled:hover:bg-hover',
                cell.value === today && cell.value !== model && 'font-semibold underline decoration-primary decoration-2 underline-offset-4',
              ]"
              @click="pick(cell)"
            >
              {{ cell.day }}
            </button>
          </template>
        </div>

        <div class="mt-2 flex justify-between border-t border-rule pt-2">
          <button
            type="button"
            class="rounded-control px-2 py-1 font-medium text-ink hover:bg-hover disabled:text-muted"
            :disabled="(min !== '' && today < min) || (max !== '' && today > max)"
            @click="model = today; close()"
          >
            Today
          </button>
          <button type="button" class="rounded-control px-2 py-1 text-muted hover:bg-hover hover:text-ink" @click="model = ''; close()">Clear</button>
        </div>
      </div>
    </Transition>
  </div>
</template>
