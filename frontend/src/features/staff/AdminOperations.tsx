import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { Alert, Badge, Button, Card, DataTable, Field, LoadingState, PageHeader, Tabs } from '../../shared/ui'
import { errorMessage } from '../../shared/api/client'
import { bookingStatusLabels, formatVnd } from '../booking/types'
import { operationsApi } from './operationsApi'
import type { ReconciliationItem, StaffAccount, StaffEvent } from './operationsApi'
import { hotelFor, hotels } from '../rooms/hotels'
import { formatHotelTime } from './shared/staffTime'

function PageControls({ page, hasNext, change }: {
  page: number; hasNext: boolean; change: (page: number) => void
}) {
  if (page === 0 && !hasNext) return null
  return <nav className="pagination" aria-label="Phân trang">
    <Button variant="secondary" disabled={page === 0} onClick={() => change(page - 1)}>Trang trước</Button>
    <span>Trang {page + 1}</span>
    <Button variant="secondary" disabled={!hasNext} onClick={() => change(page + 1)}>Trang sau</Button>
  </nav>
}

const actions = { CREATED: 'Tạo tài khoản', LOCKED: 'Khóa tài khoản', UNLOCKED: 'Mở khóa' }
export function StaffAccountsPanel() {
  const [role, setRole] = useState<StaffAccount['role']>('STAFF')
  const [tab, setTab] = useState<'accounts' | 'audit'>('accounts')
  const [page, setPage] = useState(0)
  const [reload, setReload] = useState(0)
  const [data, setData] = useState<{ items: StaffAccount[]; hasNext: boolean } | null>(null)
  const [events, setEvents] = useState<{ items: StaffEvent[]; hasNext: boolean } | null>(null)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    const operation = tab === 'accounts'
      ? operationsApi.staff(page, controller.signal).then(result => { if (!controller.signal.aborted) setData(result) })
      : operationsApi.audit(page, controller.signal).then(result => { if (!controller.signal.aborted) setEvents(result) })
    operation.catch(reason => { if (!controller.signal.aborted) setError(errorMessage(reason)) })
    return () => controller.abort()
  }, [page, reload, tab])

  function refresh(next = page) {
    setError('')
    setData(null)
    setEvents(null)
    setPage(next)
    setReload(current => current + 1)
  }

  async function create(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    const form = event.currentTarget
    const fields = new FormData(form)
    setBusy(true)
    setError('')
    setNotice('')
    try {
      await operationsApi.createStaff({
        email: String(fields.get('email') ?? '').trim(),
        role,
        hotelCode: role === 'STAFF' ? String(fields.get('hotelCode')) : undefined,
        fullName: String(fields.get('fullName') ?? '').trim(),
        password: String(fields.get('password') ?? ''),
      })
      form.reset()
      setNotice(role === 'CSKH' ? 'Đã tạo tài khoản CSKH.' : 'Đã tạo tài khoản nhân viên.')
      refresh(0)
    } catch (reason) { setError(errorMessage(reason)) }
    finally { setBusy(false) }
  }

  async function toggle(account: StaffAccount) {
    if (busy) return
    setBusy(true)
    setError('')
    setNotice('')
    try {
      const updated = await operationsApi.setStaffActive(account.id, !account.active)
      setData(current => current && { ...current, items: current.items.map(item => item.id === updated.id ? updated : item) })
      setNotice(updated.active ? 'Đã mở khóa tài khoản.' : 'Đã khóa tài khoản.')
    } catch (reason) { setError(errorMessage(reason)) }
    finally { setBusy(false) }
  }

  const result = tab === 'accounts' ? data : events
  return <Card className="table-card">
    <h2>Quản lý nhân viên</h2>
    <p className="small muted">Lễ tân phụ trách một cơ sở. CSKH trả lời tin nhắn và quản lý đánh giá của khách trên toàn chuỗi.</p>
    <Tabs label="Quản lý nhân viên" items={[{ value: 'accounts', label: 'Tài khoản' }, { value: 'audit', label: 'Nhật ký' }]}
      value={tab} onChange={next => { if (next !== tab && !busy) { setTab(next); refresh(0) } }} />
    {notice && <Alert tone="success">{notice}</Alert>}
    {error && <Alert>{error} <Button variant="ghost" disabled={busy} onClick={() => refresh()}>Tải lại</Button></Alert>}
    {tab === 'accounts' && <form onSubmit={create} className="form-fields">
      <Field label="Họ và tên nhân viên" name="fullName" required maxLength={150} disabled={busy} />
      <label className="field">Vai trò<select name="role" value={role} disabled={busy}
        onChange={event => setRole(event.target.value === 'CSKH' ? 'CSKH' : 'STAFF')}>
        <option value="STAFF">Staff · Lễ tân</option>
        <option value="CSKH">CSKH · Chăm sóc khách hàng</option>
      </select></label>
      {role === 'STAFF' && <label className="field">Khách sạn phụ trách<select name="hotelCode" required disabled={busy}>
        {hotels.map(h => <option key={h.code} value={h.code}>{h.city} · {h.name}</option>)}
      </select></label>}
      <Field label="Email nhân viên" name="email" type="email" required maxLength={255} disabled={busy} />
      <Field label="Mật khẩu ban đầu" name="password" type="password" autoComplete="new-password" required minLength={12} maxLength={72} disabled={busy} />
      <Button type="submit" busy={busy}>Tạo tài khoản {role === 'CSKH' ? 'CSKH' : 'Staff'}</Button>
    </form>}
    {!error && !result && <LoadingState />}
    {tab === 'accounts' && data && <DataTable caption="Tài khoản nhân viên" columns={['Nhân viên', 'Email', 'Vai trò và phạm vi', 'Trạng thái', 'Thao tác']}
      empty="Chưa có tài khoản nhân viên.">
      {data.items.length ? data.items.map(account => <tr key={account.id}><td>{account.fullName}</td><td>{account.email}</td>
        <td>{account.role === 'CSKH' ? 'CSKH · Toàn chuỗi' : 'Staff · ' + hotelFor(account.hotelCode).name}</td>
        <td><Badge tone={account.active ? 'success' : 'neutral'}>{account.active ? 'Đang hoạt động' : 'Đã khóa'}</Badge></td>
        <td><Button variant="secondary" disabled={busy} onClick={() => void toggle(account)}>{account.active ? 'Khóa' : 'Mở khóa'}</Button></td>
      </tr>) : undefined}
    </DataTable>}
    {tab === 'audit' && events && <DataTable caption="Nhật ký tài khoản nhân viên" columns={['Thời điểm', 'Nhân viên', 'Người thực hiện', 'Thao tác']}
      empty="Chưa có thao tác nào.">
      {events.items.length ? events.items.map(event => <tr key={event.id}><td>{formatHotelTime(event.at)}</td>
        <td>{event.staffEmail}</td><td>{event.actorEmail}</td><td>{actions[event.action]}</td></tr>) : undefined}
    </DataTable>}
    {result && <PageControls page={page} hasNext={result.hasNext} change={refresh} />}
  </Card>
}

export function PaymentReconciliationPage() {
  const [view, setView] = useState<'open' | 'resolved'>('open')
  const [page, setPage] = useState(0)
  const [reload, setReload] = useState(0)
  const [data, setData] = useState<{ items: ReconciliationItem[]; hasNext: boolean } | null>(null)
  const [selected, setSelected] = useState<ReconciliationItem | null>(null)
  const [note, setNote] = useState('')
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    operationsApi.reconciliation(view === 'resolved', page, controller.signal)
      .then(result => { if (!controller.signal.aborted) setData(result) })
      .catch(reason => { if (!controller.signal.aborted) setError(errorMessage(reason)) })
    return () => controller.abort()
  }, [page, reload, view])

  function refresh(next = page) {
    setError('')
    setData(null)
    setSelected(null)
    setNote('')
    setPage(next)
    setReload(current => current + 1)
  }

  async function resolve(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!selected || !note.trim() || busy) return
    setBusy(true)
    setError('')
    setNotice('')
    try {
      await operationsApi.resolve(selected.attemptId, note.trim(), selected.reference.startsWith('SVC'))
      setNotice('Đã lưu kết quả đối soát.')
      refresh(0)
    } catch (reason) { setError(errorMessage(reason)) }
    finally { setBusy(false) }
  }

  return <><PageHeader title="Đối soát thanh toán" description="Ghi nhận cách xử lý các giao dịch VNPay Sandbox cần kiểm tra." />
    <Card className="table-card">
      <Tabs label="Trạng thái đối soát" items={[{ value: 'open', label: 'Chờ đối soát' }, { value: 'resolved', label: 'Đã đối soát' }]}
        value={view} onChange={next => { if (next !== view && !busy) { setView(next); refresh(0) } }} />
      {notice && <Alert tone="success">{notice}</Alert>}
      {error && <Alert>{error} <Button variant="ghost" disabled={busy} onClick={() => refresh()}>Tải lại</Button></Alert>}
      {!error && !data && <LoadingState />}
      {data && <>
        <DataTable caption="Giao dịch cần đối soát" columns={['Booking', 'Mã VNPay', 'Số tiền', 'Nhận IPN', 'Kết quả đối soát']}
          empty="Không có giao dịch trong danh sách này.">
          {data.items.length ? data.items.map(item => <tr key={item.reference}>
            <td><strong>{item.bookingCode}</strong><div>{item.reference.startsWith('SVC') ? 'Dịch vụ · ' : ''}{bookingStatusLabels[item.bookingStatus] ?? item.bookingStatus}</div></td>
            <td>{item.gatewayTransactionId ?? '—'}<div className="small muted">{item.reference}</div></td>
            <td>{formatVnd(item.amount)}</td><td>{formatHotelTime(item.receivedAt ?? '')}</td>
            <td>{item.resolvedAt ? <>{item.note}<div className="small muted">{formatHotelTime(item.resolvedAt)} · Admin #{item.resolvedBy}</div></> :
              <Button variant="secondary" disabled={busy} onClick={() => { setSelected(item); setNote('') }}>Ghi kết quả</Button>}</td>
          </tr>) : undefined}
        </DataTable>
        <PageControls page={page} hasNext={data.hasNext} change={refresh} />
      </>}
      {selected && <form className="form-fields" onSubmit={resolve}>
        <h2>Đối soát {selected.bookingCode}</h2>
        {selected.reference.startsWith('SVC') && <Alert tone="warning">VNPay báo thành công sau khi mở lại sổ. Chỉ lưu sau khi đã xử lý khoản thu này với khách. Thao tác này không tự hoàn tiền.</Alert>}
        <p>Ghi chú được lưu vào nhật ký. Việc hoàn tiền hoặc đổi trạng thái booking cần xử lý theo quy trình riêng.</p>
        <label className="field">Kết quả đối soát<textarea value={note} onChange={event => setNote(event.target.value)}
          required maxLength={600} rows={3} disabled={busy} /></label>
        <div className="button-row"><Button type="submit" busy={busy} disabled={!note.trim()}>Lưu kết quả</Button>
          <Button variant="secondary" disabled={busy} onClick={() => setSelected(null)}>Hủy</Button></div>
      </form>}
    </Card>
  </>
}
