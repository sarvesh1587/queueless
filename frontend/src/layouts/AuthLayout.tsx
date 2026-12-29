import { Outlet } from 'react-router'

import { Logo } from '@/components/Logo'
import { TokenTicket } from '@/components/TokenTicket'
import { text } from '@/lib/i18n/en'

export function AuthLayout() {
  return (
    <div className="grid min-h-dvh grid-rows-[auto_1fr] bg-surface lg:grid-cols-[minmax(0,1.35fr)_minmax(0,1fr)] lg:grid-rows-1">
      <aside className="relative h-44 overflow-hidden bg-accent text-white lg:sticky lg:top-0 lg:h-dvh">
        <TokenTicket className="absolute inset-y-0 -right-4 h-full w-1/2 lg:right-0 lg:w-full" />
        <p className="absolute bottom-6 left-6 text-lg leading-tight font-semibold lg:bottom-11 lg:left-14 lg:text-4xl">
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
