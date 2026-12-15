import { useEffect, useState } from 'react'
import { Alert, Button, Card } from '../../shared/ui'
import { Icon } from '../../shared/ui/Icon'
import { formatDateTime } from '../booking/types'
import { arrivalLabels } from './arrivalState'
import type { BookingTimeline } from './checkInApi'
import './arrivalPass.css'

export function ArrivalPass({ data, refresh }: { data: BookingTimeline; refresh: () => void }) {
  const { booking, checkIn: { qrToken, state, checkedInAt, checkedOutAt } } = data
  const [image, setImage] = useState('')
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    if (!qrToken) return
    let active = true
    import('qrcode').then(qr => qr.toDataURL(qrToken, {
      width: 768, margin: 4, errorCorrectionLevel: 'M', color: { dark: '#112f35', light: '#ffffff' },
    })).then(url => { if (active) setImage(url) }).catch(() => { if (active) setFailed(true) })
    return () => { active = false }
  }, [qrToken])

  if (!qrToken) return <Alert tone={checkedInAt ? 'success' : 'neutral'}>
    <strong>{arrivalLabels[state]}</strong>
    {checkedInAt ? ' · ' + formatDateTime(checkedOutAt ?? checkedInAt) :
      state === 'UNPAID' ? '. Mã QR sẽ xuất hiện sau khi khách sạn xác nhận thanh toán.' : '. Không thể sử dụng mã QR cho kỳ nghỉ này.'}
  </Alert>

  return <Card className="arrival-pass">
    <div className="arrival-copy">
      <p className="eyebrow"><Icon name="qr" size={18} /> QUICK CHECK-IN</p>
      <h2>Mã QR nhận phòng</h2>
      <p>Xuất trình mã này cùng giấy tờ tùy thân tại quầy lễ tân. Chỉ chia sẻ mã với nhân viên khách sạn.</p>
      <p className="arrival-window"><Icon name="clock" size={17} />
        {state === 'TOO_EARLY' || state === 'EARLY' ? 'Giờ nhận phòng dự kiến ' + formatDateTime(booking.startAt) : 'Sẵn sàng nhận phòng'}
        {' · Trước ' + formatDateTime(booking.endAt)}</p>
      <div className="arrival-actions">
        {image && <a download={'Check-in-' + booking.bookingCode + '.png'} href={image} className="button button--primary">
          <Icon name="download" size={18} />Tải mã QR</a>}
        <Button onClick={refresh} variant="ghost"><Icon name="refresh" size={16} />Cập nhật trạng thái</Button>
      </div>
    </div>
    <div className="arrival-ticket">
      {failed ? <Alert>Chưa tạo được ảnh. Vui lòng cập nhật lại hoặc đọc mã đặt phòng cho lễ tân.</Alert> :
        image ? <img src={image} alt="Mã QR nhận phòng" width="192" height="192" /> :
          <span role="status">Đang tạo mã QR…</span>}
      <strong>{booking.bookingCode}</strong>
    </div>
  </Card>
}
