<script setup lang="ts">
/** One counterparty as a full-width, tappable row: initials (or a bank for an unsaved IBAN), name and IBAN. */
import { computed } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import { groupIban } from '@/utils/format'

const props = defineProps<{ name: string; iban: string; tag?: string }>()
defineEmits<{ select: [] }>()

const initials = computed(() =>
  props.name
    .split(/\s+/)
    .filter((part) => /\p{L}/u.test(part))
    .map((part) => part[0])
    .slice(0, 2)
    .join('')
    .toUpperCase(),
)
</script>

<template>
  <button
    type="button"
    class="group flex w-full items-center gap-3 rounded-control px-2 py-2 text-left transition-colors duration-(--duration-fast) hover:bg-hover focus-visible:bg-hover"
    @click="$emit('select')"
  >
    <span class="grid size-9 shrink-0 place-items-center rounded-full bg-tint text-xs font-semibold text-ink">
      <template v-if="initials">{{ initials }}</template>
      <AppIcon v-else name="bank" :size="18" />
    </span>
    <span class="min-w-0 flex-1">
      <span class="flex items-center gap-2">
        <span class="truncate font-medium">{{ name || 'Not saved' }}</span>
        <span v-if="tag" class="shrink-0 rounded-chip bg-ink/5 px-1.5 py-0.5 text-[11px] leading-none text-muted">{{ tag }}</span>
      </span>
      <span class="block truncate font-mono text-xs text-muted">{{ groupIban(iban) }}</span>
    </span>
    <AppIcon name="chevron-right" :size="18" class="text-muted transition-transform duration-(--duration-fast) group-hover:translate-x-0.5" />
  </button>
</template>
