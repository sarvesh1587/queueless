import { useEffect, useState } from 'react'
import { Link } from 'react-router'

import { FormError } from '@/components/FormError'
import { Button } from '@/components/ui/button'
import { AuthHeading } from '@/layouts/AuthLayout'
import { text } from '@/lib/i18n/en'

import { useConfirmEmail } from '../api'

const { confirmEmail } = text

/** Waits for a click, because mail scanners open links too and would use this one up. */
export function ConfirmEmailPage() {
  const confirm = useConfirmEmail()
  const [token] = useState(() => new URLSearchParams(window.location.hash.slice(1)).get('token'))

  useEffect(() => {
    // Keep the secret out of the address bar, screenshots and the browser history.
    window.history.replaceState(window.history.state, '', window.location.pathname)
  }, [])

  if (!token) return <AuthHeading title={text.auth.resetMissingTitle} body={confirmEmail.missingBody} />
  if (confirm.isSuccess) {
    return (
      <>
        <AuthHeading title={confirmEmail.doneTitle} body={confirmEmail.doneBody} />
        <Button asChild className="w-full">
          <Link to="/">{confirmEmail.continue}</Link>
        </Button>
      </>
    )
  }
  return (
    <>
      <AuthHeading title={confirmEmail.title} body={confirmEmail.body} />
      <div className="space-y-5">
        <FormError message={confirm.error?.message} />
        <Button className="w-full" busy={confirm.isPending} onClick={() => confirm.mutate(token)}>
          {confirmEmail.submit}
        </Button>
      </div>
    </>
  )
}
