<script setup lang="ts">
/**
 * The signed-in shell, mounted once for every signed-in screen (see App.vue).
 * - Desktop (1024px and up): a top bar with the brand, the screens (icon and label on one centred row)
 *   and the account menu. Actions belong to the screens they change, not to the bar.
 * - Phone and tablet: a slim top bar, and a bottom tab bar like a banking app, with "New" as the round
 *   button in its centre and the screens on either side. An indicator slides to the active tab; the
 *   page leaves room for the bar, so it never covers content.
 */
import { computed } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import NewTransactionDialog from '@/components/record/NewTransactionDialog.vue'
import BrandMark from '@/components/BrandMark.vue'
import AppIcon, { type IconName } from '@/components/ui/AppIcon.vue'
import AccountMenu from '@/layouts/AccountMenu.vue'
import { useNewTransaction } from '@/stores/newTransaction'

const newTransaction = useNewTransaction()
const route = useRoute()

interface NavLink {
  name: string
  label: string
  icon: IconName
}

const links: NavLink[] = [
  { name: 'home', label: 'Home', icon: 'home' },
  { name: 'activity', label: 'Activity', icon: 'activity' },
  { name: 'recipients', label: 'Recipients', icon: 'recipients' },
  { name: 'account', label: 'Account', icon: 'account' },
]
const [home, activity, recipients, account] = links as [NavLink, NavLink, NavLink, NavLink]

/** Column of the active tab in the five-column bar (the centre column is the "New" button). */
const activeColumn = computed(() => {
  const tab = route.meta.tab
  if (tab === undefined) return null
  return tab < 2 ? tab : tab + 1
})
</script>

<template>
  <div class="min-h-dvh">
    <a
      href="#main"
      class="sr-only z-50 rounded-control bg-surface px-3 py-2 font-medium shadow-float focus:not-sr-only focus:fixed focus:top-2 focus:left-2"
    >
      Skip to content
    </a>
    <header class="sticky top-0 z-30 border-b border-line bg-ground/95 backdrop-blur-sm">
      <div class="mx-auto flex h-14 max-w-[1152px] items-center justify-between gap-6 px-5 sm:px-6 lg:h-16">
        <div class="flex items-center gap-8">
          <RouterLink :to="{ name: 'home' }" class="flex h-9 items-center rounded-control" aria-label="Ledger, home">
            <BrandMark />
          </RouterLink>
          <nav class="hidden items-center gap-1 lg:flex" aria-label="Main">
            <RouterLink
              v-for="link in links"
              :key="link.name"
              :to="{ name: link.name }"
              class="flex h-9 items-center gap-2 rounded-control px-3 font-medium text-muted transition-colors duration-(--duration-fast) hover:text-ink"
              exact-active-class="bg-ink/5 !text-ink"
            >
              <AppIcon :name="link.icon" :size="18" />
              <span class="text-trim">{{ link.label }}</span>
            </RouterLink>
          </nav>
        </div>
        <AccountMenu />
      </div>
    </header>

    <!-- The stage for screen transitions: a leaving screen is positioned over it, and anything that
         slides past the sides is clipped so the page never scrolls sideways. -->
    <main id="main" tabindex="-1" class="mx-auto outline-none max-w-[1152px] overflow-x-clip px-5 pt-6 pb-32 sm:px-6 lg:pt-8 lg:pb-16">
      <div class="relative">
        <slot />
      </div>
    </main>

    <nav
      class="fixed inset-x-0 bottom-0 z-30 border-t border-line bg-surface/95 pb-[env(safe-area-inset-bottom)] backdrop-blur-sm lg:hidden"
      aria-label="Main"
    >
      <div class="relative mx-auto grid h-16 max-w-xl grid-cols-5 items-stretch px-2">
        <span
          v-if="activeColumn !== null"
          class="pointer-events-none absolute top-0 left-2 flex h-0.5 w-[calc((100%-1rem)/5)] justify-center transition-transform duration-(--duration-slow) ease-(--ease-out)"
          :style="{ transform: `translateX(${activeColumn * 100}%)` }"
          aria-hidden="true"
        >
          <span class="h-full w-8 rounded-full bg-ink" />
        </span>
        <RouterLink
          v-for="link in [home, activity]"
          :key="link.name"
          :to="{ name: link.name }"
          class="tab"
          exact-active-class="tab-active"
        >
          <AppIcon :name="link.icon" :size="22" />
          <span>{{ link.label }}</span>
        </RouterLink>
        <div class="flex justify-center">
          <button type="button" class="tab -mt-5" aria-label="New transaction" @click="newTransaction.open()">
            <span
              class="grid size-14 place-items-center rounded-full bg-primary text-primary-ink shadow-float ring-4 ring-surface transition-transform duration-(--duration-fast) active:scale-95"
            >
              <AppIcon name="plus" :size="26" :stroke-width="2" />
            </span>
            <span class="text-ink">New</span>
          </button>
        </div>
        <RouterLink
          v-for="link in [recipients, account]"
          :key="link.name"
          :to="{ name: link.name }"
          class="tab"
          exact-active-class="tab-active"
        >
          <AppIcon :name="link.icon" :size="22" />
          <span>{{ link.label }}</span>
        </RouterLink>
      </div>
    </nav>

    <NewTransactionDialog />
  </div>
</template>

<style scoped>
@reference '@/styles/theme.css';

.tab {
  @apply flex flex-col items-center justify-center gap-1 text-xs leading-none font-medium text-muted transition-colors duration-(--duration-slow);
}
.tab-active {
  @apply text-ink;
}
</style>
