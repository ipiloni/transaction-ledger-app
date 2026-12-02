<script setup lang="ts">
/**
 * Signed-in screens share one shell (top bar, bottom bar, the new-transaction dialog) that stays
 * mounted while only the content changes, so the bars never blink between screens. On phones and
 * tablets the content slides like a tab view: to the left when moving to a tab on the right, and back.
 * When the session cannot even be checked (service down at page load), a retry screen replaces it all.
 */
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import ToastHost from '@/components/ui/ToastHost.vue'
import AppLayout from '@/layouts/AppLayout.vue'
import { useAuth } from '@/stores/auth'
import UnavailableView from '@/views/UnavailableView.vue'

const route = useRoute()
const auth = useAuth()
const inShell = computed(() => route.meta.tab !== undefined)
const transition = ref('fade')

/** The same breakpoint below which the bottom tab bar is shown. */
const tabBarShown = () => typeof window.matchMedia === 'function' && window.matchMedia('(max-width: 1023px)').matches

watch(
  () => route.meta.tab,
  (to, from) => {
    const sliding = to !== undefined && from !== undefined && to !== from && tabBarShown()
    transition.value = sliding ? (to > from ? 'slide-left' : 'slide-right') : 'fade'
  },
)
</script>

<template>
  <UnavailableView v-if="auth.unavailable" />
  <AppLayout v-else-if="inShell">
    <RouterView v-slot="{ Component, route: current }">
      <Transition :name="transition" :mode="transition === 'fade' ? 'out-in' : undefined">
        <component :is="Component" :key="current.name" />
      </Transition>
    </RouterView>
  </AppLayout>
  <RouterView v-else v-slot="{ Component, route: current }">
    <Transition name="fade" mode="out-in">
      <component :is="Component" :key="current.name" />
    </Transition>
  </RouterView>
  <ToastHost />
</template>
