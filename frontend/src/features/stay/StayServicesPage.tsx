import { useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { Alert, Badge, Button, Card, ConfirmDialog, Dialog, EmptyState, Field, LinkButton, PageHeader, Skeleton } from '../../shared/ui'
import { useHotelCode } from '../rooms/hotelView'
import { useAuth } from '../auth/AuthProvider'
import { paymentNavigation } from '../booking/VnpayPayment'
import { formatDateTime, formatVnd } from '../booking/types'
import { ServiceMenu } from './ServiceMenu'
import { create, useStayResource } from './useStayResource'
import './stay.css'

type DeskStay = { bookingCode: string; roomNumber: string; customer: string; waiting: number; balance: number }
const states = { REQUESTED: 'Chờ tiếp nhận', PREPARING: 'Đang phục vụ', DELIVERED: 'Đã phục vụ', CANCELLED: 'Đã hủy' }
type Line = { id: number; category: string; title: string; quantity: number; unitPrice: number; note: string
  status: keyof typeof states; createdAt: string; paymentId: number | null }
const receiptLabels = { RESOLVED: 'Đã đối soát', PENDING: 'Chờ xác nhận', SUCCEEDED: 'Đã thu', FAILED: 'Không thành công', REVIEW_REQUIRED: 'Cần đối soát' }
type Receipt = { id: number; reference: string; method: string; amount: number; status: keyof typeof receiptLabels; createdAt: string; expiresAt: string | null; receivedAt: string | null }
type Folio = { open: boolean; lines: Line[]; receipts: Receipt[]; roomPaid: number; serviceTotal: number
  buffetPaid?: number; balance: number; outstandingOrders: boolean; paymentPending: boolean }
const ops = '/api/v1/staff/operations'

export function DeskServicesPage() {
  const hotelCode = useHotelCode()
  const [params] = useSearchParams()
  const code = params.get('bookingCode')
  const [filter, setFilter] = useState('')
  const { data, error, refresh } = useStayResource<DeskStay[]>(hotelCode ? ops + '?hotelCode=' + hotelCode : ops, 10000)
  const items = data?.filter(row => [row.customer, row.bookingCode, row.roomNumber].some(v => v.toLowerCase().includes(filter.trim().toLowerCase())))
  const current = data?.find(row => row.bookingCode === code)
  return <div className="stay-stack">
    <PageHeader eyebrow="Lễ tân" title="Dịch vụ & chi phí" description="Tiếp nhận yêu cầu, ghi nhận minibar và thu phí theo từng kỳ nghỉ."
      action={<Button variant="secondary" onClick={refresh}>Tải lại danh sách</Button>} />
    {error && <Alert>{error}</Alert>}
    <div className="stay-desk">
      <div className="stay-stack">
        <Field label="Khách đang ở" placeholder="Phòng, mã đặt phòng, tên khách" value={filter} onChange={e => setFilter(e.target.value)} />
        {!data && !error && <Skeleton lines={3} />}
        {items && !items.length && <p className="muted">Không có khách phù hợp.</p>}
        <div className="stay-picker">{items?.map(item => <Link className="stay-choice" key={item.bookingCode}
          aria-current={code === item.bookingCode ? 'page' : undefined} to={'/staff/services?bookingCode=' + encodeURIComponent(item.bookingCode)}>
          <div className="stay-row"><strong>Phòng {item.roomNumber}</strong>{item.waiting > 0 && <Badge tone="warning">{item.waiting} yêu cầu</Badge>}</div>
          <span>{item.customer}</span><small>{item.bookingCode} · {formatVnd(item.balance)}</small>
        </Link>)}</div>
      </div>
      {code ? <div className="stay-stack">
        <div className="stay-row"><h2>{current ? 'Phòng ' + current.roomNumber + ' · ' + current.customer : 'Chi tiết kỳ nghỉ'}</h2><span>{code}</span></div>
        <StayFolio key={code} code={code} desk onUpdate={refresh} />
        <LinkButton to="/staff/stays" variant="secondary">Mở lịch nhận và trả phòng</LinkButton>
      </div> : <Card><EmptyState title="Chọn phòng để phục vụ" description="Phòng có yêu cầu mới được xếp trước. Danh sách tự cập nhật mỗi 10 giây." /></Card>}
    </div>
  </div>
}

export function GuestServicesPage() {
  const { bookingCode = '' } = useParams()
  const [params] = useSearchParams()
  return <div className="stay-stack">
    <PageHeader title="Dịch vụ tại phòng" eyebrow="Kỳ nghỉ của tôi" description={'Mã đặt phòng ' + bookingCode}
      action={<LinkButton to={'/my-bookings/' + bookingCode} variant="secondary">Chi tiết kỳ nghỉ</LinkButton>} />
    <StayFolio key={bookingCode} code={bookingCode} returning={params.get('return')} />
  </div>
}

type Action = { title: string; detail: string; url: string; body?: unknown }
function StayFolio({ code, desk, onUpdate, returning }: { code: string; desk?: boolean; onUpdate?: () => void; returning?: string | null }) {
  const { user } = useAuth()
  const root = desk ? ops + '/' + encodeURIComponent(code) : '/api/v1/bookings/' + encodeURIComponent(code) + '/folio'
  const { data, error, run, refresh, clearError, busy } = useStayResource<Folio>(desk ? root + '/folio' : root, 7000)
  const [confirm, setConfirm] = useState<Action>()
  const [extra, setExtra] = useState('')
  const [message, setMessage] = useState('')
  if (!data) return error ? <Alert>{error} <Button onClick={refresh}>Thử lại</Button></Alert> : <Skeleton lines={5} />
  const frozen = !data.open || data.paymentPending
  const bill = { lineIds: data.lines.filter(line => line.status === 'DELIVERED' && line.paymentId == null).map(line => line.id), amount: data.balance }
  const pending = data.receipts.find(item => item.status === 'PENDING')
  const review = data.receipts.some(item => item.status === 'REVIEW_REQUIRED')
  const serviceReceipt = data.receipts.find(item => item.reference === returning)
  async function change(url: string, body?: unknown) {
    setMessage('')
    if (await run(() => create(url, body))) {
      setExtra('')
      setMessage('Đã cập nhật sổ chi phí.')
      onUpdate?.()
    }
  }
  function update(line: Line, action: string) {
    const url = root + '/orders/' + line.id + '/' + action
    if (action === 'accept') void change(url)
    else setConfirm({ title: action === 'void' ? 'Hủy khoản nhập tại quầy?' : action === 'cancel' ? 'Hủy yêu cầu?' : 'Xác nhận đã phục vụ?',
      detail: line.title + ' × ' + line.quantity + ' · ' + formatVnd(line.quantity * line.unitPrice), url })
  }
  const pay = () => run(async () => {
    const result = await create<{ paymentUrl: string }>(root + '/vnpay', bill)
    paymentNavigation.redirect(result.paymentUrl)
  })
  return <div className={!desk && data.open ? 'stay-columns' + (returning ? ' stay-return' : '') : 'stay-stack'}>
    {!desk && data.open && <div className="stay-stack">
      <Button className="stay-jump" variant="secondary" onClick={() => document.querySelector('.stay-bill')?.scrollIntoView({ block: 'start' })}>
        Xem sổ chi phí · {formatVnd(data.balance)}
      </Button>
      <ServiceMenu path={root} disabled={frozen} onOrder={refresh} />
    </div>}
    <Card className="stay-stack stay-bill">
      <div className="stay-row"><h2>Sổ chi phí</h2><Button variant="ghost" onClick={refresh}>Cập nhật</Button></div>
      {error && !extra && <Alert>{error}</Alert>}
      {!error && message && <Alert tone="success">{message}</Alert>}
      {!data.open && <Badge>Đã trả phòng</Badge>}
      {returning && serviceReceipt && <Alert tone={serviceReceipt.status === 'SUCCEEDED' ? 'success' : 'warning'}>
        VNPay dịch vụ · {receiptLabels[serviceReceipt.status]} · {formatVnd(serviceReceipt.amount)}
      </Alert>}
      {desk && !frozen && <Button variant="secondary" onClick={() => { clearError(); setExtra(crypto.randomUUID()) }}>Thêm minibar hoặc phụ thu</Button>}
      {!data.lines.length && <p className="muted">Chưa phát sinh dịch vụ trong kỳ nghỉ.</p>}
      {data.lines.map(line => <article className="stay-line" key={line.id}>
        <div className="stay-row"><strong>{line.title} × {line.quantity}</strong><span>{formatVnd(line.unitPrice * line.quantity)}</span></div>
        <div className="stay-row"><small>{formatDateTime(line.createdAt)}</small>
          <Badge tone={line.paymentId ? 'success' : line.status === 'REQUESTED' ? 'warning' : 'neutral'}>{line.paymentId ? 'Đã thanh toán' : states[line.status]}</Badge></div>
        {desk && !frozen && !line.paymentId && line.status === 'DELIVERED' && ['EXTRA', 'MINIBAR'].includes(line.category) &&
          <Button variant="ghost" disabled={busy} onClick={() => update(line, 'void')}>Hủy khoản nhập sai</Button>}
        {line.note && <p className="small">{line.note}</p>}
        {!frozen && (line.status === 'REQUESTED' || (desk && line.status === 'PREPARING')) && <div className="stay-tools">
          {desk && (line.status === 'REQUESTED' ? <Button disabled={busy} onClick={() => update(line, 'accept')}>Tiếp nhận</Button> :
            <Button disabled={busy} onClick={() => update(line, 'deliver')}>Đã phục vụ</Button>)}
          <Button disabled={busy} variant="ghost" onClick={() => update(line, 'cancel')}>Hủy yêu cầu</Button>
        </div>}
      </article>)}
      <div className="stay-totals">
        <div className="stay-row"><span>Tiền phòng đã trả</span><span>{formatVnd(data.roomPaid)}</span></div>
        {!!data.buffetPaid && <div className="stay-row"><span>Buffet sáng đã trả khi đặt phòng</span><span>{formatVnd(data.buffetPaid)}</span></div>}
        <div className="stay-row"><span>Dịch vụ đã hoàn tất</span><span>{formatVnd(data.serviceTotal)}</span></div>
        <div className="stay-row"><span>Đã thu dịch vụ</span><span>{formatVnd(data.serviceTotal - data.balance)}</span></div>
        <div className="stay-row"><strong>Còn phải thu</strong><strong>{formatVnd(data.balance)}</strong></div>
      </div>
      {data.outstandingOrders && <Alert tone="neutral">Cần xử lý hết yêu cầu trước khi thanh toán hoặc trả phòng.</Alert>}
      {review && <Alert tone="warning">Có khoản thu cần Admin đối soát. Vui lòng không thanh toán lại.</Alert>}
      {review && desk && user?.roles.includes('ADMIN') && <LinkButton to="/admin/payment-reconciliation">Đến trang đối soát</LinkButton>}
      {pending && <Alert tone="warning">Đang chờ xác nhận từ VNPay. Hạn thanh toán {formatDateTime(pending.expiresAt)}. Không thu thêm tại quầy.</Alert>}
      {pending && desk && user?.roles.includes('ADMIN') && pending.expiresAt && new Date(pending.expiresAt) <= new Date() &&
        <Button variant="secondary" onClick={() => setConfirm({ title: 'Đã xác minh khách chưa bị trừ tiền?',
          detail: 'Chỉ mở lại thu phí sau khi kiểm tra giao dịch thất bại trên cổng VNPay. Thao tác được ghi lại.',
          url: '/api/v1/admin/folio/' + code + '/' + pending.id + '/release' })}>Đã đối soát, chưa thu tiền</Button>}
      {data.open && !data.outstandingOrders && !review && data.balance > 0 && (desk
        ? !pending && <Button disabled={busy} onClick={() => setConfirm({ title: 'Xác nhận đã nhận ' + formatVnd(bill.amount) + '?',
          detail: 'Chỉ xác nhận sau khi đã nhận đủ tiền dịch vụ tại quầy cho ' + code + '.', url: root + '/cash', body: bill })}>Ghi nhận đã thu tại quầy</Button>
        : <><Button busy={busy} onClick={() => void pay()}>{pending ? 'Tiếp tục giao dịch VNPay' : 'Thanh toán dịch vụ qua VNPay'}</Button>
          {!pending && <span className="small muted">Bạn cũng có thể thanh toán tại quầy khi trả phòng.</span>}</>)}
      {data.receipts.length > 0 && <details><summary>Lịch sử thu phí ({data.receipts.length})</summary>
        {data.receipts.map(item => <div className="stay-line" key={item.id}>
          <div className="stay-row"><span>{item.method === 'CASH' ? 'Tại quầy' : 'VNPay'} · {receiptLabels[item.status]}</span><strong>{formatVnd(item.amount)}</strong></div>
          {desk && item.method === 'VNPAY' && <small>Mã tham chiếu · {item.reference}</small>}
          <small>{formatDateTime(item.receivedAt ?? item.createdAt)}</small>
        </div>)}</details>}
    </Card>
    {confirm && <ConfirmDialog open title={confirm.title} description={confirm.detail} onClose={() => setConfirm(undefined)}
      onConfirm={() => { setConfirm(undefined); void change(confirm.url, confirm.body) }} />}
    {extra && <Dialog open title="Ghi chi phí" onClose={() => { if (!busy) setExtra('') }}>
      <form className="stay-stack" onSubmit={event => {
        event.preventDefault()
        const values = new FormData(event.currentTarget)
        void change(root + '/charges', { key: extra, title: values.get('title'), note: values.get('note'), category: values.get('category'),
          quantity: Number(values.get('quantity')), unitPrice: Number(values.get('price')) })
      }}>
        {error && <Alert>{error}</Alert>}
        <label>Loại khoản thu<select name="category"><option value="MINIBAR">Minibar</option><option value="EXTRA">Phụ thu</option></select></label>
        <Field name="title" label="Nội dung" maxLength={100} required />
        <Field name="quantity" label="Số lượng" type="number" min={1} max={30} defaultValue={1} required />
        <Field name="price" label="Đơn giá (₫)" type="number" min={1} max={100000000} required />
        <Field name="note" label="Ghi chú" maxLength={300} />
        <Button type="submit" busy={busy}>Ghi vào sổ chi phí</Button>
      </form>
    </Dialog>}
  </div>
}
