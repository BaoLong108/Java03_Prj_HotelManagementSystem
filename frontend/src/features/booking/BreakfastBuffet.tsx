import { useState } from 'react'
import buffetPhoto from '../../assets/breakfast-buffet.webp'
import { Button, Card } from '../../shared/ui'
import { addDays, displayDate } from '../rooms/search'
import { formatVnd } from './types'
import type { BuffetSelection, BuffetSnapshot } from './types'

type Props = {
  arrival: string
  nights: number
  maxGuests: number
  unitPrice: number
  selection: BuffetSelection | null
  onChange: (value: BuffetSelection | null) => void
  busy: boolean
}

const perPage = 14
const weekday = new Intl.DateTimeFormat('vi-VN', { weekday: 'short', timeZone: 'UTC' })

export function BuffetPicker({ arrival, nights, maxGuests, unitPrice, selection, onChange, busy }: Props) {
  const [offset, setOffset] = useState(0)
  const dates = Array.from({ length: Math.min(perPage, nights - offset) }, (_, i) => addDays(arrival, offset + i + 1))
  const toggle = () => {
    setOffset(0)
    onChange(selection ? null : { guests: maxGuests, dates: [addDays(arrival, 1)] })
  }
  return <Card className="breakfast-card">
    <div className="breakfast-cover">
      <img src={buffetPhoto} alt="Bánh nướng, trái cây và nước ép tại quầy buffet sáng" />
      <div><h2>Buffet sáng</h2><p>{formatVnd(unitPrice)} / người / buổi</p></div>
      <Button variant="secondary" disabled={busy} aria-expanded={!!selection} onClick={toggle}>
        {selection ? 'Bỏ buffet' : 'Thêm buffet'}
      </Button>
    </div>
    {selection ? <>
      <label className="breakfast-count">Số người mỗi buổi
        <select disabled={busy} value={selection.guests} onChange={e => onChange({ ...selection, guests: Number(e.target.value) })}>
          {Array.from({ length: maxGuests }, (_, i) => <option key={i} value={i + 1}>{i + 1} người</option>)}
        </select>
      </label>
      <fieldset disabled={busy}>
        <legend>Chọn buổi sáng</legend>
        <p className="small muted">Từ sáng hôm sau ngày nhận phòng đến sáng trả phòng. Có thể chọn nhiều ngày.</p>
        <div className="breakfast-days">
          {dates.map(day => <label key={day}>
            <input type="checkbox" checked={selection.dates.includes(day)} onChange={e => onChange({
              ...selection, dates: e.target.checked ? [...selection.dates, day].sort() : selection.dates.filter(date => date !== day),
            })} />
            <span>{weekday.format(new Date(day))}<strong>{displayDate(day)}</strong></span>
          </label>)}
        </div>
        {nights > perPage && <div className="booking-panel-heading">
          <Button variant="ghost" disabled={!offset} onClick={() => setOffset(offset - perPage)}>Ngày trước</Button>
          <Button variant="ghost" disabled={offset + perPage >= nights} onClick={() => setOffset(offset + perPage)}>Ngày sau</Button>
        </div>}
      </fieldset>
      <div className="breakfast-total" aria-live="polite">{selection.dates.length
        ? <><span>{selection.guests} người × {selection.dates.length} buổi</span><strong>{formatVnd(selection.guests * selection.dates.length * unitPrice)}</strong></>
        : 'Chọn ít nhất một buổi sáng hoặc bấm “Bỏ buffet” để chỉ đặt phòng.'}</div>
      <p className="small muted">Thanh toán cùng tiền phòng. Bạn có thể dùng voucher cho buffet. Chỉ tiền phòng được giảm theo hạng và tích điểm.</p>
    </> : <p className="small muted">Tùy chọn số người và ngày dùng bữa. Thanh toán cùng tiền phòng.</p>}
  </Card>
}

export function BuffetSummary({ buffet }: { buffet: BuffetSnapshot }) {
  return <div className="breakfast-summary"><dt>Buffet sáng
    <small>{buffet.guests} người × {buffet.dates.length} buổi × {formatVnd(buffet.unitPrice)}</small>
    <small>{buffet.dates.map(displayDate).join(', ')}</small>
  </dt><dd>{formatVnd(buffet.amount)}</dd></div>
}
