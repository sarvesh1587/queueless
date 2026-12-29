import { text } from '@/lib/i18n/en'

export function Logo() {
  return (
    <span className="inline-flex items-center gap-2.5 text-lg font-bold tracking-tight">
      <img src="/icon.svg" alt="" className="size-9" />
      {text.brand.name}
    </span>
  )
}
