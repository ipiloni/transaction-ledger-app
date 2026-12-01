<script setup lang="ts">
/** A form-level message (not tied to one field), shown above the submit button. */
defineProps<{ message: string }>()
</script>

<template>
  <Transition name="fade">
    <p v-if="message" class="rounded-control bg-negative-bg px-3 py-2 text-negative-ink" role="alert">{{ message }}</p>
  </Transition>
</template>
