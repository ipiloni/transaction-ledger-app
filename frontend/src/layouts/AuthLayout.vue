<script setup lang="ts">
/** Sign in and create account: the product's name, one short promise, and the form on a white card. */
import BrandMark from '@/components/BrandMark.vue'

defineProps<{ title: string; subtitle: string }>()
</script>

<template>
  <div class="grid min-h-dvh place-items-center px-4 py-10">
    <div class="w-full max-w-[400px]">
      <BrandMark class="mb-8" />
      <h1 class="text-2xl font-medium tracking-tight">{{ title }}</h1>
      <p class="mt-2 text-muted">{{ subtitle }}</p>
      <div class="mt-8 rounded-card border border-line bg-surface p-6">
        <slot />
      </div>
      <p class="mt-6 text-center text-muted">
        <slot name="footer" />
      </p>
    </div>
  </div>
</template>
