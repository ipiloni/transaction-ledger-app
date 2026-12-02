<script setup lang="ts">
/** The avatar in the top bar: who is signed in, a link to the account and signing out. */
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '@/components/ui/AppIcon.vue'
import { useAuth } from '@/stores/auth'
import { useToasts } from '@/stores/toasts'

const auth = useAuth()
const toasts = useToasts()
const router = useRouter()
const route = useRoute()
const open = ref(false)
const root = ref<HTMLElement | null>(null)
const signingOut = ref(false)

const initials = computed(() =>
  (auth.user?.fullName ?? '')
    .split(/\s+/)
    .filter(Boolean)
    .map((part) => part[0])
    .slice(0, 2)
    .join('')
    .toUpperCase(),
)

function onDocumentClick(event: MouseEvent) {
  if (root.value && !root.value.contains(event.target as Node)) open.value = false
}

watch(open, (isOpen) => {
  if (isOpen) document.addEventListener('click', onDocumentClick)
  else document.removeEventListener('click', onDocumentClick)
})
watch(() => route.fullPath, () => (open.value = false))
onBeforeUnmount(() => document.removeEventListener('click', onDocumentClick))

async function signOut() {
  signingOut.value = true
  try {
    await auth.logout()
    toasts.info('You have signed out.')
  } finally {
    signingOut.value = false
    await router.push({ name: 'login' })
  }
}
</script>

<template>
  <div ref="root" class="relative" @keydown.esc="open = false">
    <button
      type="button"
      class="flex h-9 items-center gap-1.5 rounded-full pr-1.5 pl-0.5 transition-colors duration-(--duration-fast) hover:bg-hover"
      :aria-expanded="open"
      aria-haspopup="menu"
      aria-label="Account menu"
      @click="open = !open"
    >
      <span class="grid size-8 place-items-center rounded-full bg-tint text-xs font-semibold text-ink">{{ initials }}</span>
      <AppIcon name="chevron-right" :size="16" class="rotate-90 text-muted" />
    </button>
    <Transition name="rise">
      <div
        v-if="open"
        role="menu"
        class="absolute top-11 right-0 z-40 w-64 rounded-card border border-line bg-surface p-1.5 shadow-float"
      >
        <div class="px-2.5 py-2">
          <p class="truncate font-medium">{{ auth.user?.fullName }}</p>
          <p class="truncate text-muted">{{ auth.user?.email }}</p>
        </div>
        <div class="my-1 h-px bg-rule" />
        <RouterLink
          :to="{ name: 'account' }"
          role="menuitem"
          class="flex h-9 items-center gap-2.5 rounded-control px-2.5 hover:bg-hover"
        >
          <AppIcon name="account" :size="18" class="text-muted" />
          <span class="text-trim">Account and security</span>
        </RouterLink>
        <button
          type="button"
          role="menuitem"
          class="flex h-9 w-full items-center gap-2.5 rounded-control px-2.5 hover:bg-hover disabled:opacity-60"
          :disabled="signingOut"
          @click="signOut"
        >
          <AppIcon name="sign-out" :size="18" class="text-muted" />
          <span class="text-trim">Sign out</span>
        </button>
      </div>
    </Transition>
  </div>
</template>
