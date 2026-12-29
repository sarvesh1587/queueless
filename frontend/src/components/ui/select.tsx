import { ChevronDown } from 'lucide-react'
import type { ComponentProps } from 'react'

import { cn } from '@/lib/utils'

export interface Option {
  value: string
  label: string
}

interface SelectProps extends ComponentProps<'select'> {
  options: readonly Option[]
  /** Shown as the empty choice. */
  placeholder?: string
}

/** The browser's own list, which works with every keyboard, screen reader and phone. */
export function Select({ options, placeholder, className, ...props }: SelectProps) {
  return (
    <span className="relative block">
      <select
        className={cn(
          'h-12 w-full cursor-pointer appearance-none truncate rounded-lg border border-field-line bg-surface pr-10 pl-3.5 text-base',
          'aria-invalid:border-danger disabled:cursor-not-allowed disabled:bg-canvas disabled:text-ink-soft',
          className,
        )}
        {...props}
      >
        {placeholder !== undefined && <option value="">{placeholder}</option>}
        {options.map((option) => (
          <option key={option.value} value={option.value}>
            {option.label}
          </option>
        ))}
      </select>
      <ChevronDown className="pointer-events-none absolute top-1/2 right-3.5 size-4 -translate-y-1/2" aria-hidden />
    </span>
  )
}
