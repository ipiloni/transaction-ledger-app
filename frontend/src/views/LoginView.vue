<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'
import FormError from '@/components/FormError.vue'
import BaseButton from '@/components/ui/BaseButton.vue'
import BaseInput from '@/components/ui/BaseInput.vue'
import { useForm } from '@/composables/useForm'
import AuthLayout from '@/layouts/AuthLayout.vue'
import { safeRedirect } from '@/router'
import { useAuth } from '@/stores/auth'
import { EMAIL_MAX, email, required } from '@/validation/rules'

const auth = useAuth()
const route = useRoute()
const router = useRouter()

const form = useForm({ email: '', password: '' }, { email, password: required() })

async function onSubmit() {
  const ok = await form.submit(() => auth.login(form.values.email, form.values.password))
  if (ok) await router.replace(safeRedirect(route.query.redirect))
}
</script>

<template>
  <AuthLayout title="Sign in" subtitle="Record and review your transactions.">
    <form class="space-y-4" novalidate @submit.prevent="onSubmit">
      <BaseInput
        v-model="form.values.email"
        label="Email"
        type="email"
        :maxlength="EMAIL_MAX"
        autocomplete="username"
        :error="form.errors.email"
        @blur="form.validateField('email')"
      />
      <BaseInput
        v-model="form.values.password"
        label="Password"
        type="password"
        autocomplete="current-password"
        :error="form.errors.password"
        @blur="form.validateField('password')"
      />
      <FormError :message="form.formError.value" />
      <BaseButton type="submit" variant="primary" block :loading="form.submitting.value">Sign in</BaseButton>
    </form>
    <template #footer>
      New here?
      <RouterLink :to="{ name: 'register', query: route.query }" class="font-medium text-ink underline-offset-4 hover:underline">Create an account</RouterLink>
    </template>
  </AuthLayout>
</template>
