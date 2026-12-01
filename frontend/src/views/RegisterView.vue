<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'
import FormError from '@/components/FormError.vue'
import PasswordChecklist from '@/components/PasswordChecklist.vue'
import BaseButton from '@/components/ui/BaseButton.vue'
import BaseInput from '@/components/ui/BaseInput.vue'
import { useForm } from '@/composables/useForm'
import AuthLayout from '@/layouts/AuthLayout.vue'
import { safeRedirect } from '@/router'
import { useAuth } from '@/stores/auth'
import { useToasts } from '@/stores/toasts'
import { EMAIL_MAX, NAME_MAX, email, fullName, newPassword, normalizeText } from '@/validation/rules'

const auth = useAuth()
const toasts = useToasts()
const route = useRoute()
const router = useRouter()

const form = useForm(
  { fullName: '', email: '', password: '' },
  { fullName, email, password: (value, values) => newPassword(values.email)(value) },
)

async function onSubmit() {
  const ok = await form.submit(() => auth.register(normalizeText(form.values.fullName), form.values.email, form.values.password))
  if (ok) {
    toasts.success('Your account is ready.')
    await router.replace(safeRedirect(route.query.redirect))
  }
}
</script>

<template>
  <AuthLayout title="Create your account" subtitle="One account, one private ledger.">
    <form class="space-y-4" novalidate @submit.prevent="onSubmit">
      <BaseInput
        v-model="form.values.fullName"
        label="Full name"
        autocomplete="name"
        :maxlength="NAME_MAX"
        :error="form.errors.fullName"
        @blur="form.validateField('fullName')"
      />
      <BaseInput
        v-model="form.values.email"
        label="Email"
        type="email"
        :maxlength="EMAIL_MAX"
        autocomplete="email"
        :error="form.errors.email"
        @blur="form.validateField('email')"
      />
      <BaseInput
        v-model="form.values.password"
        label="Password"
        type="password"
        autocomplete="new-password"
        :error="form.errors.password"
        @blur="form.validateField('password')"
      />
      <PasswordChecklist :password="form.values.password" :email="form.values.email" />
      <FormError :message="form.formError.value" />
      <BaseButton type="submit" variant="primary" block :loading="form.submitting.value">Create account</BaseButton>
    </form>
    <template #footer>
      Already have an account?
      <RouterLink :to="{ name: 'login', query: route.query }" class="font-medium text-ink underline-offset-4 hover:underline">Sign in</RouterLink>
    </template>
  </AuthLayout>
</template>
