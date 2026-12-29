import { lazy } from 'react'

// Loaded when first opened, so a patient's phone does not download the reports of a hospital admin.

export const AppointmentsPage = lazy(() =>
  import('@/features/appointments/pages/AppointmentsPage').then((module) => ({ default: module.AppointmentsPage })),
)
export const BookPage = lazy(() =>
  import('@/features/appointments/pages/BookPage').then((module) => ({ default: module.BookPage })),
)
export const WaitlistPage = lazy(() =>
  import('@/features/appointments/pages/WaitlistPage').then((module) => ({ default: module.WaitlistPage })),
)
export const HospitalsPage = lazy(() =>
  import('@/features/hospitals/pages/HospitalsPage').then((module) => ({ default: module.HospitalsPage })),
)
export const ApplyPage = lazy(() =>
  import('@/features/hospitals/pages/ApplyPage').then((module) => ({ default: module.ApplyPage })),
)
export const LivePage = lazy(() =>
  import('@/features/live/pages/LivePage').then((module) => ({ default: module.LivePage })),
)
export const NotificationsPage = lazy(() =>
  import('@/features/notifications/pages/NotificationsPage').then((module) => ({ default: module.NotificationsPage })),
)
export const PatientHomePage = lazy(() =>
  import('@/features/patient/pages/PatientHomePage').then((module) => ({ default: module.PatientHomePage })),
)
export const MyAppointmentsPage = lazy(() =>
  import('@/features/patient/pages/MyAppointmentsPage').then((module) => ({ default: module.MyAppointmentsPage })),
)
export const HistoryPage = lazy(() =>
  import('@/features/patient/pages/HistoryPage').then((module) => ({ default: module.HistoryPage })),
)
export const PatientsPage = lazy(() =>
  import('@/features/patients/pages/PatientsPage').then((module) => ({ default: module.PatientsPage })),
)
export const UsagePage = lazy(() =>
  import('@/features/platform/pages/UsagePage').then((module) => ({ default: module.UsagePage })),
)
export const HospitalsAdminPage = lazy(() =>
  import('@/features/platform/pages/HospitalsAdminPage').then((module) => ({ default: module.HospitalsAdminPage })),
)
export const PeoplePage = lazy(() =>
  import('@/features/platform/pages/PeoplePage').then((module) => ({ default: module.PeoplePage })),
)
export const MessagesPage = lazy(() =>
  import('@/features/platform/pages/MessagesPage').then((module) => ({ default: module.MessagesPage })),
)
export const SettingsPage = lazy(() =>
  import('@/features/platform/pages/SettingsPage').then((module) => ({ default: module.SettingsPage })),
)
export const ReportsPage = lazy(() =>
  import('@/features/reports/pages/ReportsPage').then((module) => ({ default: module.ReportsPage })),
)
export const WhatIfPage = lazy(() =>
  import('@/features/reports/pages/WhatIfPage').then((module) => ({ default: module.WhatIfPage })),
)
export const RoomsPage = lazy(() =>
  import('@/features/rooms/pages/RoomsPage').then((module) => ({ default: module.RoomsPage })),
)
export const DisplayPage = lazy(() =>
  import('@/features/rooms/pages/DisplayPage').then((module) => ({ default: module.DisplayPage })),
)
export const SetupPage = lazy(() =>
  import('@/features/setup/pages/SetupPage').then((module) => ({ default: module.SetupPage })),
)
export const BranchesTab = lazy(() =>
  import('@/features/setup/pages/BranchesTab').then((module) => ({ default: module.BranchesTab })),
)
export const DepartmentsTab = lazy(() =>
  import('@/features/setup/pages/DepartmentsTab').then((module) => ({ default: module.DepartmentsTab })),
)
export const DoctorsTab = lazy(() =>
  import('@/features/setup/pages/DoctorsTab').then((module) => ({ default: module.DoctorsTab })),
)
export const QueuesTab = lazy(() =>
  import('@/features/setup/pages/QueuesTab').then((module) => ({ default: module.QueuesTab })),
)
export const TimeOffPage = lazy(() =>
  import('@/features/setup/pages/TimeOffPage').then((module) => ({ default: module.TimeOffPage })),
)
export const StaffPage = lazy(() =>
  import('@/features/staff/pages/StaffPage').then((module) => ({ default: module.StaffPage })),
)
export const AuditPage = lazy(() =>
  import('@/features/staff/pages/AuditPage').then((module) => ({ default: module.AuditPage })),
)
