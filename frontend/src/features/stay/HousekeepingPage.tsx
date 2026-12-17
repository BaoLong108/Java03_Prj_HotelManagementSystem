import { useAuth } from '../auth/AuthProvider'
import { formatDateTime } from '../booking/types'
import { Alert, Badge, Button, Card, ConfirmDialog, EmptyState, PageHeader, Skeleton } from '../../shared/ui'
import { useState } from 'react'
import { useHotelCode } from '../rooms/hotelView'
import { create, useStayResource } from './useStayResource'
import './stay.css'

type Task = { bookingId: number; roomNumber: string; roomType: string; queuedAt: string; startedAt: string | null; cleaner: string | null; mine: boolean }
const path = '/api/v1/staff/housekeeping'

export default function HousekeepingPage() {
  const { user } = useAuth()
  const [selected, setSelected] = useState<Task>()
  const [message, setMessage] = useState('')
  const hotelCode = useHotelCode()
  const { data, error, refresh, busy, run } = useStayResource<Task[]>(hotelCode ? path + '?hotelCode=' + hotelCode : path, 15000)
  const waiting = data?.filter(task => !task.startedAt).length ?? 0
  async function finish(task: Task) {
    setSelected(undefined)
    setMessage('')
    if (await run(() => create(path + '/' + task.bookingId + '/finish'))) {
      setMessage('Đã dọn xong phòng ' + task.roomNumber + '. Hệ thống sẽ kiểm tra lịch phòng khi đón khách.')
    }
  }
  return <div className="stay-stack">
    <PageHeader eyebrow="Buồng phòng" title="Dọn phòng" description="Phòng vừa trả cần được dọn và kiểm tra trước khi giao cho khách tiếp theo."
      action={<Button variant="secondary" onClick={refresh}>Tải lại</Button>} />
    {error && <Alert>{error}</Alert>}
    {message && <Alert tone="success">{message}</Alert>}
    {!data && !error && <Skeleton lines={4} />}
    {data && !data.length && <Card><EmptyState title="Đã xử lý hết lượt dọn" description="Phòng sẽ tự xuất hiện ở đây khi lễ tân xác nhận trả phòng." /></Card>}
    {data && data.length > 0 && <div className="stay-columns">
      {[false, true].map(started => <section key={String(started)} className="stay-stack">
        <div className="stay-row"><h2>{started ? 'Đang dọn' : 'Chờ dọn'}</h2>
          <Badge tone={started ? 'neutral' : 'warning'}>{started ? data.length - waiting : waiting}</Badge></div>
        {data.filter(task => !!task.startedAt === started).map(task =>
          <Card key={task.bookingId} className="stay-stack">
            <div className="stay-row"><h3>Phòng {task.roomNumber}</h3><span className="muted">{task.roomType}</span></div>
            <span>Đã trả phòng · {formatDateTime(task.queuedAt)}</span>
            {started ? <><span>Phụ trách · {task.cleaner} · {formatDateTime(task.startedAt)}</span>
              {(task.mine || user?.roles.includes('ADMIN')) &&
                <Button disabled={busy} onClick={() => setSelected(task)}>Xác nhận dọn xong</Button>}</> :
              <Button disabled={busy} onClick={() => { setMessage(''); void run(() => create(path + '/' + task.bookingId + '/start')) }}>Nhận dọn phòng</Button>}
          </Card>)}
      </section>)}
    </div>}
    {selected && <ConfirmDialog open title={'Hoàn tất phòng ' + selected.roomNumber + '?'}
      description="Xác nhận phòng đã được vệ sinh và kiểm tra đầy đủ trước khi đón khách."
      onConfirm={() => void finish(selected)} onClose={() => setSelected(undefined)} confirmLabel="Đã dọn xong" />}
  </div>
}
