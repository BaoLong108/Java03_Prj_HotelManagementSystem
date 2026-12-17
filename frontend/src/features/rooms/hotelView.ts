import { createContext, useContext, useEffect, useState } from 'react'
import { useLocation, useSearchParams } from 'react-router-dom'
import { hotelFor } from './hotels'
import { adminRoomApi } from './adminApi'

// Staff scope is enforced by the server. This selection only narrows admin lists.
export const HotelView = createContext<string | undefined>(undefined)
export const useHotelCode = () => useContext(HotelView)

const propertyPages = new Set([
  '/staff/rooms', '/staff/calendar', '/staff/room-blocks', '/staff/stays',
  '/staff/housekeeping', '/staff/services', '/admin/rooms', '/admin/rooms/usage-history',
  '/admin/rate-calendar',
])

export function useHotelView(adminId?: number) {
  const { pathname } = useLocation()
  const [params, setParams] = useSearchParams()
  const key = 'room-view:' + adminId
  const [last, setLast] = useState<{ key: string; code: string }>()
  const enabled = adminId != null && (propertyPages.has(pathname)
    || (pathname === '/staff/bookings' && params.get('tab') === 'daily'))
    && !(pathname === '/admin/rooms/usage-history' && params.has('booking') && params.get('scope') === 'chain')
  // Links from chain-wide booking lookup can point outside the last selected hotel.
  const linkedType = enabled && !params.has('hotel') ? params.get('roomTypeId') : null
  const [link, setLink] = useState<{ id: string; code?: string }>()
  useEffect(() => {
    if (!linkedType) return
    const controller = new AbortController()
    adminRoomApi.types(controller.signal).then(types => {
      const type = types.find(t => String(t.id) === linkedType)
      if (!controller.signal.aborted) setLink({ id: linkedType, code: type?.hotelCode })
    }).catch(() => {
      if (!controller.signal.aborted) setLink({ id: linkedType })
    })
    return () => controller.abort()
  }, [linkedType])
  const resolving = !!linkedType && linkedType !== link?.id
  let code = params.get('hotel') ?? (linkedType === link?.id ? link?.code : undefined)
  if (enabled && !code) {
    try { code = window.sessionStorage.getItem(key) ?? undefined } catch { /* Private browsing */ }
  }
  const hotel = enabled ? hotelFor(code ?? (last?.key === key ? last.code : undefined)) : undefined
  useEffect(() => {
    if (!hotel || resolving) return
    try { window.sessionStorage.setItem(key, hotel.code) } catch { /* Keep the in-memory selection */ }
  }, [hotel, key, resolving])

  function choose(value: string) {
    const next = new URLSearchParams(params)
    for (const field of ['roomTypeId', 'roomId', 'room', 'bookingCode', 'booking', 'page']) next.delete(field)
    next.set('hotel', value)
    setLast({ key, code: value })
    setParams(next, { replace: true })
  }
  return { hotel, choose, resolving, unresolved: !!linkedType && !resolving && !link?.code }
}
