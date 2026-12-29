import { zodResolver } from '@hookform/resolvers/zod'
import { useId, useState, type ComponentProps, type ReactNode } from 'react'
import {
  FormProvider,
  useForm,
  useFormContext,
  type DefaultValues,
  type FieldValues,
  type Resolver,
} from 'react-hook-form'
import { toast } from 'sonner'
import type * as z from 'zod'

import { FormError } from '@/components/FormError'
import { FormField } from '@/components/FormField'
import { Button } from '@/components/ui/button'
import { Dialog } from '@/components/ui/dialog'
import { Select, type Option } from '@/components/ui/select'
import { showErrors } from '@/lib/api/formErrors'
import { useRefresh } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'

interface FormProps<S extends z.ZodObject> {
  schema: S
  defaults: z.input<S>
  submitLabel: string
  onSave: (values: z.output<S>) => Promise<unknown>
  /** Kinds of data the server changed. */
  refresh?: readonly string[]
  done?: string
  onDone?: () => void
  children: ReactNode
}

/** A form checked by a schema. Fields find it by themselves, and the server's messages appear next to them. */
export function Form<S extends z.ZodObject>({
  schema,
  defaults,
  submitLabel,
  onSave,
  refresh = [],
  done,
  onDone,
  children,
}: FormProps<S>) {
  const refreshAll = useRefresh()
  const form = useForm<FieldValues, unknown, z.output<S>>({
    resolver: zodResolver(schema) as unknown as Resolver<FieldValues, unknown, z.output<S>>,
    defaultValues: defaults as DefaultValues<FieldValues>,
  })
  const { errors, isSubmitting } = form.formState
  const submit = form.handleSubmit(async (values) => {
    try {
      await onSave(values)
    } catch (error) {
      showErrors(error, form.setError, Object.keys(schema.shape))
      return
    }
    await refreshAll(refresh)
    if (done) toast.success(done)
    onDone?.()
  })
  return (
    <FormProvider {...form}>
      <form
        noValidate
        className="space-y-5"
        onSubmit={(event) => {
          // A form in a dialog is still inside the page's form for React.
          event.stopPropagation()
          void submit(event)
        }}
      >
        <FormError message={errors.root?.message} />
        {children}
        <Button type="submit" busy={isSubmitting}>
          {submitLabel}
        </Button>
      </form>
    </FormProvider>
  )
}

interface FormDialogProps<S extends z.ZodObject> extends Omit<FormProps<S>, 'onDone' | 'submitLabel'> {
  title: string
  body?: string
  submitLabel?: string
  wide?: boolean
  trigger: (open: () => void) => ReactNode
}

export function FormDialog<S extends z.ZodObject>({
  title,
  body,
  wide,
  trigger,
  submitLabel = text.common.save,
  children,
  ...form
}: FormDialogProps<S>) {
  const [open, setOpen] = useState(false)
  return (
    <>
      {trigger(() => setOpen(true))}
      <Dialog open={open} onOpenChange={setOpen} title={title} body={body} wide={wide}>
        <Form {...form} submitLabel={submitLabel} onDone={() => setOpen(false)}>
          {children}
        </Form>
      </Dialog>
    </>
  )
}

function useField(name: string) {
  const { register, getFieldState, formState } = useFormContext()
  return { input: register(name), error: getFieldState(name, formState).error?.message }
}

type InputProps = Omit<ComponentProps<'input'>, 'name'>

export function TextField({ name, label, hint, ...props }: InputProps & { name: string; label: string; hint?: string }) {
  const { input, error } = useField(name)
  return <FormField label={label} hint={hint} error={error} {...props} {...input} />
}

interface SelectFieldProps {
  name: string
  label: string
  options: readonly Option[]
  placeholder?: string
  hint?: string
}

export function SelectField({ name, label, options, placeholder, hint }: SelectFieldProps) {
  const id = useId()
  const { input, error } = useField(name)
  return (
    <Labelled id={id} label={label} hint={hint} error={error}>
      <Select
        // Options that arrive later would otherwise leave the browser showing the wrong one.
        key={options.length}
        id={id}
        options={options}
        placeholder={placeholder}
        aria-invalid={error ? true : undefined}
        aria-describedby={hint || error ? `${id}-note` : undefined}
        {...input}
      />
    </Labelled>
  )
}

export function AreaField({ name, label, hint }: { name: string; label: string; hint?: string }) {
  const id = useId()
  const { input, error } = useField(name)
  return (
    <Labelled id={id} label={label} hint={hint} error={error}>
      <textarea
        id={id}
        rows={3}
        aria-invalid={error ? true : undefined}
        aria-describedby={hint || error ? `${id}-note` : undefined}
        className="block w-full rounded-lg border border-field-line bg-surface px-3.5 py-2.5 text-base aria-invalid:border-danger"
        {...input}
      />
    </Labelled>
  )
}

export function CheckField({ name, label, hint }: { name: string; label: string; hint?: string }) {
  const id = useId()
  const { input } = useField(name)
  return (
    <div className="flex gap-3">
      <input
        id={id}
        type="checkbox"
        aria-describedby={hint ? `${id}-note` : undefined}
        className="mt-0.5 size-5 shrink-0 cursor-pointer accent-accent"
        {...input}
      />
      <div>
        <label htmlFor={id} className="cursor-pointer font-semibold">
          {label}
        </label>
        {hint && (
          <p id={`${id}-note`} className="text-sm text-ink-soft">
            {hint}
          </p>
        )}
      </div>
    </div>
  )
}

interface LabelledProps {
  id: string
  label: string
  hint?: string
  error?: string
  children: ReactNode
}

/** A label above any control, with one note below it. */
export function Labelled({ id, label, hint, error, children }: LabelledProps) {
  return (
    <div className="space-y-1.5">
      <label htmlFor={id} className="block text-sm font-semibold">
        {label}
      </label>
      {children}
      {(error ?? hint) && (
        <p id={`${id}-note`} className={error ? 'text-sm font-medium text-danger' : 'text-sm text-ink-soft'}>
          {error ?? hint}
        </p>
      )}
    </div>
  )
}
