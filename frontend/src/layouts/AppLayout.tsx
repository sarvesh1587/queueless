import { ChevronDown, House, LogOut, UserRound } from 'lucide-react'
import { NavLink, Outlet, useNavigate } from 'react-router'
import { toast } from 'sonner'

import { Logo } from '@/components/Logo'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { useSignOut } from '@/features/auth/api'
import { useCurrentUser } from '@/features/auth/currentUser'
import { text } from '@/lib/i18n/en'
import { cn } from '@/lib/utils'

const links = [
  { to: '/', label: text.nav.home, icon: House },
  { to: '/account', label: text.nav.account, icon: UserRound },
]

export function AppLayout() {
  const me = useCurrentUser()
  const signOut = useSignOut()
  const navigate = useNavigate()

  return (
    <div className="min-h-dvh">
      <a
        href="#content"
        className="sr-only focus:not-sr-only focus:fixed focus:top-3 focus:left-3 focus:z-50 focus:rounded-lg focus:bg-surface focus:px-4 focus:py-2"
      >
        {text.common.skipToContent}
      </a>
      <header className="border-b border-line bg-surface">
        <div className="mx-auto flex h-16 max-w-6xl items-center gap-8 px-4 sm:px-6">
          <Logo />
          <nav aria-label={text.nav.label} className="hidden gap-1 sm:flex">
            <NavLinks />
          </nav>
          <DropdownMenu>
            <DropdownMenuTrigger
              aria-label={text.nav.accountMenu}
              className="ml-auto flex h-11 min-w-0 cursor-pointer items-center gap-2 rounded-lg px-3 text-sm font-medium hover:bg-accent-tint"
            >
              <span className="truncate">{me.fullName}</span>
              <ChevronDown className="size-4 shrink-0" aria-hidden />
            </DropdownMenuTrigger>
            <DropdownMenuContent>
              <p className="truncate px-3 py-2 text-sm text-ink-soft">{me.email}</p>
              <DropdownMenuSeparator />
              <DropdownMenuItem onSelect={() => void navigate('/account')}>
                <UserRound aria-hidden />
                {text.nav.account}
              </DropdownMenuItem>
              <DropdownMenuItem
                onSelect={() => signOut.mutate(undefined, { onError: (error) => toast.error(error.message) })}
              >
                <LogOut aria-hidden />
                {text.auth.signOut}
              </DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
        </div>
      </header>
      <main id="content" tabIndex={-1} className="mx-auto max-w-6xl px-4 py-8 pb-28 outline-none sm:px-6 sm:pb-8">
        <Outlet />
      </main>
      <nav
        aria-label={text.nav.label}
        className="fixed inset-x-0 bottom-0 flex justify-around border-t border-line bg-surface p-2 sm:hidden"
      >
        <NavLinks />
      </nav>
    </div>
  )
}

function NavLinks() {
  return links.map(({ to, label, icon: Icon }) => (
    <NavLink
      key={to}
      to={to}
      end
      className={({ isActive }) =>
        cn(
          'flex h-11 items-center gap-2 rounded-lg px-4 text-sm font-medium',
          isActive ? 'bg-accent-tint text-accent' : 'text-ink-soft hover:text-ink',
        )
      }
    >
      <Icon className="size-4" aria-hidden />
      {label}
    </NavLink>
  ))
}
