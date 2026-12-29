import { NavLink, Outlet } from 'react-router'

import { Page } from '@/components/Page'
import { text } from '@/lib/i18n/en'
import { cn } from '@/lib/utils'

const tabs = [
  ['branches', text.setup.tabs.branches],
  ['departments', text.setup.tabs.departments],
  ['doctors', text.setup.tabs.doctors],
  ['queues', text.setup.tabs.queues],
] as const

export function SetupPage() {
  return (
    <Page title={text.setup.title}>
      <nav aria-label={text.setup.title} className="flex gap-1 overflow-x-auto border-b border-line">
        {tabs.map(([to, label]) => (
          <NavLink
            key={to}
            to={to}
            className={({ isActive }) =>
              cn(
                '-mb-px border-b-3 px-4 py-3 font-semibold whitespace-nowrap',
                isActive ? 'border-accent' : 'border-transparent text-ink-soft hover:text-ink',
              )
            }
          >
            {label}
          </NavLink>
        ))}
      </nav>
      <Outlet />
    </Page>
  )
}
