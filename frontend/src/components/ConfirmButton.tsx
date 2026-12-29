import { useState, type ReactNode } from 'react'

import { ConfirmDialog } from '@/components/ConfirmDialog'
import { Button } from '@/components/ui/button'
import { useAction } from '@/lib/api/hooks'

interface ConfirmButtonProps {
  label: string
  /** For screen readers, when several buttons say the same. */
  name?: string
  icon?: ReactNode
  title: string
  body?: string
  withReason?: boolean
  run: (reason?: string) => Promise<unknown>
  refresh: readonly string[]
  done?: string
}

export function ConfirmButton({ label, name, icon, title, body, withReason, run, refresh, done }: ConfirmButtonProps) {
  const [asking, setAsking] = useState(false)
  const action = useAction(run, { refresh, done })
  return (
    <>
      <Button variant="outline" size="small" aria-label={name} onClick={() => setAsking(true)}>
        {icon}
        {label}
      </Button>
      {asking && (
        <ConfirmDialog
          title={title}
          body={body}
          confirmLabel={label}
          withReason={withReason}
          busy={action.isPending}
          onConfirm={(reason) => action.mutate(reason, { onSettled: () => setAsking(false) })}
          onClose={() => setAsking(false)}
        />
      )}
    </>
  )
}
