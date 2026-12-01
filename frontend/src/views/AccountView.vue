<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import FormError from '@/components/FormError.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import PasswordChecklist from '@/components/PasswordChecklist.vue'
import BaseButton from '@/components/ui/BaseButton.vue'
import BaseInput from '@/components/ui/BaseInput.vue'
import { usersApi } from '@/api/endpoints'
import { useForm } from '@/composables/useForm'
import AppLayout from '@/layouts/AppLayout.vue'
import { useAuth } from '@/stores/auth'
import { useToasts } from '@/stores/toasts'
import { formatDate } from '@/utils/format'
import { newPassword, normalizePassword, required } from '@/validation/rules'

const auth = useAuth()
const toasts = useToasts()
const router = useRouter()
const signingOut = ref(false)

/** On phones the account menu is the bottom bar's Account tab, so signing out lives on this screen. */
async function signOut() {
  signingOut.value = true
  try {
    await auth.logout()
    toasts.info('You have signed out.')
  } finally {
    signingOut.value = false
    await router.push({ name: 'login' })
  }
}

const form = useForm(
  { currentPassword: '', newPassword: '', confirmation: '' },
  {
    currentPassword: required(),
    newPassword: (value) => newPassword(auth.user?.email)(value),
    confirmation: (value, values) =>
      value === '' ? 'is required' : normalizePassword(value) !== normalizePassword(values.newPassword) ? 'does not match the new password' : null,
  },
)

async function onSubmit() {
  const ok = await form.submit(() => usersApi.changePassword(form.values.currentPassword, form.values.newPassword))
  if (ok) {
    form.reset()
    toasts.success('Your password has been changed.')
  }
}
</script>

<template>
  <AppLayout>
    <h1 class="text-2xl font-medium tracking-tight">Account</h1>
    <p class="mt-1 text-muted">Signed in as {{ auth.user?.email }}</p>


    <section class="mt-8 grid gap-6 border-t border-line pt-8 md:grid-cols-[minmax(0,5fr)_minmax(0,7fr)]" aria-labelledby="profile-title">
      <div>
        <h2 id="profile-title" class="text-base font-medium">Profile</h2>
        <p class="mt-1 text-muted">Your name and the email you sign in with.</p>
      </div>
      <dl class="grid grid-cols-[auto_1fr] gap-x-6 gap-y-3 rounded-card border border-line bg-surface p-5">
        <dt class="text-muted">Name</dt>
        <dd class="truncate font-medium">{{ auth.user?.fullName }}</dd>
        <dt class="text-muted">Email</dt>
        <dd class="truncate font-medium">{{ auth.user?.email }}</dd>
        <dt class="text-muted">Member since</dt>
        <dd class="num">{{ auth.user ? formatDate(auth.user.createdAt) : '—' }}</dd>
      </dl>
    </section>

    <section class="mt-8 grid gap-6 border-t border-line pt-8 md:grid-cols-[minmax(0,5fr)_minmax(0,7fr)]" aria-labelledby="password-title">
      <div>
        <h2 id="password-title" class="text-base font-medium">Password</h2>
        <p class="mt-1 text-muted">Use a long passphrase you do not use anywhere else. Other devices stay signed in until their session ends.</p>
      </div>
      <form class="space-y-4 rounded-card border border-line bg-surface p-5" novalidate @submit.prevent="onSubmit">
        <BaseInput
          v-model="form.values.currentPassword"
          label="Current password"
          type="password"
          autocomplete="current-password"
          :error="form.errors.currentPassword"
          @blur="form.validateField('currentPassword')"
        />
        <BaseInput
          v-model="form.values.newPassword"
          label="New password"
          type="password"
          autocomplete="new-password"
          :error="form.errors.newPassword"
          @blur="form.validateField('newPassword')"
        />
        <PasswordChecklist :password="form.values.newPassword" :email="auth.user?.email" />
        <BaseInput
          v-model="form.values.confirmation"
          label="Confirm new password"
          type="password"
          autocomplete="new-password"
          :error="form.errors.confirmation"
          @blur="form.validateField('confirmation')"
        />
        <FormError :message="form.formError.value" />
        <div class="flex justify-end">
          <BaseButton type="submit" variant="primary" :loading="form.submitting.value">Change password</BaseButton>
        </div>
      </form>
    </section>

    <section class="mt-8 flex flex-wrap items-center justify-between gap-4 border-t border-line pt-8 lg:hidden" aria-label="Session">
      <p class="text-muted">Signed in on this device.</p>
      <BaseButton :loading="signingOut" @click="signOut">
        <AppIcon name="sign-out" :size="18" />
        Sign out
      </BaseButton>
    </section>
  </AppLayout>
</template>
