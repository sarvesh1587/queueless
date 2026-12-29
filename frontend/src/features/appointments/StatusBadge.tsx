import { Badge } from '@/components/ui/badge'
import { text } from '@/lib/i18n/en'

import type { Appointment } from './model'

const tones = { OFFERED: 'signal', CHECKED_IN: 'strong', NO_SHOW: 'danger' } as const

export function StatusBadge({ status }: { status: Appointment['status'] }) {
  return <Badge tone={tones[status as keyof typeof tones] ?? 'plain'}>{text.appointments.statuses[status]}</Badge>
}
