import { Link } from 'react-router-dom'
import { formatDateTime } from '../booking/types'
import { hotelFor } from '../rooms/hotels'
import { useHotelCode } from '../rooms/hotelView'
import { useStayResource } from '../stay/useStayResource'
import './overdueBanner.css'

type Reminder = { hotelCode: string; roomNumber: string; endAt: string }

export function OverdueBanner({ onToday }: { onToday?: () => void }) {
  const code = useHotelCode()
  const path = '/api/v1/staff/stays/overdue' + (code ? '?hotelCode=' + code : '')
  const { data, error, refresh } = useStayResource<Reminder[]>(path, 30000)
  if (error) return <div className="desk-reminder" role="status">
    Chưa thể kiểm tra phòng quá hạn. <button type="button" onClick={refresh}>Thử lại</button>
  </div>
  if (!data?.length) return null
  const first = data[0]
  return <div className="desk-reminder" role="alert">
    <div><strong>{data.length} phòng quá giờ trả hơn 1 tiếng</strong>
      <span>{hotelFor(first.hotelCode).name} · Phòng {first.roomNumber} · Hẹn trả {formatDateTime(first.endAt)}</span>
    </div>
    {onToday ? <button type="button" onClick={onToday}>Trả phòng hoặc giải trình</button> :
      <Link to={'/staff/stays?hotel=' + first.hotelCode}>Trả phòng hoặc giải trình</Link>}
  </div>
}
