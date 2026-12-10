import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { Alert, Badge, Button, Card, LoadingState, PageHeader } from '../../shared/ui'
import { Icon } from '../../shared/ui/Icon'
import type { IconName } from '../../shared/ui/Icon'
import { useServiceHealth } from '../../shared/api/health'
import { useAuth } from '../auth/AuthProvider'
import { displayDate, hotelToday } from '../rooms/search'
import { RoomOperations } from './blocks/RoomOperations'
import { errorMessage } from '../../shared/api/client'
import { operationsApi } from './operationsApi'
import type { StaffDashboard } from './operationsApi'
import { StaffAccountsPanel } from './AdminOperations'

function ServiceStatus() {
  const { status, retry } = useServiceHealth()
  return <Card className="service-status"><div className="card-heading"><h2>Kết nối dịch vụ</h2><span className={`connection-dot ${status}`} /></div>
    <Badge tone={status === 'online' ? 'success' : status === 'offline' ? 'warning' : 'neutral'}>{status === 'online' ? 'Máy chủ đang hoạt động' : status === 'offline' ? 'Kết nối gián đoạn' : 'Đang kiểm tra'}</Badge>
    <p className="muted">{status === 'online' ? 'Dịch vụ tài khoản đang sẵn sàng. Các công cụ nghiệp vụ được mở khi có dữ liệu xác thực.' : 'Kiểm tra kết nối để sử dụng các dịch vụ đã sẵn sàng.'}</p>
    <Button variant="ghost" busy={status === 'loading'} onClick={retry}><Icon name="refresh" size={16} />Kiểm tra lại</Button></Card>
}

export function StaffPage() {
  const { user } = useAuth()
  const [dashboard, setDashboard] = useState<StaffDashboard | null>(null)
  const [error, setError] = useState('')
  const [reload, setReload] = useState(0)
  useEffect(() => {
    const controller = new AbortController()
    operationsApi.dashboard(controller.signal)
      .then(data => { if (!controller.signal.aborted) setDashboard(data) })
      .catch(reason => { if (!controller.signal.aborted) setError(errorMessage(reason)) })
    return () => controller.abort()
  }, [reload])
  const stats: { key: Exclude<keyof StaffDashboard, 'date'>; label: string; icon: IconName; hint: string }[] = [
    { key: 'arrivals', label: 'Đến hôm nay', icon: 'calendar', hint: 'Booking theo lịch nhận phòng' },
    { key: 'departures', label: 'Đi hôm nay', icon: 'check', hint: 'Booking theo lịch trả phòng' },
    { key: 'activeHolds', label: 'Giữ phòng còn hiệu lực', icon: 'clock', hint: 'Booking đang chờ thanh toán' },
    { key: 'pendingCheckIns', label: 'Yêu cầu nhận phòng', icon: 'key', hint: 'Đang chờ xử lý' },
    { key: 'blockedRooms', label: 'Phòng đang chặn', icon: 'bed', hint: 'Lịch chặn đang có hiệu lực' },
    { key: 'waitingConversations', label: 'Khách đang chờ hỗ trợ', icon: 'users', hint: 'Chưa có nhân viên nhận' },
  ]
  return <><PageHeader eyebrow="PROPERTY OVERVIEW" title={`Chào ${user?.fullName.split(' ').at(-1) ?? 'bạn'}, một ngày làm việc mới.`} description="Tổng quan khách sạn và lối tắt đến những công việc hằng ngày." action={<span className="today-label"><Icon name="calendar" size={16} />{displayDate(dashboard?.date ?? hotelToday())}</span>} />
    {error ? <Alert>{error} <Button variant="ghost" onClick={() => { setError(''); setReload(value => value + 1) }}>Tải lại</Button></Alert>
      : dashboard ? <div className="stats-grid">{stats.map(stat => <Card className="stat-card" key={stat.key}>
        <div><span>{stat.label}</span><Icon name={stat.icon} size={18} /></div>
        <strong>{dashboard[stat.key].toLocaleString('vi-VN')}</strong><p>{stat.hint}</p>
      </Card>)}</div> : <LoadingState message="Đang tải số liệu vận hành…" />}
    <ServiceStatus />
    <div className="section-heading"><h2>Công việc thường dùng</h2></div><div className="quick-grid">{[
      { to: '/staff/bookings', title: 'Quản lý đặt phòng', description: 'Tra cứu và theo dõi kỳ nghỉ', icon: 'calendar' as const },
      { to: '/staff/calendar', title: 'Lịch phòng', description: 'Xem lịch theo ngày và tuần', icon: 'clock' as const },
      { to: '/staff/rooms', title: 'Sơ đồ tầng', description: 'Theo dõi phân phòng và lịch chặn', icon: 'bed' as const },
      { to: '/staff/check-in-requests', title: 'Yêu cầu nhận phòng', description: 'Chuẩn bị đón khách theo giờ đến dự kiến', icon: 'key' as const },
      { to: '/staff/support', title: 'Hỗ trợ khách hàng', description: 'Nhận và trả lời hội thoại đang chờ', icon: 'users' as const },
    ].map((item) => <Link className="quick-card" to={item.to} key={item.to}><span className="small-icon"><Icon name={item.icon} /></span><div><h3>{item.title}</h3><p>{item.description}</p></div><Icon name="arrow" size={17} /></Link>)}</div>
  </>
}

export function RoomOperationsPage() {
  return <><PageHeader eyebrow="ROOM OPERATIONS" title="Tình trạng phòng" description="Theo dõi phòng vật lý và các khoảng thời gian bị chặn." /><RoomOperations />
    <section className="operation-availability"><h2>Các nghiệp vụ chưa được hỗ trợ</h2><p className="muted">Các công cụ dưới đây chưa có trong phiên bản khách sạn mini hiện tại.</p><div className="operation-grid">{[
      ['Check-in / Check-out', 'Chưa có quy trình nhận, trả phòng do nhân viên thực hiện.'], ['Housekeeping', 'Chưa có trạng thái dọn phòng hoặc phân công nhân viên.'], ['Folio & phụ thu', 'Chưa có sổ chi phí, quyết toán hoặc dịch vụ bổ sung.'],
    ].map(([title, description]) => <div key={title}><span className="outline-label">CHƯA HỖ TRỢ</span><h3>{title}</h3><p>{description}</p></div>)}</div></section>
  </>
}

export function AdminPage() {
  return <><PageHeader eyebrow="PROPERTY ADMINISTRATION" title="Quản trị khách sạn" description="Danh mục phòng, chính sách và cài đặt trong một không gian thống nhất." /><div className="admin-grid">{[
    { to: '/admin/rooms', icon: 'building' as const, title: 'Danh mục phòng', text: 'Loại phòng, phòng vật lý và giá cơ bản.' },
    { to: '/admin/rate-calendar', icon: 'calendar' as const, title: 'Lịch giá phòng', text: 'Xem và cấu hình giá từng đêm theo loại phòng.' },
    { to: '/admin/analytics', icon: 'chart' as const, title: 'Phân tích doanh thu', text: 'Đặt phòng, số liệu theo kênh thanh toán và mức sử dụng phòng.' },
    { to: '/admin/members', icon: 'users' as const, title: 'Thành viên & chính sách', text: 'Hồ sơ khách hàng, lịch sử lưu trú và quyền lợi theo hạng.' },
    { to: '/admin/payment-reconciliation', icon: 'wallet' as const, title: 'Đối soát thanh toán', text: 'Kiểm tra giao dịch VNPay được đánh dấu cần đối soát.' },
    { to: '/admin/settings', icon: 'settings' as const, title: 'Cài đặt khách sạn', text: 'Tài khoản nhân viên và cấu hình vận hành.' },
  ].map((item) => <Link to={item.to} className="admin-card" key={item.to}><span className="small-icon"><Icon name={item.icon} size={26} /></span><h2>{item.title}</h2><p className="muted">{item.text}</p><span className="text-link">Mở khu vực <Icon name="arrow" size={17} /></span></Link>)}</div><ServiceStatus /></>
}

export { AdminRoomsPage } from '../rooms/AdminRoomsPage'

export function AdminSettingsPage() {
  return <><PageHeader eyebrow="SETTINGS" title="Cài đặt khách sạn" description="Cấu hình và quyền truy cập cho nhóm vận hành." /><div className="settings-grid"><Card><h2>Quy tắc lưu trú hiện tại</h2><dl className="details-list"><div><dt>Phạm vi</dt><dd>Một khách sạn</dd></div><div><dt>Giờ đến</dt><dd>12:00</dd></div><div><dt>Giờ đi</dt><dd>10:00</dd></div><div><dt>Múi giờ hiển thị</dt><dd>Việt Nam (UTC+7)</dd></div><div><dt>Thời hạn giữ chỗ</dt><dd>15 phút từ máy chủ</dd></div></dl><p className="small muted">Thông tin tham chiếu theo cấu hình nghiệp vụ. Chưa hỗ trợ thay đổi trên giao diện.</p></Card>
    </div><StaffAccountsPanel /></>
}
