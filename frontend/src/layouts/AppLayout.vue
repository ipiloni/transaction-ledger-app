<script setup lang="ts">
/**
 * The signed-in shell: a 48px top bar on the page ground over a centred column (no sidebar: the
 * product has two destinations). The bar's content shares the column's edges. On phones the links
 * fold into a menu sheet.
 */
import { ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import BrandMark from '@/components/BrandMark.vue'
import { useAuth } from '@/stores/auth'
import { useToasts } from '@/stores/toasts'

const auth = useAuth()
const toasts = useToasts()
const router = useRouter()
const route = useRoute()
const menuOpen = ref(false)
const signingOut = ref(false)

const links = [
  { name: 'transactions', label: 'Transactions' },
  { name: 'account', label: 'Account' },
] as const

watch(() => route.fullPath, () => (menuOpen.value = false))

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
  <div class="min-h-dvh">
    <header class="sticky top-0 z-30 border-b border-line bg-ground/95">
      <div class="mx-auto flex h-12 max-w-[1152px] items-center justify-between gap-6 px-4 sm:px-6">
        <div class="flex items-center gap-8">
          <RouterLink :to="{ name: 'transactions' }" class="rounded-control" aria-label="Ledger, transactions">
            <BrandMark />
          </RouterLink>
          <nav class="hidden items-center gap-1 sm:flex" aria-label="Main">
            <RouterLink
              v-for="link in links"
              :key="link.name"
              :to="{ name: link.name }"
              class="rounded-control px-3 py-1.5 font-medium text-muted transition-colors duration-(--duration-fast) hover:text-ink"
              active-class="bg-tint/60 !text-ink"
            >
              {{ link.label }}
            </RouterLink>
          </nav>
        </div>
        <div class="hidden items-center gap-4 sm:flex">
          <span class="max-w-64 truncate text-muted" :title="auth.user?.email">{{ auth.user?.email }}</span>
          <button
            type="button"
            class="rounded-control px-3 py-1.5 font-medium transition-colors duration-(--duration-fast) hover:bg-hover disabled:opacity-60"
            :disabled="signingOut"
            @click="signOut"
          >
            Sign out
          </button>
        </div>
        <button
          type="button"
          class="-mr-2 rounded-control p-2 sm:hidden"
          :aria-expanded="menuOpen"
          aria-controls="mobile-menu"
          :aria-label="menuOpen ? 'Close menu' : 'Open menu'"
          @click="menuOpen = !menuOpen"
        >
          <svg viewBox="0 0 20 20" class="size-5" fill="none" stroke="currentColor" stroke-width="1.5" aria-hidden="true">
            <path v-if="!menuOpen" d="M3 6h14M3 10h14M3 14h14" stroke-linecap="round" />
            <path v-else d="M5 5l10 10M15 5L5 15" stroke-linecap="round" />
          </svg>
        </button>
      </div>
      <Transition name="rise">
        <nav v-if="menuOpen" id="mobile-menu" class="border-t border-line bg-surface px-4 pb-4 sm:hidden" aria-label="Main">
          <RouterLink
            v-for="link in links"
            :key="link.name"
            :to="{ name: link.name }"
            class="flex h-11 items-center border-b border-rule font-medium"
            active-class="text-primary"
          >
            {{ link.label }}
          </RouterLink>
          <p class="mt-3 truncate text-muted">{{ auth.user?.email }}</p>
          <button type="button" class="mt-2 flex h-11 items-center font-medium" :disabled="signingOut" @click="signOut">Sign out</button>
        </nav>
      </Transition>
    </header>
    <main class="mx-auto max-w-[1152px] px-4 pt-8 pb-16 sm:px-6">
      <slot />
    </main>
  </div>
</template>
