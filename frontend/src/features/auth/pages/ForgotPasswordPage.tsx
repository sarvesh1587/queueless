import { zodResolver } from '@hookform/resolvers/zod'
import { useForm } from 'react-hook-form'
import { Link } from 'react-router'

import { FormError } from '@/components/FormError'
import { FormField } from '@/components/FormField'
import { Button } from '@/components/ui/button'
import { AuthHeading } from '@/layouts/AuthLayout'
import { showErrors } from '@/lib/api/formErrors'
import { text } from '@/lib/i18n/en'

import { useForgotPassword } from '../api'
import { forgotSchema } from '../schemas'

export function ForgotPasswordPage() {
  const forgot = useForgotPassword()
  const form = useForm({ resolver: zodResolver(forgotSchema), defaultValues: { email: '' } })
  const { errors, isSubmitting } = form.formState

  const submit = form.handleSubmit(async ({ email }) => {
    try {
      await forgot.mutateAsync(email)
    } catch (error) {
      showErrors(error, form.setError, ['email'])
    }
  })

  return (
    <>
      {forgot.isSuccess ? (
        <div role="status">
          <AuthHeading title={text.auth.forgotDoneTitle} body={text.auth.forgotDoneBody} />
        </div>
      ) : (
        <>
          <AuthHeading title={text.auth.forgotTitle} body={text.auth.forgotBody} />
          <form noValidate onSubmit={submit} className="space-y-5">
            <FormError message={errors.root?.message} />
            <FormField
              label={text.auth.email}
              type="email"
              autoComplete="username"
              error={errors.email?.message}
              {...form.register('email')}
            />
            <Button type="submit" busy={isSubmitting} className="w-full">
              {text.auth.forgotSubmit}
            </Button>
          </form>
        </>
      )}
      <Link to="/login" className="mt-6 inline-block text-sm font-semibold text-link underline underline-offset-4 hover:text-accent">
        {text.auth.backToSignIn}
      </Link>
    </>
  )
}
