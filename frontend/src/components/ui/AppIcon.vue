<script setup lang="ts">
/**
 * The app's icon set: one stroke weight on a 24px grid, drawn as outlines in the current text colour.
 * Rendered as a block element so it never sits on the text baseline: next to a label inside a flex
 * row it is centred by the row, which is what keeps icons and text aligned in every bar and button.
 */
export type IconName =
  | 'home' | 'activity' | 'send' | 'received' | 'recipients' | 'account' | 'plus' | 'copy' | 'check'
  | 'close' | 'chevron-left' | 'chevron-right' | 'search' | 'sign-out' | 'trash' | 'bank' | 'eye' | 'eye-off' | 'calendar'
  | 'sort' | 'arrow-up' | 'arrow-down' | 'download'

const PATHS: Record<IconName, string> = {
  home: 'M4 10.5 12 4l8 6.5V19a1 1 0 0 1-1 1h-4.5v-5.5h-5V20H5a1 1 0 0 1-1-1z',
  activity: 'M5 7h14M5 12h14M5 17h9',
  send: 'M7 17 17 7M9 7h8v8',
  received: 'M17 7 7 17M15 17H7V9',
  recipients:
    'M15.5 19.5v-1.5a3.5 3.5 0 0 0-3.5-3.5H6.5A3.5 3.5 0 0 0 3 18v1.5M12.5 8a3.25 3.25 0 1 1-6.5 0 3.25 3.25 0 0 1 6.5 0zM21 19.5v-1.5a3.5 3.5 0 0 0-2.5-3.35M15.5 4.9a3.25 3.25 0 0 1 0 6.2',
  account: 'M19 20v-1.5a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4V20M15.5 8a3.5 3.5 0 1 1-7 0 3.5 3.5 0 0 1 7 0z',
  plus: 'M12 5v14M5 12h14',
  copy: 'M9 9h10v10H9zM15 9V5H5v10h4',
  check: 'm5 12.5 4.5 4.5L19 7.5',
  close: 'M6.5 6.5l11 11M17.5 6.5l-11 11',
  'chevron-left': 'm14.5 6-6 6 6 6',
  'chevron-right': 'm9.5 6 6 6-6 6',
  search: 'M11 18a7 7 0 1 1 0-14 7 7 0 0 1 0 14zM20 20l-4-4',
  'sign-out': 'M14 4h4a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1h-4M10 16.5 14.5 12 10 7.5M14.5 12H4',
  trash: 'M4.5 7h15M10 11v6M14 11v6M6.5 7l.8 12.1a1 1 0 0 0 1 .9h7.4a1 1 0 0 0 1-.9L17.5 7M9.5 7V4.5h5V7',
  bank: 'M4 10h16M6 10v7M10 10v7M14 10v7M18 10v7M4 20h16M12 4l8 4H4z',
  eye: 'M2.5 12s3.5-6.5 9.5-6.5 9.5 6.5 9.5 6.5-3.5 6.5-9.5 6.5S2.5 12 2.5 12zM15 12a3 3 0 1 1-6 0 3 3 0 0 1 6 0z',
  'eye-off':
    'M4 4l16 16M10.6 5.6c.5-.1.9-.1 1.4-.1 6 0 9.5 6.5 9.5 6.5a16.6 16.6 0 0 1-2.9 3.7M6.6 6.6C4.1 8.3 2.5 12 2.5 12s3.5 6.5 9.5 6.5c1.6 0 3-.4 4.3-1.1M9.9 9.9a3 3 0 0 0 4.2 4.2',
  calendar: 'M5 6h14a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1zM4 10h16M8 4v4M16 4v4',
  sort: 'm8 9 4-4 4 4M8 15l4 4 4-4',
  'arrow-up': 'M12 19V5M6 11l6-6 6 6',
  'arrow-down': 'M12 5v14M6 13l6 6 6-6',
  download: 'M12 4v11M7.5 10.5 12 15l4.5-4.5M5 19.5h14',
}

withDefaults(defineProps<{ name: IconName; size?: number; strokeWidth?: number }>(), { size: 20, strokeWidth: 1.75 })
</script>

<template>
  <svg
    :viewBox="'0 0 24 24'"
    :width="size"
    :height="size"
    class="block shrink-0"
    fill="none"
    stroke="currentColor"
    :stroke-width="strokeWidth"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"
  >
    <path :d="PATHS[name]" />
  </svg>
</template>
