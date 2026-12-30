import { Bell, ChevronDown, Hospital, LogOut, UserRound } from 'lucide-react'
import { Suspense, useEffect } from 'react'
import { Link, NavLink, Outlet, useNavigate } from 'react-router'
import { toast } from 'sonner'

import { Logo } from '@/components/Logo'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { Skeleton } from '@/components/ui/skeleton'
import { useSignOut, useSwitchContext, type RoleContext } from '@/features/auth/api'
import { ConfirmEmailNotice } from '@/features/auth/ConfirmEmailNotice'
import { useCurrentUser } from '@/features/auth/currentUser'
import { activeContext } from '@/features/auth/session'
import { useInbox } from '@/features/notifications/useInbox'
import { text } from '@/lib/i18n/en'
import { resetLive } from '@/lib/live'
import { cn } from '@/lib/utils'

import { pagesFor } from './navigation'

export function AppLayout() {
  const me = useCurrentUser()
  const signOut = useSignOut()
  const switchContext = useSwitchContext()
  const navigate = useNavigate()
  const active = activeContext(me)
  const others = me.contexts.filter((context) => context !== active)
  const inHospital = active !== undefined && active.role !== 'SUPER_ADMIN'

  // The live connection belongs to one role in one hospital.
  useEffect(() => resetLive, [me.id, me.activeAssignmentId])

  const change = (context: RoleContext) =>
    switchContext.mutate(context.assignmentId, {
      onSuccess: () => {
        toast.success(text.role.switched)
        void navigate('/')
      },
      onError: (error) => toast.error(error.message),
    })

  return (
    <div className="min-h-dvh lg:grid lg:grid-cols-[6rem_minmax(0,1fr)]">
      <a
        href="#content"
        className="sr-only focus:not-sr-only focus:fixed focus:top-3 focus:left-3 focus:z-50 focus:rounded-lg focus:bg-surface focus:px-4 focus:py-2"
      >
        {text.common.skipToContent}
      </a>
      <aside className="on-dark sticky top-0 hidden h-dvh flex-col items-center gap-5 overflow-y-auto bg-accent px-2.5 py-5 lg:flex">
        <img src="/icon.svg" alt={text.brand.name} className="size-10 shrink-0" />
        <nav aria-label={text.nav.label} className="flex w-full flex-col gap-1.5">
          <NavLinks />
        </nav>
      </aside>
      <div>
        <header className="bg-accent text-white lg:bg-transparent lg:text-ink">
          <div className="mx-auto flex h-16 max-w-[90rem] items-center gap-2 px-4 sm:px-6 lg:h-20 lg:px-8">
            <span className="lg:hidden">
              <Logo />
            </span>
            {active && (
              <p className="hidden min-w-0 truncate text-sm sm:block max-lg:ml-6">
                <strong>{text.roles[active.role]}</strong>, {placeOf(active)}
              </p>
            )}
            <div className="ml-auto flex min-w-0 items-center gap-1">
            {inHospital && <NotificationBell />}
            <DropdownMenu>
              <DropdownMenuTrigger
                aria-label={text.nav.accountMenu}
                className="flex h-11 min-w-0 max-lg:outline-signal cursor-pointer items-center gap-2 rounded-lg px-3 text-sm font-semibold hover:bg-accent-hover lg:hover:bg-accent-soft"
              >
                <span className="truncate">{me.fullName}</span>
                <ChevronDown className="size-4 shrink-0" aria-hidden />
              </DropdownMenuTrigger>
              <DropdownMenuContent>
                <p className="truncate px-3 py-2 text-sm text-ink-soft">{me.email}</p>
                <DropdownMenuSeparator />
                {others.length > 0 && (
                  <>
                    <p className="px-3 pt-1 pb-1.5 text-sm font-semibold">{text.role.switchTo}</p>
                    {others.map((context) => (
                      <DropdownMenuItem key={context.assignmentId} onSelect={() => change(context)}>
                        <span className="max-w-72">
                          <span className="block font-semibold">{text.roles[context.role]}</span>
                          <span className="block text-ink-soft">{placeOf(context)}</span>
                        </span>
                      </DropdownMenuItem>
                    ))}
                    <DropdownMenuSeparator />
                  </>
                )}
                {active?.role === 'PATIENT' && (
                  <DropdownMenuItem onSelect={() => void navigate('/hospitals')}>
                    <Hospital aria-hidden />
                    {text.nav.joinHospital}
                  </DropdownMenuItem>
                )}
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
          </div>
        </header>
        <main
          id="content"
          tabIndex={-1}
          className="mx-auto max-w-[90rem] px-4 py-6 pb-28 outline-none sm:px-6 lg:px-8 lg:pt-2 lg:pb-10"
        >
          <Suspense fallback={<Skeleton className="h-40 w-full" />}>
            <ConfirmEmailNotice />
            <Outlet />
          </Suspense>
        </main>
      </div>
      <nav
        aria-label={text.nav.label}
        className="on-dark fixed inset-x-0 bottom-0 z-30 flex gap-1.5 overflow-x-auto bg-accent p-2 lg:hidden"
      >
        <NavLinks />
      </nav>
    </div>
  )
}

function placeOf(context: RoleContext) {
  if (context.role === 'SUPER_ADMIN') return text.role.platform
  if (context.role === 'PATIENT') return context.organizationName ?? ''
  return `${context.organizationName}, ${context.branchName ?? text.role.allBranches}`
}

function NotificationBell() {
  const unread = useInbox().data?.unread ?? 0
  return (
    <Link
      to="/notifications"
      aria-label={text.nav.notifications(unread)}
      className="relative grid size-11 shrink-0 place-items-center rounded-lg hover:bg-accent-hover max-lg:outline-signal lg:hover:bg-accent-soft"
    >
      <Bell className="size-5" aria-hidden />
      {unread > 0 && (
        <span className="absolute top-1 right-0.5 grid h-5 min-w-5 place-items-center rounded-full bg-signal px-1 text-xs font-bold text-accent">
          {unread > 99 ? '99+' : unread}
        </span>
      )}
    </Link>
  )
}

function NavLinks() {
  return pagesFor(useCurrentUser()).map(({ to, label, icon: Icon }) => (
    <NavLink
      key={to}
      to={to}
      end={to === '/'}
      className={({ isActive }) =>
        cn(
          'flex h-15 min-w-18 flex-1 flex-col items-center justify-center gap-1 rounded-lg text-xs font-semibold lg:min-w-0 lg:flex-none',
          isActive ? 'bg-signal text-accent' : 'text-accent-soft hover:bg-accent-hover hover:text-white',
        )
      }
    >
      <Icon className="size-5" aria-hidden />
      {label}
    </NavLink>
  ))
}
