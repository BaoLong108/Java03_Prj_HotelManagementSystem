import { useEffect, useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router-dom'
import { apiRequest, errorMessage } from '../../shared/api/client'
import { Alert, Badge, Button, Card, EmptyState, Field, LinkButton, LoadingState, PageHeader, Select } from '../../shared/ui'
import { formatDateTime } from '../booking/types'
import { earlyDuration, earlyReasons } from '../checkin/arrivalState'
import { useHotelCode } from './hotelView'
import './roomUsage.css'

type Usage = {
  bookingId: number; bookingCode: string; customerId: number; customerName: string
  physicalRoomId: number; roomNumber: string; roomType: string
  startAt: string; endAt: string; checkedInAt: string; checkedInBy: number; arrivalStaff: string
  source: 'QR' | 'MANUAL'; type: 'NORMAL' | 'EARLY'
  earlyReasonCode?: keyof typeof earlyReasons | 'LEGACY'; explanation?: string
  checkedOutAt?: string; checkedOutBy?: number; departureStaff?: string; lateReason?: string
  status: 'IN_HOUSE' | 'CHECKED_OUT'
}
type UsagePage = { items: Usage[]; page: number; hasNext: boolean }

export default function RoomUsageHistoryPage() {
  const [filters, setFilters] = useSearchParams()
  const hotelCode = useHotelCode()
  const query = new URLSearchParams(filters)
  query.delete('scope')
  query.delete('hotel')
  if (hotelCode) query.set('hotelCode', hotelCode)
  const [revision, setRevision] = useState(0)
  const [expanded, setExpanded] = useState(false)
  const filterCount = [...filters.keys()].filter(key => !['page', 'hotel', 'scope'].includes(key)).length
  const value = (key: string) => filters.get(key) ?? ''
  function apply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const next = new URLSearchParams()
    new FormData(event.currentTarget).forEach((entry, key) => {
      if (typeof entry === 'string' && entry.trim()) next.set(key, entry.trim())
    })
    setFilters(next)
    setRevision(v => v + 1)
    setExpanded(false)
  }
  function goTo(page: number) {
    const next = new URLSearchParams(filters)
    next.set('page', String(page))
    setFilters(next)
    window.scrollTo(0, 0)
  }
  return <div className="usage-history">
    <PageHeader eyebrow="Nhật ký lễ tân" title="Lịch sử sử dụng phòng"
      description="Tra cứu lượt nhận và trả phòng thực tế theo giờ Việt Nam. Nhật ký chỉ cho phép xem."
      action={<LinkButton variant="secondary" to="/admin/rooms">Danh mục phòng</LinkButton>} />
    <Card>
      <Button className="usage-toggle" variant="secondary" aria-expanded={expanded} aria-controls="usage-filters"
        onClick={() => setExpanded(!expanded)}>
        {expanded ? 'Thu gọn bộ lọc' : 'Lọc lịch sử'}{filterCount > 0 && ' (' + filterCount + ')'}
      </Button>
      <form id="usage-filters" key={filters.toString() + '/' + revision} className="usage-filters" onSubmit={apply}>
        {value('roomId') ? <Field label="ID phòng vật lý" name="roomId" readOnly value={value('roomId')} />
          : <Field label="Số phòng" name="room" defaultValue={value('room')} placeholder="VD 101" />}
        <Field label="Khách hàng" name="customer" defaultValue={value('customer')} placeholder="Tên hoặc ID" />
        <Field label="Đặt phòng" name="booking" defaultValue={value('booking')} placeholder="Mã hoặc ID" />
        <Field label="Nhân viên nhận hoặc trả" name="employee" defaultValue={value('employee')} placeholder="Tên hoặc ID" />
        <Field label="Ngày lưu trú" name="date" type="date" defaultValue={value('date')} />
        <Select label="Loại nhận phòng" name="type" defaultValue={value('type')}>
          <option value="">Tất cả</option><option value="EARLY">Nhận sớm</option><option value="NORMAL">Thông thường</option>
        </Select>
        <Select label="Trạng thái" name="status" defaultValue={value('status')}>
          <option value="">Tất cả</option><option value="IN_HOUSE">Đang lưu trú</option><option value="CHECKED_OUT">Đã trả phòng</option>
        </Select>
        <div className="button-row">
          <Button type="submit">Tra cứu</Button>
          <Button variant="ghost" onClick={() => { setFilters({}); setRevision(v => v + 1) }}>Xóa lọc</Button>
        </div>
      </form>
    </Card>
    <UsageList key={filters.toString() + '/' + revision} query={query.toString()} goTo={goTo} />
  </div>
}

function UsageList({ query, goTo }: { query: string; goTo: (page: number) => void }) {
  const [data, setData] = useState<UsagePage>()
  const [error, setError] = useState('')
  useEffect(() => {
    const controller = new AbortController()
    const { signal } = controller
    apiRequest<UsagePage>('/api/v1/admin/rooms/usage-history?' + query, { signal })
      .then(setData).catch(e => { if (!signal.aborted) setError(errorMessage(e)) })
    return () => controller.abort()
  }, [query])
  if (error) return <Alert>{error}</Alert>
  if (!data) return <LoadingState />
  return <>
    {data.items.length === 0 && <EmptyState title="Chưa có lượt lưu trú phù hợp"
      description="Nhật ký bắt đầu khi khách nhận phòng. Hãy kiểm tra mã đặt phòng hoặc xóa bộ lọc." />}
    {data.items.map(item => <StayTimeline key={item.bookingId} stay={item} />)}
    {(data.page > 0 || data.hasNext) && <div className="button-row">
      <Button variant="secondary" disabled={!data.page} onClick={() => goTo(data.page - 1)}>Trang trước</Button>
      Trang {data.page + 1}
      <Button variant="secondary" disabled={!data.hasNext} onClick={() => goTo(data.page + 1)}>Trang sau</Button>
    </div>}
  </>
}

function StayTimeline({ stay }: { stay: Usage }) {
  const early = stay.type === 'EARLY'
  const open = stay.status === 'IN_HOUSE'
  const reason = stay.earlyReasonCode && stay.earlyReasonCode !== 'LEGACY'
    ? earlyReasons[stay.earlyReasonCode] : 'Chưa phân loại (dữ liệu cũ)'
  return <Card className="usage-entry">
    <div className="usage-head">
      <div><h2>Phòng {stay.roomNumber}</h2><span className="muted">{stay.roomType} · ID {stay.physicalRoomId}</span></div>
      <div><strong>{stay.customerName} · #{stay.customerId}</strong>
        <div className="muted">{stay.bookingCode} · #{stay.bookingId}</div></div>
      <div className="button-row">
        <Badge tone={early ? 'warning' : 'neutral'}>{early ? 'Nhận sớm ' + earlyDuration(stay.startAt, stay.checkedInAt) : 'Thông thường'}</Badge>
        <Badge tone={open ? 'success' : 'neutral'}>{open ? 'Đang lưu trú' : 'Đã trả phòng'}</Badge>
      </div>
    </div>
    <ol className="usage-timeline">
      <li>
        <strong>Nhận phòng · {stay.source === 'QR' ? 'Quét QR' : 'Nhập mã'}</strong>
        <span className="muted">Dự kiến · {formatDateTime(stay.startAt)}</span>
        <span>Thực nhận · {formatDateTime(stay.checkedInAt)}</span>
        <span>Nhân viên · {stay.arrivalStaff} (#{stay.checkedInBy})</span>
        {early && <div className="usage-note"><strong>{reason}</strong><div>{stay.explanation || 'Chưa ghi giải trình'}</div></div>}
      </li>
      <li className={open ? 'usage-pending' : ''}>
        <strong>Trả phòng</strong>
        <span className="muted">Dự kiến · {formatDateTime(stay.endAt)}</span>
        {open ? <span>Chưa trả phòng</span> : <>
          <span>Thực trả · {formatDateTime(stay.checkedOutAt)}</span>
          <span>Nhân viên · {stay.departureStaff} (#{stay.checkedOutBy})</span>
          {stay.lateReason && <div className="usage-note"><strong>Lý do trả trễ</strong><div>{stay.lateReason}</div></div>}
        </>}
      </li>
    </ol>
  </Card>
}
