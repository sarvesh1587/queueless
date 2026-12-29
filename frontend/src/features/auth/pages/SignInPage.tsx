import { zodResolver } from '@hookform/resolvers/zod'
import { useForm } from 'react-hook-form'
import { Link } from 'react-router'

import { FormError } from '@/components/FormError'
import { FormField } from '@/components/FormField'
import { Button } from '@/components/ui/button'
import { AuthHeading } from '@/layouts/AuthLayout'
import { showErrors } from '@/lib/api/formErrors'
import { text } from '@/lib/i18n/en'

import { useSignIn } from '../api'
import { signInSchema } from '../schemas'

export function SignInPage() {
  const signIn = useSignIn()
  const form = useForm({ resolver: zodResolver(signInSchema), defaultValues: { email: '', password: '' } })
  const { errors, isSubmitting } = form.formState

  // On success the guest guard sees the signed-in user and moves on to the page they wanted.
  const submit = form.handleSubmit(async (values) => {
    try {
      await signIn.mutateAsync(values)
    } catch (error) {
      showErrors(error, form.setError, ['email', 'password'])
    }
  })

  return (
    <>
      <AuthHeading title={text.auth.signInTitle} body={text.auth.signInBody} />
      <form noValidate onSubmit={submit} className="space-y-5">
        <FormError message={errors.root?.message} />
        <FormField
          label={text.auth.email}
          type="email"
          autoComplete="username"
          error={errors.email?.message}
          {...form.register('email')}
        />
        <FormField
          label={text.auth.password}
          type="password"
          autoComplete="current-password"
          error={errors.password?.message}
          {...form.register('password')}
        />
        <Button type="submit" busy={isSubmitting} className="w-full">
          {text.auth.signIn}
        </Button>
      </form>
      <div className="mt-6 flex flex-wrap justify-between gap-x-6 gap-y-2 text-sm">
        <Link to="/forgot-password" className="font-semibold text-link underline underline-offset-4 hover:text-accent">
          {text.auth.forgotLink}
        </Link>
        <span className="text-ink-soft">
          {text.auth.noAccount}{' '}
          <Link to="/register" className="font-semibold text-link underline underline-offset-4 hover:text-accent">
            {text.auth.registerLink}
          </Link>
        </span>
        <Link
          to="/register-hospital"
          className="font-semibold text-link underline underline-offset-4 hover:text-accent"
        >
          {text.apply.link}
        </Link>
      </div>
    </>
  )
}
