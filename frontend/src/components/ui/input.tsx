import type { ComponentProps } from 'react'

import { cn } from '@/lib/utils'

export function Input({ className, ...props }: ComponentProps<'input'>) {
  return (
    <input
      className={cn(
        'h-12 w-full rounded-lg border border-field-line bg-surface px-3.5 text-base transition-colors',
        'aria-invalid:border-danger read-only:bg-canvas read-only:text-ink-soft',
        className,
      )}
      {...props}
    />
  )
}
