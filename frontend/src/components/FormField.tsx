import { useId, type ComponentProps } from 'react'

import { Input } from '@/components/ui/input'

interface FormFieldProps extends ComponentProps<'input'> {
  label: string
  hint?: string
  error?: string
}

/** An input tied to its label, hint and error, so a screen reader announces all three. */
export function FormField({ label, hint, error, ...input }: FormFieldProps) {
  const id = useId()
  const describedBy = [hint && `${id}-hint`, error && `${id}-error`].filter(Boolean).join(' ')
  return (
    <div className="space-y-1.5">
      <label htmlFor={id} className="block text-sm font-semibold">
        {label}
      </label>
      <Input id={id} aria-invalid={error ? true : undefined} aria-describedby={describedBy || undefined} {...input} />
      {hint && (
        <p id={`${id}-hint`} className="text-sm text-ink-soft">
          {hint}
        </p>
      )}
      {error && (
        <p id={`${id}-error`} className="text-sm font-medium text-danger">
          {error}
        </p>
      )}
    </div>
  )
}
