<script setup lang="ts">
import ToastHost from '@/components/ui/ToastHost.vue'
</script>

<template>
  <RouterView v-slot="{ Component, route }">
    <Transition name="fade" mode="out-in">
      <component :is="Component" :key="route.name" />
    </Transition>
  </RouterView>
  <ToastHost />
</template>
