import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { toast } from 'sonner'
import * as z from 'zod'

import { FormError } from '@/components/FormError'
import { FormField } from '@/components/FormField'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { meKey, type Me } from '@/features/auth/api'
import { useCurrentUser } from '@/features/auth/currentUser'
import { profileFields } from '@/features/auth/schemas'
import { api, ApiError } from '@/lib/api/client'
import { TwoFactorCard } from '../TwoFactorCard'
import { showErrors } from '@/lib/api/formErrors'
import { text } from '@/lib/i18n/en'

const profileSchema = z.object(profileFields)

export function AccountPage() {
  const me = useCurrentUser()
  const queryClient = useQueryClient()
  const save = useMutation({
    mutationFn: (values: z.infer<typeof profileSchema>) => api.patch<Me>('/me', { ...values, version: me.version }),
    onSuccess: (updated) => queryClient.setQueryData(meKey, updated),
  })
  const form = useForm({
    resolver: zodResolver(profileSchema),
    values: { fullName: me.fullName, phone: me.phone ?? '' },
    // After a conflict the latest values load into the form, and the message explaining why must stay.
    resetOptions: { keepErrors: true },
  })
  const { errors, isSubmitting, isDirty } = form.formState

  const submit = form.handleSubmit(async (values) => {
    try {
      await save.mutateAsync(values)
      toast.success(text.account.saved)
    } catch (error) {
      if (error instanceof ApiError && error.code === 'STALE_VERSION') {
        await queryClient.invalidateQueries({ queryKey: meKey })
        form.setError('root', { message: text.account.stale })
      } else {
        showErrors(error, form.setError, ['fullName', 'phone'])
      }
    }
  })

  return (
    <div className="max-w-xl space-y-6">
      <div className="space-y-1">
        <h1 className="font-wide text-3xl font-bold">{text.account.title}</h1>
        <p className="text-ink-soft">{text.account.body}</p>
      </div>
      <Card>
        <form noValidate onSubmit={submit} className="space-y-5">
          <FormError message={errors.root?.message} />
          <FormField label={text.auth.email} hint={text.account.emailHint} value={me.email} readOnly />
          <FormField
            label={text.auth.fullName}
            autoComplete="name"
            error={errors.fullName?.message}
            {...form.register('fullName')}
          />
          <FormField
            label={text.auth.phone}
            hint={text.auth.phoneHint}
            type="tel"
            autoComplete="tel"
            error={errors.phone?.message}
            {...form.register('phone')}
          />
          <Button type="submit" busy={isSubmitting} disabled={!isDirty}>
            {text.common.save}
          </Button>
        </form>
      </Card>
      <TwoFactorCard />
    </div>
  )
}
