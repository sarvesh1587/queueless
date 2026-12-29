import * as z from 'zod'

import { CheckField, Form, TextField } from '@/components/form'
import { Loaded, Page } from '@/components/Page'
import { Card } from '@/components/ui/card'
import { api } from '@/lib/api/client'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { fields } from '@/lib/fields'
import { text } from '@/lib/i18n/en'

const { platform } = text

const schema = z.object({
  applicationsOpen: fields.flag,
  bookingHorizonDays: fields.whole(1, 365),
  reminderLeadHours: fields.whole(1, 168),
  offerMinutes: fields.whole(5, 720),
})

export function SettingsPage() {
  const query = useGet<Schemas['PlatformSettingsBody']>('/platform/settings')
  return (
    <Page title={platform.settingsTitle}>
      <Loaded query={query}>
        {(settings) => (
          <Card className="max-w-xl">
            <Form
              key={settings.version}
              schema={schema}
              defaults={{
                applicationsOpen: settings.applicationsOpen,
                bookingHorizonDays: String(settings.bookingHorizonDays),
                reminderLeadHours: String(settings.reminderLeadHours),
                offerMinutes: String(settings.offerMinutes),
              }}
              submitLabel={text.common.save}
              onSave={(values) => api.put('/platform/settings', { ...values, version: settings.version })}
              refresh={['platform']}
              done={platform.saved}
            >
              <CheckField name="applicationsOpen" label={platform.applicationsOpen} />
              <TextField name="bookingHorizonDays" label={platform.horizon} inputMode="numeric" />
              <TextField name="reminderLeadHours" label={platform.reminder} inputMode="numeric" />
              <TextField name="offerMinutes" label={platform.offer} inputMode="numeric" />
            </Form>
          </Card>
        )}
      </Loaded>
    </Page>
  )
}
