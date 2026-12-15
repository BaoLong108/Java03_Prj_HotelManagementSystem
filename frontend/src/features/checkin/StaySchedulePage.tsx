import { useEffect, useRef, useState } from 'react'
import { Alert, Badge, Button, Card, Dialog, LinkButton, PageHeader, Skeleton } from '../../shared/ui'
import { Icon } from '../../shared/ui/Icon'
import { errorMessage } from '../../shared/api/client'
import { formatDateTime } from '../booking/types'
import { addDays, displayDate, hotelToday, validDate } from '../rooms/search'
import { arrivalLabels } from './arrivalState'
import { checkInApi } from './checkInApi'
import type { Arrival, Schedule, StayItem } from './checkInApi'
import { DeskAction } from './DeskAction'
import './quickCheckIn.css'
import './staySchedule.css'

const filters = { all: 'Tất cả', in: 'Lịch đến', out: 'Lịch đi', open: 'Đang ở', late: 'Quá giờ trả' }
type Filter = keyof typeof filters
const dayOf = (iso: string) => hotelToday(new Date(iso))
const weekday = new Intl.DateTimeFormat('vi-VN', { weekday: 'short', timeZone: 'UTC' })

function summary(item: StayItem, data: Schedule) {
  const open = !!item.checkedInAt && !item.checkedOutAt
  const overdue = Date.parse(item.endAt) <= Date.parse(data.now)
  const late = open && Date.parse(item.endAt) < Date.parse(data.now)
  const next = dayOf(item.startAt) > data.today
  return {
    open, late,
    label: item.checkedOutAt ? 'Đã trả phòng' : late ? 'Quá giờ trả' : open ? 'Đang ở' :
      overdue ? 'Không nhận phòng' : next ? 'Chưa đến ngày' : 'Chờ nhận phòng',
    action: open ? 'Trả phòng' : !item.checkedOutAt && !overdue && !next ? 'Nhận phòng' : null,
    filters: { all: true, in: dayOf(item.startAt) === data.date, out: dayOf(item.endAt) === data.date, open, late },
  }
}

export default function StaySchedulePage() {
  const [day, setDay] = useState('')
  const [filter, setFilter] = useState<Filter>('all')
  const [data, setData] = useState<Schedule>()
  const [error, setError] = useState('')
  const [updated, setUpdated] = useState(0)
  const [current, setCurrent] = useState<StayItem>()
  const [success, setSuccess] = useState('')
  const today = data?.today ?? hotelToday()
  const selected = day || today
  const refresh = () => setUpdated(n => n + 1)
  useEffect(() => {
    const controller = new AbortController()
    checkInApi.schedule(day, controller.signal).then(result => {
      if (!controller.signal.aborted) { setData(result); setError('') }
    }).catch(reason => { if (!controller.signal.aborted) setError(errorMessage(reason)) })
    return () => controller.abort()
  }, [day, updated])
  useEffect(() => {
    window.addEventListener('focus', refresh)
    const timer = window.setInterval(refresh, 60000)
    return () => { window.removeEventListener('focus', refresh); window.clearInterval(timer) }
  }, [])

  function choose(value: string) {
    if (!validDate(value)) return
    setDay(value)
    setError('')
    setSuccess('')
    setFilter('all')
  }
  const rows = data?.date === selected ? data.items.map(item => ({ item, ...summary(item, data) })) : null
  const shown = rows?.filter(row => row.filters[filter])
  return <div className="desk-page">
    <PageHeader eyebrow="LỄ TÂN" title="Lịch nhận & trả phòng" description="Theo dõi khách đến, khách đi và phòng chưa bàn giao theo giờ Việt Nam."
      action={<LinkButton to="/staff/quick-check-in"><Icon name="qr" />Quét QR</LinkButton>} />
    <Card className="desk-calendar">
      <div className="desk-toolbar">
        <input type="date" aria-label="Ngày xem lịch" value={selected} onChange={e => choose(e.target.value)} />
        <Button variant="secondary" onClick={() => choose(today)}>Hôm nay</Button>
        <Button variant="ghost" aria-label="Tải lại lịch" onClick={refresh}><Icon name="refresh" size={18} /></Button>
      </div>
      <div className="desk-week" aria-label="Chọn ngày">
        <button className="icon-button" aria-label="Tuần trước" onClick={() => choose(addDays(selected, -7))}><Icon name="chevron" /></button>
        {[-3,-2,-1,0,1,2,3].map(offset => {
          const value = addDays(selected, offset)
          return <button type="button" key={value} aria-label={displayDate(value)} aria-pressed={value === selected}
            onClick={() => choose(value)}>
            <span>{weekday.format(new Date(value))}</span>
            <strong>{value.slice(8)}</strong>
          </button>
        })}
        <button className="icon-button" aria-label="Tuần sau" onClick={() => choose(addDays(selected, 7))}><Icon name="chevron" /></button>
      </div>
    </Card>
    {success && <Alert tone="success">{success}</Alert>}
    {error ? <Alert>{error} <Button variant="ghost" onClick={refresh}>Thử lại</Button></Alert> : !rows ?
      <Card><Skeleton lines={6} /></Card> : <>
        <div className="desk-filters">{(Object.keys(filters) as Filter[]).map(key =>
          <button key={key} type="button" aria-pressed={filter === key} onClick={() => setFilter(key)}>
            {filters[key]} <strong>{rows.filter(row => row.filters[key]).length}</strong>
          </button>)}</div>
        {shown?.length ? shown.map(({ item, label, late, open, action }) =>
          <Card key={item.bookingCode} className={'desk-row' + (late ? ' is-late' : '')}>
            <div className="desk-room"><strong>Phòng {item.roomNumber}</strong><small>{item.roomTypeName}</small></div>
            <div><strong>{item.customerName}</strong><small>{item.bookingCode}</small>
              <Badge tone={late ? 'danger' : open ? 'success' : action ? 'warning' : 'neutral'}>{label}</Badge></div>
            <div><small>Nhận phòng dự kiến</small><strong>{formatDateTime(item.startAt)}</strong>
              {item.checkedInAt && <small>Đã nhận {formatDateTime(item.checkedInAt)} · {item.checkedInBy}</small>}
              {item.earlyReason && <p>Nhận sớm · {item.earlyReason}</p>}</div>
            <div><small>Trả phòng dự kiến</small><strong>{formatDateTime(item.endAt)}</strong>
              {item.checkedOutAt && <small>Đã trả {formatDateTime(item.checkedOutAt)} · {item.checkedOutBy}</small>}
              {item.lateReason && <p>Trả trễ · {item.lateReason}</p>}</div>
            {action && <Button variant={open ? 'secondary' : 'primary'} onClick={() => { setCurrent(item); setSuccess('') }}>{action}</Button>}
          </Card>) : <Card><p className="muted">Không có kỳ nghỉ phù hợp vào ngày {displayDate(selected)}.</p></Card>}
      </>}
    {current && <StayDialog item={current} close={message => {
      setCurrent(undefined)
      if (message) setSuccess(message)
      refresh()
    }} />}
  </div>
}

function StayDialog({ item, close }: { item: StayItem; close: (message?: string) => void }) {
  const [detail, setDetail] = useState<Arrival>()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const pending = useRef(false)
  const departure = !!item.checkedInAt
  const action = departure ? 'Trả phòng' : 'Nhận phòng'
  const bookingCode = item.bookingCode
  const expected = detail && (departure ? detail.state === 'CHECKED_IN' : ['READY', 'EARLY'].includes(detail.state))
  useEffect(() => {
    let active = true
    checkInApi.lookup({ bookingCode }).then(data => { if (active) setDetail(data) })
      .catch(reason => { if (active) setError(errorMessage(reason)) })
    return () => { active = false }
  }, [bookingCode])

  async function confirm(reason?: string) {
    if (!expected || pending.current) return
    pending.current = true
    setBusy(true)
    setError('')
    try {
      if (departure) await checkInApi.checkOut(bookingCode, reason)
      else await checkInApi.confirm({ bookingCode, reason })
      close(action + ' thành công · Phòng ' + item.roomNumber + ' · ' + bookingCode)
    } catch (failure) {
      setError(errorMessage(failure))
      setDetail(await checkInApi.lookup({ bookingCode }).catch(() => undefined))
    } finally {
      pending.current = false
      setBusy(false)
    }
  }

  return <Dialog open title={action + ' · ' + item.roomNumber} onClose={() => { if (!busy) close() }} className="desk-dialog">
    <p><strong>{item.customerName}</strong> · {bookingCode}</p>
    <p className="muted small">{formatDateTime(item.startAt)} – {formatDateTime(item.endAt)}</p>
    {error && <Alert>{error}</Alert>}
    {!detail && !error && <Skeleton lines={3} />}
    {detail && <Alert tone={!expected || detail.late || detail.state === 'EARLY' ? 'warning' : 'neutral'}>
      {!expected ? arrivalLabels[detail.state] : detail.late ? 'Khách trả phòng sau giờ dự kiến.' :
        departure ? 'Xác nhận khách đã rời phòng và bàn giao chìa khóa.' :
          detail.state === 'EARLY' ? 'Khách nhận phòng trước giờ dự kiến.' : 'Đã thanh toán. Hãy đối chiếu giấy tờ của khách.'}
    </Alert>}
    <div className="quick-actions">
      {detail && expected && <DeskAction detail={detail} busy={busy} onConfirm={confirm} />}
      <Button variant="secondary" disabled={busy} onClick={() => close()}>Đóng</Button>
    </div>
  </Dialog>
}
