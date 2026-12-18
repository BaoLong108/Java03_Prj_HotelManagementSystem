import { apiRequest } from '../../shared/api/client'
import type { BookingStatus } from '../booking/types'

export type StaffDashboard = {
  date: string; arrivals: number; departures: number; activeHolds: number; pendingCheckIns: number
  blockedRooms: number; waitingConversations?: number | null
}
export type StaffAccount = { role: 'STAFF' | 'CSKH'; hotelCode?: string; id: number; fullName: string; email: string; active: boolean }
export type StaffEvent = {
  id: number; staffId: number; staffEmail: string; actorEmail: string; at: string
  action: 'CREATED' | 'LOCKED' | 'UNLOCKED'
}
export type ReconciliationItem = {
  attemptId: number; bookingCode: string; reference: string; gatewayTransactionId: string | null
  amount: number; bookingStatus: BookingStatus; receivedAt: string | null
  note: string | null; resolvedBy: number | null; resolvedAt: string | null
}
type Page<T> = { items: T[]; hasNext: boolean }
const staffPath = '/api/v1/admin/staff'
const paymentPath = '/api/v1/admin/payment-reconciliation'

export const operationsApi = {
  dashboard: (signal: AbortSignal) => apiRequest<StaffDashboard>('/api/v1/staff/dashboard', { signal }),
  staff: (page: number, signal: AbortSignal) => apiRequest<Page<StaffAccount>>(staffPath + '?page=' + page, { signal }),
  createStaff: (body: Omit<StaffAccount, 'id' | 'active'> & { password: string }) =>
    apiRequest<StaffAccount>(staffPath, { method: 'POST', body }),
  setStaffActive: (id: number, active: boolean) =>
    apiRequest<StaffAccount>(staffPath + '/' + id + '/active', { method: 'PATCH', body: { active } }),
  audit: (page: number, signal: AbortSignal) => apiRequest<Page<StaffEvent>>(staffPath + '/audit?page=' + page, { signal }),
  reconciliation: (resolved: boolean, page: number, signal: AbortSignal) =>
    apiRequest<Page<ReconciliationItem>>(paymentPath + '?resolved=' + resolved + '&page=' + page, { signal }),
  resolve: (id: number, note: string, service = false) =>
    apiRequest<void>(paymentPath + (service ? '/services/' : '/') + id + '/resolve', { method: 'POST', body: { note } }),
}
