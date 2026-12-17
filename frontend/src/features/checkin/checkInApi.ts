import { apiRequest } from '../../shared/api/client'
import type { BookingResponse, BookingStatus } from '../booking/types'

export type RequestStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED' | 'INVALIDATED'
export type CheckInRequest = {
  id: number; estimatedArrivalAt: string; earlyCheckInRequested: boolean; arrivalNote: string | null
  status: RequestStatus; reviewedBy?: number | null; reviewedAt: string | null; rejectionReason: string | null
  createdAt: string; updatedAt: string
}
export type ArrivalState = 'EARLY' | 'CLEANING' | 'OCCUPIED' | 'BLOCKED' | 'CHECKED_OUT' | 'READY' | 'TOO_EARLY' | 'UNPAID' | 'CHECKED_IN' | 'CANCELLED' | 'EXPIRED' | 'CLOSED'
export type ScanInput = { qrToken: string } | { bookingCode: string }
export type Arrival = {
  serverTime: string
  state: ArrivalState; checkedInAt: string | null; checkedOutAt: string | null; late: boolean; bookingCode: string; customerName: string; guestCount: number
  roomTypeName: string; roomNumber: string; startAt: string; endAt: string; bookingStatus: BookingStatus
  paymentStatus: 'SUCCEEDED' | 'FAILED' | 'PENDING' | null
}
export type Stage = 'CREATED' | 'PAYMENT_PENDING' | 'PAYMENT_SUCCEEDED' | 'CONFIRMED' | 'CHECK_IN_REQUESTED' |
  'CHECK_IN_APPROVED' | 'CHECK_IN_REJECTED' | 'CHECK_IN_CANCELLED' | 'CHECKED_IN' | 'CHECKED_OUT' | 'COMPLETED' | 'CANCELLED' | 'EXPIRED'
export type BookingTimeline = {
  booking: BookingResponse
  room: { name: string; coverImageUrl: string | null }
  nights: number
  payment: { status: 'PENDING' | 'SUCCEEDED' | 'FAILED'; provider: string; amount: number; succeededAt: string | null } | null
  confirmationPdfAvailable: boolean
  confirmationEmail?: 'DISABLED' | 'AVAILABLE' | 'PENDING' | 'RETRYING' | 'FAILED' | 'SENT' | null
  checkIn: { state: ArrivalState; checkedInAt: string | null; checkedOutAt: string | null; qrToken: string | null }
  eligibility: { allowed: boolean; reason: string | null; opensAt: string; closesAt: string }
  requests: CheckInRequest[]
  milestones: { stage: Stage; at: string }[]
}
export type QueueItem = {
  bookingCode: string; bookingStatus: BookingStatus; roomTypeName: string; startAt: string; endAt: string; guestCount: number
  request: CheckInRequest
}
type QueuePage = { items: QueueItem[]; page: number; hasNext: boolean }
type Submission = { estimatedArrival: string; earlyCheckInRequested: boolean; arrivalNote?: string }
export type Decision = 'APPROVED' | 'REJECTED'

const booking = (code: string) => `/api/v1/bookings/${encodeURIComponent(code)}`
const staff = '/api/v1/staff/check-in-requests'

export type StayItem = Pick<Arrival, 'bookingCode' | 'customerName' | 'roomTypeName' | 'roomNumber' |
  'startAt' | 'endAt' | 'checkedInAt' | 'checkedOutAt'> & {
  earlyReason: string | null; lateReason: string | null; checkedInBy: string | null; checkedOutBy: string | null
  needsDelayReport: boolean
  delayReport: { reason: string; reportedAt: string; reportedBy: string } | null
}
export type Schedule = { date: string; today: string; now: string; items: StayItem[] }
const stays = '/api/v1/staff/stays'
export const checkInApi = {
  schedule: (date: string, signal: AbortSignal, hotelCode?: string) => {
    const query = new URLSearchParams()
    if (date) query.set('date', date)
    if (hotelCode) query.set('hotelCode', hotelCode)
    return apiRequest<Schedule>(query.size ? stays + '?' + query : stays, { signal })
  },
  reportDelay: (bookingCode: string, reason: string) =>
    apiRequest<void>(stays + '/delay-report', { method: 'POST', body: { bookingCode, reason } }),
  checkOut: (bookingCode: string, reason?: string) =>
    apiRequest<Arrival>(stays + '/check-out', { method: 'POST', body: { bookingCode, reason } }),
  lookup: (body: ScanInput) => apiRequest<Arrival>('/api/v1/staff/quick-check-in/lookup', { method: 'POST', body, signal: AbortSignal.timeout?.(15000) }),
  confirm: (body: ScanInput & { reason?: string; earlyReasonCode?: string }) => apiRequest<Arrival>('/api/v1/staff/quick-check-in/confirm', { method: 'POST', body, signal: AbortSignal.timeout?.(20000) }),
  timeline: (code: string, signal?: AbortSignal) => apiRequest<BookingTimeline>(`${booking(code)}/timeline`, { signal }),
  requestEmail: (code: string) => apiRequest<{ status: 'PENDING' }>(`${booking(code)}/confirmation-email`, { method: 'POST' }),
  submit: (code: string, body: Submission) => apiRequest<CheckInRequest>(`${booking(code)}/check-in-requests`, { method: 'POST', body }),
  cancel: (code: string, id: number) => apiRequest<CheckInRequest>(`${booking(code)}/check-in-requests/${id}/cancel`, { method: 'POST' }),
  list: (status: RequestStatus | '', code: string, page: number, signal?: AbortSignal) => {
    const query = new URLSearchParams({ code, page: String(page) })
    if (status) query.set('status', status)
    return apiRequest<QueuePage>(`${staff}?${query}`, { signal })
  },
  detail: (id: number, signal?: AbortSignal) => apiRequest<QueueItem>(`${staff}/${id}`, { signal }),
  review: (id: number, decision: Decision, rejectionReason?: string) =>
    apiRequest<QueueItem>(`${staff}/${id}/review`, { method: 'POST', body: { decision, rejectionReason } }),
}
