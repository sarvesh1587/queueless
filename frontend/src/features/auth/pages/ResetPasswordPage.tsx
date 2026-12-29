import { zodResolver } from '@hookform/resolvers/zod'
import { useEffect, useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useNavigate } from 'react-router'
import { toast } from 'sonner'

import { FormError } from '@/components/FormError'
import { FormField } from '@/components/FormField'
import { Button } from '@/components/ui/button'
import { AuthHeading } from '@/layouts/AuthLayout'
import { showErrors } from '@/lib/api/formErrors'
import { text } from '@/lib/i18n/en'

import { useResetPassword } from '../api'
import { resetSchema } from '../schemas'

export function ResetPasswordPage() {
  const navigate = useNavigate()
  const reset = useResetPassword()
  const [token] = useState(() => new URLSearchParams(window.location.hash.slice(1)).get('token'))
  const form = useForm({ resolver: zodResolver(resetSchema), defaultValues: { password: '' } })
  const { errors, isSubmitting } = form.formState

  useEffect(() => {
    // Keep the secret out of the address bar, screenshots and the browser history.
    window.history.replaceState(window.history.state, '', window.location.pathname)
  }, [])

  const submit = form.handleSubmit(async ({ password }) => {
    if (!token) return
    try {
      await reset.mutateAsync({ token, password })
      toast.success(text.auth.resetDone)
      await navigate('/login', { replace: true })
    } catch (error) {
      showErrors(error, form.setError, ['password'])
    }
  })

  return (
    <>
      {token ? (
        <>
          <AuthHeading title={text.auth.resetTitle} body={text.auth.resetBody} />
          <form noValidate onSubmit={submit} className="space-y-5">
            <FormError message={errors.root?.message} />
            <FormField
              label={text.auth.newPassword}
              hint={text.auth.passwordHint}
              type="password"
              autoComplete="new-password"
              error={errors.password?.message}
              {...form.register('password')}
            />
            <Button type="submit" busy={isSubmitting} className="w-full">
              {text.auth.resetSubmit}
            </Button>
          </form>
        </>
      ) : (
        <AuthHeading title={text.auth.resetMissingTitle} body={text.auth.resetMissingBody} />
      )}
      <Link to="/forgot-password" className="mt-6 inline-block text-sm font-semibold text-link underline underline-offset-4 hover:text-accent">
        {text.auth.requestNewLink}
      </Link>
    </>
  )
}
