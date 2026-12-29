import type { ReactNode } from 'react'

/** A full-page message: not found, load failure or crash. */
export function StatusPage({ title, body, action }: { title: string; body: string; action: ReactNode }) {
  return (
    <main className="grid min-h-dvh place-items-center p-6">
      <div className="max-w-md space-y-4 text-center">
        <h1 className="font-wide text-3xl font-bold text-balance">{title}</h1>
        <p className="text-ink-soft">{body}</p>
        {action}
      </div>
    </main>
  )
}
