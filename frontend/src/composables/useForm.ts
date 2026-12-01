import { reactive, ref } from 'vue'
import { ApiError } from '@/api/client'

type Values = Record<string, string>
export type FieldRule<T extends Values> = (value: string, values: T) => string | null

/** Backend codes that belong to one field even though their message is not "field: message". */
const CODE_TO_FIELD: Record<string, string> = {
  EMAIL_ALREADY_REGISTERED: 'email',
  RECIPIENT_ALREADY_SAVED: 'iban',
}

/**
 * Form state with inline errors. Client rules run on blur and on submit; errors the backend returns
 * land on the same fields ("amount: must be greater than 0" → the amount field). Anything that is not
 * about one field becomes the form's own message (`formError`).
 */
export function useForm<T extends Values>(initial: T, rules: { [K in keyof T & string]?: FieldRule<T> }) {
  type Field = keyof T & string
  const values = reactive({ ...initial }) as T
  const errors = reactive<Record<string, string>>({})
  const formError = ref('')
  const submitting = ref(false)

  function validateField(field: Field): boolean {
    const message = rules[field]?.(values[field] ?? '', values) ?? null
    if (message) errors[field] = message
    else delete errors[field]
    return message === null
  }

  function validate(): boolean {
    return (Object.keys(rules) as Field[]).map(validateField).every(Boolean)
  }

  function applyServerError(error: ApiError) {
    let placed = false
    const byCode = CODE_TO_FIELD[error.code]
    if (byCode && byCode in values) {
      errors[byCode] = error.message
      placed = true
    }
    for (const [field, message] of Object.entries(error.fieldErrors)) {
      if (field in values) {
        errors[field] = message
        placed = true
      }
    }
    if (!placed) formError.value = error.message
  }

  /** Validates, then runs the action; a failed API call shows its errors inline instead of throwing. */
  async function submit(action: () => Promise<void>): Promise<boolean> {
    formError.value = ''
    if (!validate()) return false
    submitting.value = true
    try {
      await action()
      return true
    } catch (error) {
      if (!(error instanceof ApiError)) throw error
      applyServerError(error)
      return false
    } finally {
      submitting.value = false
    }
  }

  function reset() {
    Object.assign(values, initial)
    for (const key of Object.keys(errors)) delete errors[key]
    formError.value = ''
  }

  return { values, errors, formError, submitting, validateField, validate, submit, reset }
}
