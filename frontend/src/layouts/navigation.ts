import {
  Activity,
  Building2,
  CalendarDays,
  ChartColumn,
  Clock,
  DoorOpen,
  History,
  House,
  LayoutDashboard,
  ListOrdered,
  Send,
  Settings,
  UserCog,
  Users,
  type LucideIcon,
} from 'lucide-react'

import type { Me } from '@/features/auth/api'
import { text } from '@/lib/i18n/en'

export interface NavItem {
  to: string
  label: string
  icon: LucideIcon
}

/** Each page once, with the permission it takes. The menu shows only what the person can use. */
const pages: (NavItem & { needs: string })[] = [
  { to: '/', label: text.nav.usage, icon: Activity, needs: 'PLATFORM_MANAGE' },
  { to: '/platform/hospitals', label: text.nav.hospitals, icon: Building2, needs: 'PLATFORM_MANAGE' },
  { to: '/platform/people', label: text.nav.people, icon: Users, needs: 'PLATFORM_MANAGE' },
  { to: '/platform/messages', label: text.nav.messages, icon: Send, needs: 'PLATFORM_MANAGE' },
  { to: '/platform/settings', label: text.nav.settings, icon: Settings, needs: 'PLATFORM_MANAGE' },
  { to: '/', label: text.nav.today, icon: LayoutDashboard, needs: 'QUEUE_VIEW' },
  { to: '/appointments', label: text.nav.appointments, icon: CalendarDays, needs: 'APPOINTMENT_VIEW' },
  { to: '/patients', label: text.nav.patients, icon: Users, needs: 'PATIENT_VIEW' },
  { to: '/waitlist', label: text.nav.waitlist, icon: ListOrdered, needs: 'APPOINTMENT_MANAGE' },
  { to: '/time-off', label: text.nav.timeOff, icon: Clock, needs: 'CONSULT' },
  { to: '/reports', label: text.nav.reports, icon: ChartColumn, needs: 'ANALYTICS_VIEW' },
  { to: '/rooms', label: text.nav.rooms, icon: DoorOpen, needs: 'BRANCH_OPERATE' },
  { to: '/staff', label: text.nav.staff, icon: UserCog, needs: 'STAFF_MANAGE' },
  { to: '/setup', label: text.nav.setup, icon: Settings, needs: 'HOSPITAL_SETUP' },
  { to: '/audit', label: text.nav.audit, icon: History, needs: 'AUDIT_VIEW' },
  { to: '/', label: text.nav.home, icon: House, needs: 'PATIENT_SELF' },
  { to: '/appointments', label: text.nav.appointments, icon: CalendarDays, needs: 'PATIENT_SELF' },
  { to: '/history', label: text.nav.history, icon: History, needs: 'PATIENT_SELF' },
]

export function pagesFor(me: Me): NavItem[] {
  const own = pages.filter(({ needs }) => me.permissions.includes(needs))
  return own.length > 0 ? own : [{ to: '/', label: text.nav.home, icon: House }]
}
