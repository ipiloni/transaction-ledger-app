<script setup lang="ts">
/**
 * Step 2: what moved. Whether the user paid or received it, the amount as a large figure, and the
 * currency (the decimals each one allows come from the backend's list).
 *
 * The figure is drawn by hand (thousands separators, the decimals small and raised, a caret) over a
 * real, transparent <input>: the keyboard, the phone's numeric keypad, paste and screen readers all
 * work on that input, while every keystroke is turned into the amount by utils/amountEntry.
 * "." or "," moves to the decimals; a key that hits a limit is explained instead of ignored.
 */
import { computed, nextTick, ref, useId, watch } from 'vue'
import type { Direction } from '@/api/types'
import BaseButton from '@/components/ui/BaseButton.vue'
import SegmentedControl from '@/components/ui/SegmentedControl.vue'
import { useCurrencies } from '@/composables/useCurrencies'
import {
  EMPTY_ENTRY,
  MAX_WHOLE_DIGITS,
  amountOf,
  backspace,
  entryFromAmount,
  fitDecimals,
  groupWhole,
  typeText,
  type AmountEntry,
  type Limit,
} from '@/utils/amountEntry'
import { amount as amountRule } from '@/validation/rules'

export interface AmountChoice {
  direction: Direction
  amount: string
  currency: string
}

const props = defineProps<{ initial: AmountChoice; error?: string }>()
const emit = defineEmits<{ submit: [choice: AmountChoice] }>()

const DIRECTIONS: { value: Direction; label: string }[] = [
  { value: 'DEBIT', label: 'I paid' },
  { value: 'CREDIT', label: 'I received' },
]

const { currencies, minorUnits } = useCurrencies()
const direction = ref<Direction>(props.initial.direction)
const currency = ref(props.initial.currency)
const entry = ref<AmountEntry>(entryFromAmount(props.initial.amount))
const limit = ref<Limit>(null)
const nudge = ref(0)
const focused = ref(false)
const localError = ref('')
const input = ref<HTMLInputElement | null>(null)
const decimalsBox = ref<HTMLElement | null>(null)
const id = useId()

/** Until the currency list arrives, assume two decimals (the most common). */
const decimals = computed(() => minorUnits(currency.value) ?? 2)
const codes = computed(() => (currencies.value.length ? currencies.value.map((item) => item.code) : ['EUR']))
const wholeText = computed(() => groupWhole(entry.value.whole))
const empty = computed(() => amountOf(entry.value) === '')
/** What the input holds, for screen readers and the browser: "1,250.5". */
const inputValue = computed(() => (empty.value && !entry.value.inFraction ? '' : wholeText.value + (entry.value.inFraction || entry.value.fraction ? `.${entry.value.fraction}` : '')))
const sizeClass = computed(() => {
  const length = wholeText.value.length
  if (length > 17) return 'text-2xl'
  if (length > 13) return 'text-3xl'
  if (length > 9) return 'text-4xl'
  return 'text-5xl'
})

const notice = computed(() => {
  if (limit.value === 'whole') return `Maximum amount reached: up to ${MAX_WHOLE_DIGITS} digits before the decimal point`
  if (limit.value === 'fraction') return `${currency.value} allows ${decimals.value} decimal ${decimals.value === 1 ? 'place' : 'places'}`
  if (limit.value === 'no-fraction') return `${currency.value} has no decimals`
  return ''
})
const shownError = computed(() => localError.value || props.error || '')
const hint = computed(() => (decimals.value === 0 ? `${currency.value} has no decimals` : `Type "." or "," for the decimals`))

function update(next: AmountEntry, hit: Limit) {
  entry.value = next
  limit.value = hit
  if (hit) nudge.value++ // restarts the shake animation
  localError.value = ''
  void keepCaretAtEnd()
}

async function keepCaretAtEnd() {
  await nextTick()
  const element = input.value
  if (element && document.activeElement === element) element.setSelectionRange(element.value.length, element.value.length)
}

/** A paste such as "1,250.50" or "1.250,50": the last separator is the decimal one, the others group. */
function cleanPaste(text: string): string {
  const compact = text.replace(/[^\d.,]/g, '')
  const last = Math.max(compact.lastIndexOf('.'), compact.lastIndexOf(','))
  if (last === -1) return compact
  const decimalsPart = compact.slice(last + 1)
  // "1,250" or "1.250" with exactly three digits after a single separator reads as thousands.
  const single = compact.indexOf('.') === compact.lastIndexOf('.') && compact.indexOf(',') === compact.lastIndexOf(',')
  if (single && (compact.includes('.') !== compact.includes(',')) && decimalsPart.length === 3 && decimals.value !== 3) {
    return compact.replace(/[.,]/g, '')
  }
  return compact.slice(0, last).replace(/[.,]/g, '') + '.' + decimalsPart
}

function onBeforeInput(event: InputEvent) {
  event.preventDefault()
  const element = event.target as HTMLInputElement
  const replacing = element.value.length > 0 && element.selectionStart === 0 && element.selectionEnd === element.value.length
  if (event.inputType.startsWith('delete')) {
    update(replacing ? { ...EMPTY_ENTRY } : event.inputType === 'deleteContentBackward' ? backspace(entry.value) : entry.value, null)
    return
  }
  const pasted = event.inputType === 'insertFromPaste' || event.inputType === 'insertFromDrop'
  const raw = event.data ?? event.dataTransfer?.getData('text/plain') ?? ''
  const result = typeText(replacing || pasted ? { ...EMPTY_ENTRY } : entry.value, pasted ? cleanPaste(raw) : raw, decimals.value)
  update(result.entry, result.limit)
}

/** Fallback for keyboards whose input cannot be intercepted: read back what the field now holds. */
function onInput() {
  const element = input.value
  if (!element || element.value === inputValue.value) return
  const typed = element.value.replace(/,(?=\d{3}(\D|$))/g, '')
  const result = typeText({ ...EMPTY_ENTRY }, typed, decimals.value)
  element.value = inputValue.value
  update(result.entry, result.limit)
}

/** A click on the small decimals edits them; a click on the big figure goes back to the whole part. */
function onClick(event: MouseEvent) {
  const box = decimalsBox.value?.getBoundingClientRect()
  const onDecimals = Boolean(box && decimals.value > 0 && event.clientX >= box.left - 4)
  if (onDecimals !== entry.value.inFraction) entry.value = { ...entry.value, inFraction: onDecimals }
  void keepCaretAtEnd()
}

watch(currency, () => {
  const fitted = fitDecimals(entry.value, decimals.value)
  update(fitted, fitted.fraction !== entry.value.fraction ? 'fraction' : null)
})
// The list of currencies may arrive after the step opened with a currency that has fewer decimals.
watch(decimals, (units) => (entry.value = fitDecimals(entry.value, units)))

function onSubmit() {
  const value = amountOf(entry.value)
  const message = amountRule(decimals.value)(value)
  localError.value = message ? `Amount ${message}` : ''
  if (!message) emit('submit', { direction: direction.value, amount: value, currency: currency.value })
}
</script>

<template>
  <form class="flex flex-1 flex-col gap-6" novalidate @submit.prevent="onSubmit">
    <div class="flex justify-center">
      <SegmentedControl v-model="direction" label="Type of movement" :options="DIRECTIONS" />
    </div>

    <div class="flex flex-col items-center gap-3">
      <label :for="id" class="text-muted">Amount</label>
      <div
        class="flex max-w-full items-center justify-center gap-2 border-b-2 px-2 pb-1 transition-colors duration-(--duration-fast)"
        :class="shownError ? 'border-negative' : focused ? 'border-primary' : 'border-line'"
      >
        <div class="relative min-w-0">
          <!-- What the eye sees. The input on top holds the same value for keyboards and screen readers.
               Re-keyed on every limit hit so the shake replays; the input itself is never re-created. -->
          <div
            :key="nudge"
            class="num flex items-start font-medium tracking-tight whitespace-nowrap"
            :class="[sizeClass, nudge > 0 && 'animate-nudge']"
            aria-hidden="true"
          >
            <span :class="entry.whole ? 'text-ink' : 'text-control'">{{ wholeText }}</span>
            <span v-if="focused && !entry.inFraction" class="caret ml-0.5 self-center" />
            <span
              v-if="decimals > 0"
              ref="decimalsBox"
              class="mt-[0.16em] ml-0.5 flex items-center rounded-[4px] px-0.5 text-[0.5em] leading-none transition-colors duration-(--duration-fast)"
              :class="entry.inFraction && focused ? 'bg-tint' : ''"
            >
              <span :class="entry.inFraction || entry.fraction ? 'text-ink' : 'text-control'">.</span>
              <span class="text-ink">{{ entry.fraction }}</span>
              <span v-if="focused && entry.inFraction" class="caret" />
              <span class="text-control">{{ '0'.repeat(Math.max(decimals - entry.fraction.length, 0)) }}</span>
            </span>
          </div>
          <input
            :id="id"
            ref="input"
            :value="inputValue"
            autofocus
            inputmode="decimal"
            autocomplete="off"
            spellcheck="false"
            :aria-invalid="Boolean(shownError) || undefined"
            :aria-describedby="`${id}-help`"
            class="absolute inset-0 h-full w-full cursor-text opacity-0"
            @beforeinput="onBeforeInput"
            @input="onInput"
            @click="onClick"
            @focus="focused = true; keepCaretAtEnd()"
            @blur="focused = false"
          />
        </div>
        <select
          v-model="currency"
          aria-label="Currency"
          class="shrink-0 rounded-control bg-transparent py-1 text-2xl font-medium text-muted hover:text-ink focus-visible:outline-2 focus-visible:outline-primary"
        >
          <option v-for="code in codes" :key="code" :value="code">{{ code }}</option>
        </select>
      </div>
      <p :id="`${id}-help`" class="min-h-4 text-center text-sm" aria-live="polite">
        <span v-if="shownError" class="text-negative" role="alert">{{ shownError }}</span>
        <span v-else-if="notice" class="font-medium text-ink">{{ notice }}</span>
        <span v-else class="text-muted">{{ hint }}</span>
      </p>
    </div>
    <BaseButton type="submit" variant="primary" class="mt-auto" block>Continue</BaseButton>
  </form>
</template>
