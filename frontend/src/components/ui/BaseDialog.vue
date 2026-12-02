<script setup lang="ts">
/**
 * Modal dialog: centred on wide screens, a bottom sheet on phones (`tall` makes the sheet take most of
 * the screen, for multi-step flows that should not jump in height). Traps focus while open, closes on
 * Escape or a click on the backdrop, locks page scroll and returns focus to whatever opened it.
 */
import { nextTick, onBeforeUnmount, ref, useId, watch } from 'vue'

const props = defineProps<{ title: string; description?: string; tall?: boolean }>()
const open = defineModel<boolean>('open', { required: true })

const panel = ref<HTMLElement | null>(null)
const titleId = useId()
const descriptionId = useId()
let opener: HTMLElement | null = null

const FOCUSABLE = 'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'

function focusables(): HTMLElement[] {
  return panel.value ? Array.from(panel.value.querySelectorAll<HTMLElement>(FOCUSABLE)) : []
}

/** The field marked autofocus, else the first control of the content (not the header's close button). */
function initialFocus(): HTMLElement | undefined {
  const items = focusables()
  return items.find((item) => item.hasAttribute('autofocus')) ?? items.find((item) => !item.dataset.dialogClose) ?? items[0]
}

function onKeydown(event: KeyboardEvent) {
  if (event.key === 'Escape') {
    event.stopPropagation()
    open.value = false
    return
  }
  if (event.key !== 'Tab') return
  const items = focusables()
  const first = items[0]
  const last = items[items.length - 1]
  if (!first || !last) return
  if (event.shiftKey && document.activeElement === first) {
    event.preventDefault()
    last.focus()
  } else if (!event.shiftKey && document.activeElement === last) {
    event.preventDefault()
    first.focus()
  }
}

watch(
  open,
  async (isOpen) => {
    if (isOpen) {
      opener = document.activeElement as HTMLElement | null
      document.body.style.overflow = 'hidden'
      await nextTick()
      initialFocus()?.focus()
    } else {
      document.body.style.overflow = ''
      opener?.focus()
    }
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  document.body.style.overflow = ''
})

defineExpose({ props })
</script>

<template>
  <Teleport to="body">
    <Transition name="fade">
      <div v-if="open" class="fixed inset-0 z-40 bg-ink/40" aria-hidden="true" @click="open = false" />
    </Transition>
    <Transition name="rise">
      <div
        v-if="open"
        class="pointer-events-none fixed inset-0 z-50 flex items-end justify-center sm:items-center sm:p-6"
        @keydown="onKeydown"
      >
        <section
          ref="panel"
          role="dialog"
          aria-modal="true"
          :aria-labelledby="titleId"
          :aria-describedby="description ? descriptionId : undefined"
          class="pointer-events-auto flex max-h-[92dvh] w-full flex-col overflow-y-auto overflow-x-hidden overscroll-contain rounded-t-card bg-surface p-6 pb-[max(1.5rem,env(safe-area-inset-bottom))] shadow-float sm:max-w-lg sm:rounded-card"
          :class="tall && 'min-h-[80dvh] sm:min-h-0'"
        >
          <header class="mb-6 flex items-start justify-between gap-4">
            <div>
              <h2 :id="titleId" class="text-base font-medium">{{ title }}</h2>
              <p v-if="description" :id="descriptionId" class="mt-1 text-muted">{{ description }}</p>
            </div>
            <button
              type="button"
              class="-m-2 rounded-control p-2 text-muted transition-colors duration-(--duration-fast) hover:bg-hover hover:text-ink"
              aria-label="Close"
              data-dialog-close="true"
              @click="open = false"
            >
              <svg viewBox="0 0 16 16" class="size-4" fill="none" stroke="currentColor" stroke-width="1.5" aria-hidden="true">
                <path d="M3.5 3.5l9 9m0-9l-9 9" stroke-linecap="round" />
              </svg>
            </button>
          </header>
          <div class="flex flex-1 flex-col">
            <slot />
          </div>
        </section>
      </div>
    </Transition>
  </Teleport>
</template>
