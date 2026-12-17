import { useEffect, useRef, useState } from 'react'
import { Alert, Badge, Button, Card, Dialog, LinkButton, PageHeader, Skeleton } from '../../shared/ui'
import { Icon } from '../../shared/ui/Icon'
import { errorMessage } from '../../shared/api/client'
import { formatDateTime } from '../booking/types'
import { useHotelCode } from '../rooms/hotelView'
import { addDays, displayDate, hotelToday, validDate } from '../rooms/search'
import { arrivalLabels, earlyDuration } from './arrivalState'
import { checkInApi } from './checkInApi'
import type { Arrival, Schedule, StayItem } from './checkInApi'
import { DeskAction } from './DeskAction'
import { OverdueBanner } from './OverdueBanner'
import './quickCheckIn.css'
import './staySchedule.css'

const filters = { all: 'Tất cả', in: 'Lịch đến', out: 'Lịch đi', open: 'Đang ở', late: 'Quá giờ trả' }
type Filter = keyof typeof filters
const dayOf = (iso: string) => hotelToday(new Date(iso))
const weekday = new Intl.DateTimeFormat('vi-VN', { weekday: 'short', timeZone: 'UTC' })
const time = new Intl.DateTimeFormat('vi-VN', { hour: '2-digit', minute: '2-digit', timeZone: 'Asia/Ho_Chi_Minh' })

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
    filters: {
      all: true, open, late,
      in: dayOf(item.startAt) === data.date || (!!item.checkedInAt && dayOf(item.checkedInAt) === data.date),
      out: dayOf(item.endAt) === data.date || (!!item.checkedOutAt && dayOf(item.checkedOutAt) === data.date),
    },
  }
}

export default function StaySchedulePage() {
  const hotelCode = useHotelCode()
  const [day, setDay] = useState('')
  const [filter, setFilter] = useState<Filter | 'day'>('day')
  const [data, setData] = useState<Schedule>()
  const [error, setError] = useState('')
  const [updated, setUpdated] = useState(0)
  const [current, setCurrent] = useState<StayItem>()
  const [reporting, setReporting] = useState<StayItem>()
  const [success, setSuccess] = useState('')
  const today = data?.today ?? hotelToday()
  const selected = day || today
  const refresh = () => setUpdated(n => n + 1)
  useEffect(() => {
    const controller = new AbortController()
    checkInApi.schedule(day, controller.signal, hotelCode).then(result => {
      if (!controller.signal.aborted) { setData(result); setError('') }
    }).catch(reason => { if (!controller.signal.aborted) setError(errorMessage(reason)) })
    return () => controller.abort()
  }, [day, updated, hotelCode])
  useEffect(() => {
    window.addEventListener('focus', refresh)
    function resume() { if (document.visibilityState === 'visible') refresh() }
    document.addEventListener('visibilitychange', resume)
    const timer = window.setInterval(refresh, 30000)
    return () => {
      window.removeEventListener('focus', refresh)
      document.removeEventListener('visibilitychange', resume)
      window.clearInterval(timer)
    }
  }, [])

  function choose(value: string) {
    if (!validDate(value)) return
    setDay(value === today ? '' : value)
    setError('')
    setSuccess('')
    setFilter('day')
    refresh()
  }
  function close(message?: string) {
    setCurrent(undefined)
    setReporting(undefined)
    if (message) setSuccess(message)
    refresh()
  }
  const rows = data?.date === selected ? data.items.map(item => ({ item, ...summary(item, data) })) : null
  const shown = rows?.filter(row => filter !== 'day' && row.filters[filter])
  const urgent = rows?.filter(row => row.item.needsDelayReport) ?? []
  const arrivals = rows?.filter(row => row.filters.in)
    .sort((a, b) => Date.parse(a.item.startAt) - Date.parse(b.item.startAt)) ?? []
  const departures = rows?.filter(row => row.filters.out || (selected === today && row.late))
    .sort((a, b) => Number(b.item.needsDelayReport) - Number(a.item.needsDelayReport)
      || Date.parse(a.item.endAt) - Date.parse(b.item.endAt)) ?? []

  function renderStay({ item, label, late, open, action }: ReturnType<typeof summary> & { item: StayItem },
    slot?: 'in' | 'out') {
    const scheduled = slot === 'in' ? item.startAt : item.endAt
    const actual = slot === 'in' ? item.checkedInAt : item.checkedOutAt
    const minutes = late && data ? Math.floor((Date.parse(data.now) - Date.parse(item.endAt)) / 60000) : 0
    return <Card key={item.bookingCode} className={'desk-row' + (late ? ' is-late' : '')}>
      <div className="desk-room">
        {slot && <time dateTime={scheduled}>{dayOf(scheduled) === selected
          ? time.format(new Date(scheduled)) : formatDateTime(scheduled)}</time>}
        <strong>Phòng {item.roomNumber}</strong><small>{item.roomTypeName}</small>
      </div>
      <div><strong>{item.customerName}</strong><small>{item.bookingCode}</small>
        <Badge tone={late ? 'danger' : open ? 'success' : action ? 'warning' : 'neutral'}>{label}</Badge>
        {slot && actual && <small>{slot === 'in' ? 'Đã nhận' : 'Đã trả'} {formatDateTime(actual)}</small>}
        {late && <small>Trễ {minutes ? minutes + ' phút' : 'dưới 1 phút'}</small>}
      </div>
      {!slot && <>
        <div><small>Nhận phòng dự kiến</small><strong>{formatDateTime(item.startAt)}</strong>
          {item.checkedInAt && <small>Đã nhận {formatDateTime(item.checkedInAt)} · {item.checkedInBy}</small>}
          {item.earlyReason && item.checkedInAt && <p>Nhận sớm {earlyDuration(item.startAt, item.checkedInAt)} · {item.earlyReason}</p>}</div>
        <div><small>Trả phòng dự kiến</small><strong>{formatDateTime(item.endAt)}</strong>
          {item.checkedOutAt && <small>Đã trả {formatDateTime(item.checkedOutAt)} · {item.checkedOutBy}</small>}</div>
      </>}
      {action && <div className="desk-row-actions">
        <Button variant={open && !item.needsDelayReport ? 'secondary' : 'primary'} onClick={() => { setCurrent(item); setSuccess('') }}>{action}</Button>
        {item.needsDelayReport && <Button variant="secondary" onClick={() => { setReporting(item); setSuccess('') }}>Giải trình</Button>}
      </div>}
      {item.delayReport && <div className="desk-note">
        <small>Đã giải trình · {item.delayReport.reportedBy} · {formatDateTime(item.delayReport.reportedAt)}</small>
        <p>{item.delayReport.reason}</p>
      </div>}
      {item.lateReason && <p className="desk-note">Trả trễ · {item.lateReason}</p>}
    </Card>
  }

  function agenda(slot: 'in' | 'out', entries: typeof arrivals) {
    return <section>
      <h2>{slot === 'in' ? 'Nhận phòng' : 'Trả phòng'} <span>{entries.length}</span></h2>
      {entries.length ? entries.map(row => renderStay(row, slot)) :
        <p className="muted">Không có lịch {slot === 'in' ? 'nhận' : 'trả'} phòng.</p>}
    </section>
  }
  return <div className="desk-page">
    <PageHeader eyebrow="LỄ TÂN" title="Lịch nhận & trả phòng" description="Theo dõi khách đến, khách đi và phòng chưa bàn giao theo giờ Việt Nam."
      action={<LinkButton to="/staff/quick-check-in"><Icon name="qr" />Quét QR</LinkButton>} />
    {selected !== today && <OverdueBanner onToday={() => choose(today)} />}
    {selected === today && urgent.length > 0 && <div className="desk-reminder" role="alert">
      <div><strong>{urgent.length} phòng quá giờ trả hơn 1 tiếng</strong>
        <span>Phòng {urgent.map(row => row.item.roomNumber).join(', ')} · Hãy trả phòng hoặc ghi giải trình.</span>
      </div>
      <button type="button" onClick={() => setFilter('late')}>Xem phòng quá giờ</button>
    </div>}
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
        <div className="desk-filters">
          <button type="button" aria-pressed={filter === 'day'} onClick={() => setFilter('day')}>Trong ngày</button>
          {(Object.keys(filters) as Filter[]).map(key =>
          <button key={key} type="button" aria-pressed={filter === key} onClick={() => setFilter(key)}>
            {filters[key]} <strong>{rows.filter(row => row.filters[key]).length}</strong>
          </button>)}</div>
        {filter === 'day' && rows.length > 0 ? <div className="desk-agenda" aria-label="Lịch trong ngày">
          {agenda('in', arrivals)}
          {agenda('out', departures)}
        </div> : shown?.length ? shown.map(row => renderStay(row)) :
          <Card><p className="muted">Không có kỳ nghỉ phù hợp vào ngày {displayDate(selected)}.</p></Card>}
      </>}
    {current && <StayDialog item={current} close={close} />}
    {reporting && <DelayDialog item={reporting} close={close} />}
  </div>
}

function DelayDialog({ item, close }: { item: StayItem; close: (message?: string) => void }) {
  const [reason, setReason] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const pending = useRef(false)
  async function save() {
    if (!reason.trim() || pending.current) return
    pending.current = true
    setBusy(true)
    try {
      await checkInApi.reportDelay(item.bookingCode, reason.trim())
      close('Đã lưu giải trình · Phòng ' + item.roomNumber + ' vẫn đang có khách.')
    } catch (e) {
      setError(errorMessage(e))
    } finally { pending.current = false; setBusy(false) }
  }
  return <Dialog open title={'Giải trình · Phòng ' + item.roomNumber} onClose={() => { if (!busy) close() }} className="desk-dialog">
    <p>{item.bookingCode} · Hẹn trả {formatDateTime(item.endAt)}</p>
    <p className="muted">Giải trình được lưu cho ca sau. Phòng vẫn có khách cho đến khi lễ tân xác nhận trả phòng.</p>
    {error && <Alert>{error}</Alert>}
    <div className="quick-actions">
      <label className="field desk-reason">Lý do chưa trả phòng (bắt buộc)
        <textarea rows={4} required maxLength={500} disabled={busy} value={reason} onChange={e => setReason(e.target.value)} />
      </label>
      <Button busy={busy} disabled={!reason.trim()} onClick={save}>Lưu giải trình</Button>
      <Button variant="secondary" disabled={busy} onClick={() => close()}>Đóng</Button>
    </div>
  </Dialog>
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

  async function confirm(reason?: string, earlyReasonCode?: string) {
    if (!expected || pending.current) return
    pending.current = true
    setBusy(true)
    setError('')
    try {
      if (departure) await checkInApi.checkOut(bookingCode, reason)
      else await checkInApi.confirm({ bookingCode, reason, earlyReasonCode })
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
      {departure && <LinkButton variant="secondary" to={'/staff/services?bookingCode=' + bookingCode}>Xem sổ chi phí</LinkButton>}
      {detail?.state === 'CLEANING' && <LinkButton to="/staff/housekeeping">Dọn phòng</LinkButton>}
      {detail && expected && <DeskAction detail={detail} busy={busy} onConfirm={confirm} />}
      <Button variant="secondary" disabled={busy} onClick={() => close()}>Đóng</Button>
    </div>
  </Dialog>
}
