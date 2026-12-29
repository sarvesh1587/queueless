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
    <div className="min-h-dvh lg:grid lg:grid-cols-[6rem_minmax(0,1fr)]">
      <a
        href="#content"
        className="sr-only focus:not-sr-only focus:fixed focus:top-3 focus:left-3 focus:z-50 focus:rounded-lg focus:bg-surface focus:px-4 focus:py-2"
      >
        {text.common.skipToContent}
      </a>
      <aside className="on-dark sticky top-0 hidden h-dvh flex-col items-center gap-7 bg-accent px-2.5 py-5 lg:flex">
        <img src="/icon.svg" alt={text.brand.name} className="size-10" />
        <nav aria-label={text.nav.label} className="flex w-full flex-col gap-1.5">
          <NavLinks />
        </nav>
      </aside>
      <div>
        <header className="bg-accent text-white lg:bg-transparent lg:text-ink">
          <div className="mx-auto flex h-16 max-w-6xl items-center gap-8 px-4 sm:px-6 lg:h-20 lg:px-8">
            <span className="lg:hidden">
              <Logo />
            </span>
            <DropdownMenu>
              <DropdownMenuTrigger
                aria-label={text.nav.accountMenu}
                className="ml-auto flex h-11 min-w-0 max-lg:outline-signal cursor-pointer items-center gap-2 rounded-lg px-3 text-sm font-semibold hover:bg-accent-hover lg:hover:bg-accent-soft"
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
        <main
          id="content"
          tabIndex={-1}
          className="mx-auto max-w-6xl px-4 py-8 pb-28 outline-none sm:px-6 lg:px-8 lg:pt-2 lg:pb-10"
        >
          <Outlet />
        </main>
      </div>
      <nav
        aria-label={text.nav.label}
        className="on-dark fixed inset-x-0 bottom-0 flex gap-1.5 bg-accent p-2 lg:hidden"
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
          'flex h-15 flex-1 flex-col items-center justify-center gap-1 rounded-lg text-xs font-semibold lg:flex-none',
          isActive ? 'bg-signal text-accent' : 'text-accent-soft hover:bg-accent-hover hover:text-white',
        )
      }
    >
      <Icon className="size-5" aria-hidden />
      {label}
    </NavLink>
  ))
}
