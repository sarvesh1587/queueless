import { Outlet } from 'react-router'

import { Logo } from '@/components/Logo'
import { TokenTicket } from '@/components/TokenTicket'
import { text } from '@/lib/i18n/en'

export function AuthLayout() {
  return (
    <div className="grid min-h-dvh grid-rows-[auto_1fr] bg-surface lg:grid-cols-[minmax(0,1.35fr)_minmax(0,1fr)] lg:grid-rows-1">
      <aside className="relative flex h-44 flex-row-reverse items-center justify-between gap-4 overflow-hidden bg-accent px-6 text-white lg:sticky lg:top-0 lg:h-dvh lg:flex-col lg:items-stretch lg:gap-6 lg:p-11">
        <div className="absolute -top-1/4 left-1/2 aspect-square w-[110%] rounded-full bg-[#451b4c] lg:left-1/4" />
        <div className="absolute top-0 left-3/4 aspect-square w-3/4 rounded-full bg-[#572460] lg:left-1/2" />
        <TokenTicket className="relative h-36 min-h-0 min-w-0 lg:h-auto lg:flex-1" />
        <p className="relative shrink-0 text-lg leading-tight font-semibold lg:text-4xl">
          {text.brand.tagline.map((line) => (
            <span key={line} className="block">
              {line}
            </span>
          ))}
        </p>
      </aside>
      <main className="flex flex-col px-6 py-8 sm:px-10 lg:px-12">
        <Logo />
        <div className="mx-auto w-full max-w-sm py-10 lg:my-auto">
          <Outlet />
        </div>
      </main>
    </div>
  )
}

export function AuthHeading({ title, body }: { title: string; body: string }) {
  return (
    <div className="mb-8 space-y-3">
      <h1 className="font-wide text-3xl leading-tight font-bold text-balance sm:text-4xl">{title}</h1>
      <p className="text-ink-soft">{body}</p>
    </div>
  )
}
