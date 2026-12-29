import type { FieldValues, Path, UseFormSetError } from 'react-hook-form'

import { text } from '@/lib/i18n/en'

import { ApiError } from './client'

/** Puts the server's field messages next to their fields, and anything else at the top of the form. */
export function showErrors<T extends FieldValues>(error: unknown, setError: UseFormSetError<T>, fields: Path<T>[]) {
  const problem = error instanceof ApiError ? error : new ApiError(0, 'UNKNOWN', text.errors.unexpected)
  const known = problem.fieldErrors.filter(({ field }) => (fields as string[]).includes(field))
  known.forEach(({ field, message }) => setError(field as Path<T>, { message }))
  if (known.length === 0) setError('root', { message: problem.message })
}
