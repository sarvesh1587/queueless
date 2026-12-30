import { MailWarning } from 'lucide-react'

import { Button } from '@/components/ui/button'
import { api } from '@/lib/api/client'
import { useAction } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'

import { useCurrentUser } from './currentUser'

const { confirmEmail } = text

/** Above every page until the address is confirmed. */
export function ConfirmEmailNotice() {
  const me = useCurrentUser()
  const send = useAction(() => api.post('/me/email-confirmation'), { done: confirmEmail.sent })
  if (me.emailVerified) return null
  return (
    <div className="mb-6 flex flex-wrap items-center gap-x-4 gap-y-3 rounded-2xl bg-accent-tint px-5 py-4">
      <MailWarning className="size-5 shrink-0" aria-hidden />
      <p className="min-w-0 flex-1 basis-64">{confirmEmail.notice(me.email)}</p>
      <Button variant="outline" size="small" busy={send.isPending} onClick={() => send.mutate()}>
        {confirmEmail.sendAgain}
      </Button>
    </div>
  )
}
