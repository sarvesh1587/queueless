import type { Me, RoleContext } from '@/features/auth/api'
import type { Schemas } from '@/lib/api/hooks'

import { ok, person } from './fakeServer'

/** The permissions the server gives each role, as far as the tests need them. */
const permissions = {
  RECEPTIONIST: ['QUEUE_VIEW', 'TOKEN_ISSUE', 'TOKEN_CALL', 'PATIENT_VIEW', 'PATIENT_EDIT', 'APPOINTMENT_VIEW', 'APPOINTMENT_MANAGE'],
  DOCTOR: ['QUEUE_VIEW', 'TOKEN_CALL', 'CONSULT', 'APPOINTMENT_VIEW'],
  HOSPITAL_ADMIN: ['QUEUE_VIEW', 'ANALYTICS_VIEW', 'HOSPITAL_SETUP', 'STAFF_MANAGE', 'AUDIT_VIEW', 'BRANCH_OPERATE'],
  PATIENT: ['PATIENT_SELF'],
}

const contextOf = (role: keyof typeof permissions): RoleContext => ({
  assignmentId: role,
  role,
  organizationId: 'org1',
  organizationName: 'City Hospital',
  branchName: role === 'RECEPTIONIST' ? 'Andheri' : undefined,
})

/** A signed-in person who uses the first role and also holds the others. */
export function personWith(role: keyof typeof permissions, ...others: (keyof typeof permissions)[]): Me {
  return person({
    activeAssignmentId: role,
    permissions: permissions[role],
    contexts: [role, ...others].map((each) => contextOf(each)),
  })
}

const branch: Schemas['BranchResponse'] = {
  id: 'b1',
  name: 'Andheri',
  code: 'AND',
  timezone: 'Asia/Kolkata',
  active: true,
  version: 0,
}

/** What the frame around every page asks for. */
export const signedInAs = (me: Me) => ({
  'GET /me': ok(me),
  'GET /me/notifications': ok({ items: [], unread: 0, page: 0, totalPages: 0, totalItems: 0 }),
  'GET /branches': ok([branch]),
})

export function entry(code: string, overrides: Partial<Schemas['QueueEntry']> = {}): Schemas['QueueEntry'] {
  return {
    id: code,
    code,
    status: 'WAITING',
    lane: 'WALK_IN',
    urgency: 'ROUTINE',
    returning: false,
    patientId: `patient-${code}`,
    patientName: `Patient ${code}`,
    patientNumber: 'P000001',
    queuedAt: '2026-12-30T05:00:00Z',
    waitingSince: '2026-12-30T05:00:00Z',
    actions: [],
    ...overrides,
  }
}

export function snapshot(
  tokens: Schemas['QueueEntry'][],
  overrides: Partial<Schemas['QueueSnapshot']> = {},
): Schemas['QueueSnapshot'] {
  return {
    queueId: 'q1',
    name: 'General',
    code: 'A',
    branchId: 'b1',
    departmentId: 'd1',
    departmentName: 'General Medicine',
    doctorId: 'doc1',
    doctorName: 'Dr Meera Iyer',
    serviceDate: '2026-12-30',
    status: 'OPEN',
    revision: 1,
    calculatedAt: '2026-12-30T05:30:00Z',
    canPause: false,
    canClose: false,
    canCall: true,
    waiting: tokens.filter((token) => token.status === 'WAITING').length,
    served: 0,
    missed: 0,
    tokens,
    ...overrides,
  }
}
