<script setup lang="ts">
/**
 * The signed-in shell.
 * - Desktop (1024px and up): a top bar with the screens (icon and label on one centred row), the one
 *   primary action "New transaction" and the account menu.
 * - Phone and tablet: a slim top bar, and a bottom tab bar like a banking app, with "New" as the round
 *   button in its centre and the screens on either side. The page leaves room for it, so it never
 *   covers content.
 */
import { RouterLink } from 'vue-router'
import NewTransactionDialog from '@/components/record/NewTransactionDialog.vue'
import BrandMark from '@/components/BrandMark.vue'
import AppIcon, { type IconName } from '@/components/ui/AppIcon.vue'
import AccountMenu from '@/layouts/AccountMenu.vue'
import { useNewTransaction } from '@/stores/newTransaction'

const newTransaction = useNewTransaction()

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
</script>

<template>
  <div class="min-h-dvh">
    <header class="sticky top-0 z-30 border-b border-line bg-ground/95 backdrop-blur-sm">
      <div class="mx-auto flex h-14 max-w-[1152px] items-center justify-between gap-6 px-5 sm:px-6 lg:h-16">
        <div class="flex items-center gap-8">
          <RouterLink :to="{ name: 'home' }" class="rounded-control" aria-label="Ledger, home">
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
              <span>{{ link.label }}</span>
            </RouterLink>
          </nav>
        </div>
        <div class="flex items-center gap-3">
          <button
            type="button"
            class="hidden h-9 items-center gap-2 rounded-control bg-primary px-4 font-medium text-primary-ink transition-colors duration-(--duration-fast) hover:bg-primary-hover active:scale-[0.98] lg:flex"
            @click="newTransaction.open()"
          >
            <AppIcon name="plus" :size="18" />
            <span>New transaction</span>
          </button>
          <AccountMenu />
        </div>
      </div>
    </header>

    <main class="mx-auto max-w-[1152px] px-5 pt-6 pb-32 sm:px-6 lg:pt-8 lg:pb-16">
      <slot />
    </main>

    <nav
      class="fixed inset-x-0 bottom-0 z-30 border-t border-line bg-surface/95 pb-[env(safe-area-inset-bottom)] backdrop-blur-sm lg:hidden"
      aria-label="Main"
    >
      <div class="mx-auto grid h-16 max-w-xl grid-cols-5 items-stretch px-2">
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
  @apply flex flex-col items-center justify-center gap-1 text-[11px] leading-none font-medium text-muted transition-colors duration-(--duration-fast);
}
.tab-active {
  @apply text-ink;
}
</style>
