import { Outlet } from 'react-router'

import { Logo } from '@/components/Logo'
import { text } from '@/lib/i18n/en'

export function AuthLayout() {
  return (
    <div className="grid min-h-dvh lg:grid-cols-[minmax(0,1fr)_minmax(0,1.1fr)]">
      <main className="flex flex-col px-6 py-8 sm:px-10">
        <Logo />
        <div className="mx-auto w-full max-w-sm py-12 lg:my-auto">
          <Outlet />
        </div>
      </main>
      <aside className="hidden flex-col justify-end bg-accent p-14 text-white lg:flex">
        <p className="max-w-md text-4xl leading-tight font-semibold text-balance">{text.brand.tagline}</p>
      </aside>
    </div>
  )
}

export function AuthHeading({ title, body }: { title: string; body: string }) {
  return (
    <div className="mb-8 space-y-2">
      <h1 className="text-3xl font-semibold tracking-tight text-balance">{title}</h1>
      <p className="text-ink-soft">{body}</p>
    </div>
  )
}
