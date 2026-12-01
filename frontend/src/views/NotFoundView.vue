<script setup lang="ts">
import BrandMark from '@/components/BrandMark.vue'
</script>

<template>
  <div class="grid min-h-dvh place-items-center px-4">
    <div class="max-w-[400px]">
      <BrandMark class="mb-8" />
      <h1 class="text-2xl font-medium tracking-tight">Page not found</h1>
      <p class="mt-2 text-muted">The address may be mistyped, or the page has moved.</p>
      <RouterLink :to="{ name: 'transactions' }" class="mt-6 inline-flex h-9 items-center rounded-control bg-primary px-4 font-medium text-primary-ink transition-colors duration-(--duration-fast) hover:bg-primary-hover">
        Go to your transactions
      </RouterLink>
    </div>
  </div>
</template>
