import { Loaded, Page } from '@/components/Page'
import { Card } from '@/components/ui/card'
import { useBranch } from '@/features/auth/session'
import { useGet, type Schemas } from '@/lib/api/hooks'
import { text } from '@/lib/i18n/en'

import { TimeOff } from '../TimeOff'

/** For the signed-in doctor. */
export function TimeOffPage() {
  const { branch } = useBranch()
  const day = useGet<Schemas['DoctorDayResponse']>('/doctors/me/summary')
  return (
    <Page title={text.timeOff.title} body={text.timeOff.body}>
      <Loaded query={day}>
        {({ doctorId }) =>
          branch && (
            <Card className="max-w-2xl">
              <TimeOff doctorId={doctorId} timeZone={branch.timezone} />
            </Card>
          )
        }
      </Loaded>
    </Page>
  )
}
