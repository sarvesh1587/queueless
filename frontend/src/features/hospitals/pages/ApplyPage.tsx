import { useState } from 'react'
import { Link } from 'react-router'
import * as z from 'zod'

import { Form, TextField } from '@/components/form'
import { AuthHeading } from '@/layouts/AuthLayout'
import { api } from '@/lib/api/client'
import { fields } from '@/lib/fields'
import { text } from '@/lib/i18n/en'

const schema = z.object({
  hospitalName: fields.name(2, 160),
  contactName: fields.name(),
  email: fields.email,
  phone: fields.phone,
})

/** A hospital asks to use QueueLess. The platform admin decides. */
export function ApplyPage() {
  const [sent, setSent] = useState(false)
  return (
    <>
      {sent ? (
        <div role="status">
          <AuthHeading title={text.apply.doneTitle} body={text.apply.doneBody} />
        </div>
      ) : (
        <>
          <AuthHeading title={text.apply.title} body={text.apply.body} />
          <Form
            schema={schema}
            defaults={{ hospitalName: '', contactName: '', email: '', phone: '' }}
            submitLabel={text.apply.submit}
            onSave={(values) => api.post('/organizations/applications', values)}
            onDone={() => setSent(true)}
          >
            <TextField name="hospitalName" label={text.apply.hospitalName} autoComplete="organization" />
            <TextField name="contactName" label={text.apply.contactName} autoComplete="name" />
            <TextField name="email" label={text.auth.email} type="email" autoComplete="email" />
            <TextField name="phone" label={text.auth.phone} hint={text.auth.phoneHint} type="tel" autoComplete="tel" />
          </Form>
        </>
      )}
      <Link
        to="/login"
        className="mt-6 inline-block text-sm font-semibold text-link underline underline-offset-4 hover:text-accent"
      >
        {text.auth.backToSignIn}
      </Link>
    </>
  )
}
