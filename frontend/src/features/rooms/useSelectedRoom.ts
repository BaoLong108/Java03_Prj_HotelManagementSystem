import { useEffect, useState } from 'react'
import { useLocation } from 'react-router-dom'
import { errorMessage } from '../../shared/api/client'
import { useAuth } from '../auth/AuthProvider'
import { bookingApi } from '../booking/api'
import { toCheckInIso, toCheckOutIso } from '../booking/types'
import type { PriceQuote } from '../booking/types'
import { roomApi } from './api'
import type { RoomTypeResponse } from './api'
import { validateStay } from './search'
import type { StaySearch } from './search'

export function useSelectedRoom(id: number, stay: StaySearch | null) {
  const { user, status } = useAuth()
  const location = useLocation()
  const [revision, setRevision] = useState(0)
  const [details, setDetails] = useState<{ id: number; room?: RoomTypeResponse; error?: string }>()
  const [result, setResult] = useState<{ key: string; selection?: string; available?: boolean; quote?: PriceQuote; error?: string; priceChanged?: boolean }>()
  const { arrival = '', departure = '', adults = 0, children = 0 } = stay ?? {}
  const validation = stay ? Object.values(validateStay(stay)).join(' ') : ''
  const check = stay !== null && !validation && status !== 'loading'
  const room = details?.id === id ? details.room : undefined
  const selection = [id, arrival, departure, adults, children, user?.id, status].join('|')
  const key = [selection, revision, location.key].join('|')
  const quotedVersion = location.state?.quoteVersion

  useEffect(() => {
    let controller: AbortController | undefined
    function load() {
      controller?.abort()
      const request = new AbortController()
      controller = request
      roomApi.get(id, request.signal).then(room => {
        if (room.id !== id) throw new Error('Thông tin không khớp hạng phòng đã chọn.')
        if (!request.signal.aborted) setDetails({ id, room })
      }).catch(error => {
        if (!request.signal.aborted) setDetails(current => current?.room ? current : { id, error: errorMessage(error) })
      })
    }
    load()
    window.addEventListener('focus', load)
    return () => { window.removeEventListener('focus', load); controller?.abort() }
  }, [id, revision])

  useEffect(() => {
    if (details?.id !== id || !details.room || !check) return
    const controller = new AbortController()
    const request = { roomTypeId: id, guestCount: adults + children, startAt: toCheckInIso(arrival), endAt: toCheckOutIso(departure) }
    async function load(selected: RoomTypeResponse) {
      try {
        const available = await bookingApi.search(request, controller.signal)
        if (controller.signal.aborted) return
        const match = available.find(item => item.id === id)
        if (!match || match.availableRoomCount === 0) {
          setResult({ key, available: false })
          return
        }
        const quote = await bookingApi.quote(selected, request, controller.signal)
        if (!controller.signal.aborted) setResult(previous => {
          // Compare with the quote seen in search, or the last price before returning to this tab.
          const last = previous?.selection === selection ? previous : undefined
          const seen = last?.quote?.quoteVersion ?? quotedVersion
          return { key, selection, available: true, quote, priceChanged: last?.priceChanged || Boolean(seen && seen !== quote.quoteVersion) }
        })
      } catch (error) {
        if (!controller.signal.aborted) setResult({ key, error: errorMessage(error) })
      }
    }
    void load(details.room)
    return () => controller.abort()
  }, [details, check, key, id, arrival, departure, adults, children, quotedVersion, selection])

  return { room, roomError: details?.id === id ? details.error : undefined,
    current: check && result?.key === key ? result : undefined, validation,
    retry: () => { setDetails(undefined); setRevision(value => value + 1) } }
}
