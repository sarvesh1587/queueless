import type { ReactNode } from 'react'

import { cn } from '@/lib/utils'

const tones = {
  plain: 'bg-accent-tint text-ink',
  strong: 'bg-accent text-white',
  signal: 'bg-signal text-accent',
  danger: 'bg-danger-tint text-danger',
}

export function Badge({ tone = 'plain', children }: { tone?: keyof typeof tones; children: ReactNode }) {
  return (
    <span className={cn('inline-flex rounded-lg px-2 py-0.5 text-sm font-semibold whitespace-nowrap', tones[tone])}>
      {children}
    </span>
  )
}
