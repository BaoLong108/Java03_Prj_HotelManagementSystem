import { useEffect, useState } from 'react'
import { Button, Dialog } from '../../shared/ui'
import { Icon } from '../../shared/ui/Icon'
import { bookingApi } from '../booking/api'
import { formatVnd, toCheckInIso, toCheckOutIso } from '../booking/types'
import type { NightlyBreakdown, NightlyRate, RoomType } from '../booking/types'
import { addDays, displayDate, hotelToday, nightsBetween, validDate } from '../rooms/search'
import type { StaySearch } from '../rooms/search'
import './customerRates.css'

const fields = { arrival: 'Ngày đến', departure: 'Ngày đi' } as const
type DateField = keyof typeof fields
const compact = new Intl.NumberFormat('vi-VN', { notation: 'compact', maximumSignificantDigits: 3 })
const firstOfMonth = (date: string) => date.slice(0, 7) + '-01'

function adjustment({ deltaAmount }: NightlyRate) {
  if (deltaAmount > 0) return { tone: 'up', arrow: '↑', label: 'Tăng ' + formatVnd(deltaAmount) }
  if (deltaAmount < 0) return { tone: 'down', arrow: '↓', label: 'Giảm ' + formatVnd(-deltaAmount) }
  return { tone: 'standard', arrow: '', label: 'Giá tiêu chuẩn' }
}

// Use the quote or the booking's immutable snapshot, never today's rates for an existing booking.
export function NightlyPrices({ price }: { price: NightlyBreakdown }) {
  if (!price.nightlyRates?.length) return null
  return <section className="stay-rates" aria-label="Giá từng đêm">
    {price.basePricePerNight != null && <p>Giá tiêu chuẩn · {formatVnd(price.basePricePerNight)}/đêm</p>}
    <ul>{price.nightlyRates.map(night => {
      const { tone, arrow, label } = adjustment(night)
      return <li key={night.date}>
        <span>{displayDate(night.date)}{arrow && <small className="stay-adjustment" data-rate={tone}>{arrow} {label}</small>}</span>
        <strong>{formatVnd(night.nightlyRate)}</strong>
      </li>
    })}</ul>
    {price.nightlyBreakdownTruncated && <p>Hiển thị {price.nightlyRates.length} đêm đầu. Tổng bên dưới bao gồm toàn bộ kỳ nghỉ.</p>}
  </section>
}

export function StayPriceFields({ room, stay, errors, onChange }: {
  room: RoomType; stay: StaySearch; errors: Record<string, string>; onChange: (stay: StaySearch) => void
}) {
  const [open, setOpen] = useState<DateField>()
  return <>
    {(Object.keys(fields) as DateField[]).map(key => <div className="field" key={key}>
      <span className="field-label">{fields[key]}</span>
      <button className="guest-picker-trigger stay-price-trigger" type="button" aria-haspopup="dialog"
        aria-label={`${fields[key]} ${displayDate(stay[key])} · Mở lịch giá ${room.name}`} onClick={() => setOpen(key)}>
        {displayDate(stay[key])}<Icon name="calendar" size={16} />
      </button>
      <input name={key} type="hidden" value={stay[key]} />
      {errors[key] && <p className="field-error">{errors[key]}</p>}
    </div>)}
    {open && <PriceCalendar room={room} stay={stay} initial={open} close={() => setOpen(undefined)} apply={onChange} />}
  </>
}

function PriceCalendar({ room, stay, initial, close, apply }: {
  room: RoomType; stay: StaySearch; initial: DateField; close: () => void; apply: (stay: StaySearch) => void
}) {
  const today = hotelToday()
  const selected = validDate(stay[initial]) && stay[initial] >= today ? stay[initial] : today
  const [month, setMonth] = useState(firstOfMonth(selected))
  const [preview, setPreview] = useState(selected)
  const [dates, setDates] = useState(stay)
  const [field, setField] = useState<DateField>(initial)
  const [result, setResult] = useState<{ month: string; price?: NightlyBreakdown }>()
  const [retry, setRetry] = useState(0)
  const nextMonth = firstOfMonth(addDays(month, 31))
  const days = nightsBetween(month, nextMonth) ?? 0
  const offset = (new Date(month + 'T00:00:00Z').getUTCDay() + 6) % 7
  const nights = dates.arrival >= today ? nightsBetween(dates.arrival, dates.departure) : null
  const price = result?.month === month ? result.price : undefined
  const rates = new Map(price?.nightlyRates?.map(night => [night.date, night]))
  const detail = rates.get(preview) ?? price?.nightlyRates?.find(night => night.date >= today)

  useEffect(() => {
    const controller = new AbortController()
    // Only display the room rate before discounts. A single guest fits any active type.
    bookingApi.quote(room, { roomTypeId: room.id, guestCount: 1, startAt: toCheckInIso(month),
      endAt: toCheckOutIso(nextMonth) }, controller.signal).then(price => {
      if (!controller.signal.aborted) setResult({ month, price })
    }).catch(() => { if (!controller.signal.aborted) setResult({ month }) })
    const refresh = () => { setResult(undefined); setRetry(value => value + 1) }
    window.addEventListener('focus', refresh)
    return () => { controller.abort(); window.removeEventListener('focus', refresh) }
  }, [month, nextMonth, room, retry])

  function select(date: string) {
    if (field === 'arrival' || !validDate(dates.arrival) || dates.arrival < today || date <= dates.arrival) {
      setDates({ ...dates, arrival: date, departure: '' })
      setField('departure')
    } else {
      setDates({ ...dates, departure: date })
    }
    setPreview(date)
  }

  return <Dialog open title={`Lịch giá · ${room.name}`} className="stay-price-dialog" onClose={close}>
    <div className="stay-date-targets">
      {(Object.keys(fields) as DateField[]).map(key => <button type="button" key={key} aria-pressed={field === key}
        onClick={() => {
          setField(key)
          if (validDate(dates[key]) && dates[key] >= today) { setMonth(firstOfMonth(dates[key])); setPreview(dates[key]) }
        }}>
        {fields[key]}<strong>{displayDate(dates[key])}</strong>
      </button>)}
    </div>
    <div className="stay-month">
      <button type="button" className="icon-button" aria-label="Tháng trước" disabled={month <= firstOfMonth(today)}
        onClick={() => setMonth(firstOfMonth(addDays(month, -1)))}><Icon name="chevron" /></button>
      <strong aria-live="polite">Tháng {Number(month.slice(5, 7))} năm {month.slice(0, 4)}</strong>
      <button type="button" className="icon-button" aria-label="Tháng sau" onClick={() => setMonth(nextMonth)}><Icon name="chevron" /></button>
    </div>
    <div className="stay-month-grid" role="group" aria-label={`Chọn ${fields[field].toLowerCase()}`}>
      {['T2', 'T3', 'T4', 'T5', 'T6', 'T7', 'CN'].map(label => <span key={label}>{label}</span>)}
      {Array.from({ length: days }, (_, index) => {
        const date = addDays(month, index)
        const night = date >= today ? rates.get(date) : undefined
        const rate = night && adjustment(night)
        const edge = date === dates.arrival || date === dates.departure
        return <button key={date} type="button" data-rate={rate?.tone} aria-pressed={edge} disabled={date < today}
          style={index === 0 ? { gridColumnStart: offset + 1 } : undefined}
          aria-label={displayDate(date) + (night ? ` · ${formatVnd(night.nightlyRate)} · ${rate?.label}` : '')}
          data-staying={date >= dates.arrival && date < dates.departure}
          onMouseEnter={() => { if (night) setPreview(date) }} onFocus={() => setPreview(date)} onClick={() => select(date)}>
          <strong>{index + 1}{rate?.arrow && <span>{rate.arrow}</span>}</strong>
          <small>{night && compact.format(night.nightlyRate).replace(/\s/g, '').replace('N', 'k').toLowerCase()}</small>
        </button>
      })}
    </div>
    <div className="stay-legend"><span>• Tiêu chuẩn</span><span data-rate="up">↑ Tăng giá</span><span data-rate="down">↓ Giảm giá</span></div>
    <div className="stay-rate-preview" aria-live="polite">
      {result?.month !== month ? <span role="status">Đang tải giá theo ngày…</span>
        : detail && price?.basePricePerNight != null ? <>
          <div>Đêm {displayDate(detail.date)} <strong>{formatVnd(detail.nightlyRate)}</strong></div>
          <div>Tiêu chuẩn {formatVnd(price.basePricePerNight)}
            <strong data-rate={adjustment(detail).tone}>{adjustment(detail).label}</strong></div>
        </> : <div><span>{price ? 'Chưa có giá theo ngày.' : 'Chưa tải được lịch giá.'}</span>
          <Button variant="ghost" onClick={() => { setResult(undefined); setRetry(value => value + 1) }}>Thử lại</Button></div>}
    </div>
    <div className="stay-price-footer">
      <span>Giá trước ưu đãi.<br />Không tính đêm trả phòng.</span>
      <Button disabled={!nights} onClick={() => { apply(dates); close() }}>{nights ? `Áp dụng · ${nights} đêm` : 'Chọn ngày đi'}</Button>
    </div>
  </Dialog>
}
