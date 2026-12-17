import { apiRequest } from '../../shared/api/client'
import type { BookingResponse, CreateBookingRequest, PriceQuote, RoomType } from './types'

const params = (body: CreateBookingRequest) => new URLSearchParams({
  roomTypeId: String(body.roomTypeId), startAt: body.startAt, endAt: body.endAt, guestCount: String(body.guestCount),
})
export const bookingApi = {
  applyVoucher: (code: string, voucherCode: string, signal?: AbortSignal) => apiRequest<BookingResponse>(`/api/v1/bookings/${encodeURIComponent(code)}/voucher`, { method: 'POST', body: { code: voucherCode }, signal }),
  removeVoucher: (code: string, signal?: AbortSignal) => apiRequest<BookingResponse>(`/api/v1/bookings/${encodeURIComponent(code)}/voucher`, { method: 'DELETE', signal }),
  downloadConfirmation: async (code: string, transactionId?: number) => {
    const query = transactionId === undefined ? '' : `?transactionId=${transactionId}`
    const blob = await apiRequest<Blob>(`/api/v1/bookings/${encodeURIComponent(code)}/confirmation.pdf${query}`, { responseType: 'blob' })
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url; link.download = `booking-${code}.pdf`; link.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  },
  create: (body: CreateBookingRequest & { quoteVersion: string }) => apiRequest<BookingResponse>('/api/v1/bookings', { method: 'POST', body }),
  getByCode: (code: string, signal?: AbortSignal) => apiRequest<BookingResponse>(`/api/v1/bookings/${encodeURIComponent(code)}`, { signal }),
  getMyBookings: (signal?: AbortSignal) => apiRequest<BookingResponse[]>('/api/v1/bookings', { signal }),
  cancel: (code: string) => apiRequest<BookingResponse>(`/api/v1/bookings/${encodeURIComponent(code)}/cancel`, { method: 'POST' }),
  settleZero: async (code: string): Promise<BookingResponse> => {
    await apiRequest('/api/v1/payments/zero', { method: 'POST', body: { bookingCode: code } })
    return bookingApi.getByCode(code)
  },
  getRoomTypes: (signal?: AbortSignal) => apiRequest<RoomType[]>('/api/v1/rooms', { signal, auth: false }),
  search: (body: CreateBookingRequest, signal?: AbortSignal, hotel?: string) =>
    apiRequest<RoomType[]>(`/api/v1/rooms/availability?${params(body)}${hotel ? `&hotelCode=${encodeURIComponent(hotel)}` : ''}`, { signal, auth: false }),
  quote: async (room: RoomType, body: CreateBookingRequest, signal?: AbortSignal): Promise<PriceQuote & { appliedTier: string }> => {
    const result = await apiRequest<Omit<PriceQuote, 'roomType' | 'guestCount'> & { roomTypeId: number; appliedTier: string }>(
      `/api/v1/pricing/quote?${params(body)}`, { signal })
    if (result.roomTypeId !== room.id || body.roomTypeId !== room.id) throw new Error('Báo giá không khớp hạng phòng đã chọn.')
    return { ...result, roomType: room, guestCount: body.guestCount }
  },
}
