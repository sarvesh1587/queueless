import { Button } from '@/components/ui/button'
import { text } from '@/lib/i18n/en'

interface PagerProps {
  page: number
  size: number
  total: number
  onPage: (page: number) => void
}

export function Pager({ page, size, total, onPage }: PagerProps) {
  const pages = Math.ceil(total / size)
  if (pages <= 1) return null
  return (
    <nav aria-label={text.common.pageOf(page + 1, pages)} className="flex items-center justify-between gap-4">
      <Button variant="outline" size="small" disabled={page === 0} onClick={() => onPage(page - 1)}>
        {text.common.previous}
      </Button>
      <p className="text-sm text-ink-soft">{text.common.pageOf(page + 1, pages)}</p>
      <Button variant="outline" size="small" disabled={page + 1 >= pages} onClick={() => onPage(page + 1)}>
        {text.common.next}
      </Button>
    </nav>
  )
}
