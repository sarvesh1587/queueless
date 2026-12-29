import { Plus } from 'lucide-react'

import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { text } from '@/lib/i18n/en'

export function AddButton({ label, onClick }: { label: string; onClick: () => void }) {
  return (
    <Button size="small" onClick={onClick}>
      <Plus aria-hidden />
      {label}
    </Button>
  )
}

/** A small button in a table row. Its name says which row it belongs to. */
export function RowButton({ label, row, onClick }: { label: string; row: string; onClick: () => void }) {
  return (
    <Button variant="outline" size="small" aria-label={`${label}: ${row}`} onClick={onClick}>
      {label}
    </Button>
  )
}

export function InUse({ active }: { active: boolean }) {
  return <Badge>{active ? text.common.active : text.common.inactive}</Badge>
}
