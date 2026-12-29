import { zodResolver } from '@hookform/resolvers/zod'
import { useForm } from 'react-hook-form'
import { Link } from 'react-router'

import { FormError } from '@/components/FormError'
import { FormField } from '@/components/FormField'
import { Button } from '@/components/ui/button'
import { AuthHeading } from '@/layouts/AuthLayout'
import { ApiError } from '@/lib/api/client'
import { showErrors } from '@/lib/api/formErrors'
import { text } from '@/lib/i18n/en'

import { useRegister } from '../api'
import { registerSchema } from '../schemas'

export function RegisterPage() {
  const register = useRegister()
  const form = useForm({
    resolver: zodResolver(registerSchema),
    defaultValues: { fullName: '', email: '', phone: '', password: '' },
  })
  const { errors, isSubmitting } = form.formState

  const submit = form.handleSubmit(async (values) => {
    try {
      await register.mutateAsync(values)
    } catch (error) {
      if (error instanceof ApiError && error.code === 'EMAIL_ALREADY_REGISTERED') {
        form.setError('email', { message: error.message }, { shouldFocus: true })
      } else {
        showErrors(error, form.setError, ['fullName', 'email', 'phone', 'password'])
      }
    }
  })

  return (
    <>
      <AuthHeading title={text.auth.registerTitle} body={text.auth.registerBody} />
      <form noValidate onSubmit={submit} className="space-y-5">
        <FormError message={errors.root?.message} />
        <FormField
          label={text.auth.fullName}
          autoComplete="name"
          error={errors.fullName?.message}
          {...form.register('fullName')}
        />
        <FormField
          label={text.auth.email}
          type="email"
          autoComplete="username"
          error={errors.email?.message}
          {...form.register('email')}
        />
        <FormField
          label={text.auth.phone}
          hint={text.auth.phoneHint}
          type="tel"
          autoComplete="tel"
          error={errors.phone?.message}
          {...form.register('phone')}
        />
        <FormField
          label={text.auth.password}
          hint={text.auth.passwordHint}
          type="password"
          autoComplete="new-password"
          error={errors.password?.message}
          {...form.register('password')}
        />
        <Button type="submit" busy={isSubmitting} className="w-full">
          {text.auth.register}
        </Button>
      </form>
      <p className="mt-6 text-sm text-ink-soft">
        {text.auth.haveAccount}{' '}
        <Link to="/login" className="font-semibold text-link underline underline-offset-4 hover:text-accent">
          {text.auth.signIn}
        </Link>
      </p>
    </>
  )
}
