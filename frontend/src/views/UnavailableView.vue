<script setup lang="ts">
/**
 * Shown when the app could not even check the session (the API or its database is down at page load).
 * Nothing about the user is known yet, so instead of a blank page or a guess, it says what happened
 * and offers a retry; once the service answers, the screen that was asked for opens without a reload.
 */
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import BrandMark from '@/components/BrandMark.vue'
import BaseButton from '@/components/ui/BaseButton.vue'
import { useAuth } from '@/stores/auth'

const auth = useAuth()
const router = useRouter()
const retrying = ref(false)
const attempts = ref(0)

async function retry() {
  retrying.value = true
  try {
    if (!(await auth.retry())) {
      attempts.value++
      return
    }
    // The guard let this address through without knowing the session; apply its rules now.
    const current = router.currentRoute.value
    if (current.meta.requiresAuth && !auth.isAuthenticated) {
      await router.replace({ name: 'login', query: { redirect: current.fullPath } })
    } else if (current.meta.guestOnly && auth.isAuthenticated) {
      await router.replace({ name: 'home' })
    }
  } finally {
    retrying.value = false
  }
}
</script>

<template>
  <div class="grid min-h-dvh place-items-center px-4">
    <div class="max-w-[400px]" role="alert">
      <BrandMark class="mb-8" />
      <h1 class="text-2xl font-medium tracking-tight">Ledger is unavailable right now</h1>
      <p class="mt-2 text-muted">
        We could not reach the service, so your transactions cannot be shown yet. Nothing was changed. Please try again in a
        moment.
      </p>
      <p class="mt-4 rounded-control bg-negative-bg px-3 py-2 text-sm text-negative-ink">{{ auth.unavailable }}</p>
      <div class="mt-6 flex items-center gap-3">
        <BaseButton variant="primary" :loading="retrying" @click="retry">Try again</BaseButton>
        <span v-if="attempts > 0" class="text-sm text-muted" aria-live="polite">Still unavailable. Try again shortly.</span>
      </div>
    </div>
  </div>
</template>
