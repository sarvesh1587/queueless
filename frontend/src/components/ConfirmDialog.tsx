import { useId, useState } from 'react'

import { Button } from '@/components/ui/button'
import { Dialog } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { text } from '@/lib/i18n/en'

interface ConfirmDialogProps {
  title: string
  body?: string
  confirmLabel: string
  withReason?: boolean
  busy?: boolean
  onConfirm: (reason?: string) => void
  onClose: () => void
}

/** Asks before something that is hard to take back. Shown for as long as it is rendered. */
export function ConfirmDialog({ title, body, confirmLabel, withReason, busy, onConfirm, onClose }: ConfirmDialogProps) {
  const id = useId()
  const [reason, setReason] = useState('')
  return (
    <Dialog open onOpenChange={onClose} title={title} body={body}>
      <form
        className="space-y-5"
        onSubmit={(event) => {
          event.preventDefault()
          event.stopPropagation()
          onConfirm(reason.trim() || undefined)
        }}
      >
        {withReason && (
          <div className="space-y-1.5">
            <label htmlFor={id} className="block text-sm font-semibold">
              {text.common.reason}
            </label>
            <Input id={id} maxLength={200} value={reason} onChange={(event) => setReason(event.target.value)} />
          </div>
        )}
        <div className="flex flex-wrap gap-3">
          <Button type="submit" busy={busy}>
            {confirmLabel}
          </Button>
          <Button variant="outline" onClick={onClose}>
            {text.common.cancel}
          </Button>
        </div>
      </form>
    </Dialog>
  )
}
