import { startTransition, useEffect, useRef, useState } from 'react'
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../../features/auth/AuthProvider'
import { roleLabels } from '../../features/auth/types'
import { workspaceHome } from '../../features/auth/navigation'
import { CustomerSupportWidget } from '../../features/support/CustomerSupportWidget'
import { Button, ConfirmDialog, Dialog, useToast } from '../ui'
import { hotelFor, hotels } from '../../features/rooms/hotels'
import { HotelView, useHotelView } from '../../features/rooms/hotelView'
import { OverdueBanner } from '../../features/checkin/OverdueBanner'
import './hotelView.css'
import { Icon } from '../ui/Icon'
import type { IconName } from '../ui/Icon'

const titles: Record<string, string> = {
  '/': 'Một khoảng nghỉ, thật riêng', '/rooms': 'Phòng & không gian', '/booking': 'Đặt phòng', '/login': 'Đăng nhập',
  '/register': 'Tạo tài khoản', '/account': 'Tài khoản', '/my-bookings': 'Kỳ nghỉ của tôi',
  '/account/transactions': 'Lịch sử giao dịch',
  '/staff': 'Tổng quan vận hành', '/staff/bookings': 'Tra cứu booking', '/staff/calendar': 'Lịch phòng',
  '/staff/rooms': 'Sơ đồ tầng', '/admin': 'Quản trị khách sạn', '/admin/rooms': 'Danh mục phòng', '/admin/rate-calendar': 'Lịch giá phòng',
  '/admin/rooms/usage-history': 'Lịch sử sử dụng phòng',
  '/staff/stays': 'Lịch nhận & trả phòng',
  '/staff/housekeeping': 'Dọn phòng', '/staff/services': 'Dịch vụ & chi phí',
  '/admin/service-menu': 'Danh mục dịch vụ', '/admin/reviews': 'Đánh giá của khách',
  '/staff/quick-check-in': 'Nhận phòng nhanh',
  '/staff/check-in-requests': 'Yêu cầu nhận phòng', '/admin/analytics': 'Phân tích doanh thu',
  '/staff/room-blocks': 'Chặn và mở phòng',
  '/admin/booking-export': 'Xuất lịch đặt phòng', '/admin/payment-reconciliation': 'Đối soát thanh toán',
  '/payment-return': 'Kết quả thanh toán',
  '/staff/support': 'Hỗ trợ khách hàng', '/admin/support/faq': 'FAQ và chính sách khách sạn',
  '/admin/members': 'Thành viên & chính sách', '/admin/settings': 'Cài đặt', '/ui-kit': 'Thư viện giao diện', '/403': 'Không đủ quyền',
}

export function Brand({ workspace = false, home = '/staff' }: { workspace?: boolean; home?: string }) {
  return <Link to={workspace ? home : '/'} className="brand" aria-label={workspace ? 'Hotel PMS — Vận hành' : 'Hotel PMS — Trang chủ'}>
    <span className="brand-mark"><Icon name="building" size={24} /></span><span>hotel<span className="brand-accent">pms</span><small>{workspace ? 'PROPERTY WORKSPACE' : 'A LITTLE SPACE. A BETTER STAY.'}</small></span></Link>
}

export function RouteEffects() {
  const location = useLocation()
  const previous = useRef(location.pathname)
  useEffect(() => {
    const title = titles[location.pathname] ?? (location.pathname.startsWith('/admin/members/') ? 'Hồ sơ khách hàng' : location.pathname.startsWith('/rooms/') ? 'Chi tiết loại phòng' :
      location.pathname.startsWith('/my-bookings/') ? 'Chi tiết kỳ nghỉ' : 'Không tìm thấy trang')
    document.title = `${title} · Hotel PMS`
    if (location.hash) document.getElementById(location.hash.slice(1))?.scrollIntoView()
    else window.scrollTo(0, 0)
    if (previous.current !== location.pathname) document.getElementById('main-content')?.focus({ preventScroll: true })
    previous.current = location.pathname
  }, [location.pathname, location.hash])
  return null
}

export function AccountMenu() {
  const auth = useAuth()
  const navigate = useNavigate()
  const notify = useToast()
  const location = useLocation()
  const details = useRef<HTMLDetailsElement>(null)
  const [confirm, setConfirm] = useState(false)
  useEffect(() => { details.current?.removeAttribute('open') }, [location.pathname])
  useEffect(() => {
    if (!auth.user) return
    // Safari blurs the summary before tapping a button, often without a relatedTarget.
    function dismissOutside(event: Event) {
      const menu = details.current
      if (menu?.open && !event.composedPath().includes(menu)) menu.open = false
    }
    document.addEventListener('pointerdown', dismissOutside, true)
    document.addEventListener('focusin', dismissOutside, true)
    return () => {
      document.removeEventListener('pointerdown', dismissOutside, true)
      document.removeEventListener('focusin', dismissOutside, true)
    }
  }, [auth.user])
  function signOut() {
    startTransition(() => {
      auth.logout()
      if (location.pathname === '/staff/quick-check-in') {
        navigate('/login', { replace: true, state: { from: location.pathname } })
      } else navigate('/', { replace: true })
    })
    notify('Bạn đã đăng xuất an toàn.')
  }
  if (auth.status === 'loading') return <span className="small muted">Đang xác thực…</span>
  if (auth.status === 'unavailable') return <Button variant="secondary" onClick={auth.retry}>Thử kết nối lại</Button>
  if (!auth.user) return <><Link className="button button--secondary button--small" to="/login"><Icon name="user" size={16} />Đăng nhập</Link>
    <Link className="button button--ghost button--small" to="/register">Đăng ký</Link></>
  const user = auth.user
  const home = workspaceHome(user.roles)
  return <><details ref={details} className="account-menu" onKeyDown={(event) => { if (event.key === 'Escape') { details.current?.removeAttribute('open'); details.current?.querySelector('summary')?.focus() } }}>
    <summary aria-label={`Tài khoản ${user.fullName}`}><span className="avatar">{user.fullName.slice(0, 1).toLocaleUpperCase('vi')}</span><span className="account-label">{user.fullName.split(' ').at(-1)}</span><Icon name="down" size={14} /></summary>
    <div className="account-dropdown"><strong>{user.fullName}</strong><p className="small muted">{user.roles.map((role) => roleLabels[role]).join(' · ')}</p>
      <Link to="/account"><Icon name="user" size={17} />Tài khoản của tôi</Link>
      {user.roles.includes('CUSTOMER') && <><Link to="/my-bookings"><Icon name="calendar" size={17} />Kỳ nghỉ của tôi</Link>
        <Link to="/account/transactions"><Icon name="wallet" size={17} />Lịch sử giao dịch</Link></>}
      {home && <Link to={home}><Icon name="grid" size={17} />Không gian quản lý</Link>}
      <button onClick={() => { details.current?.removeAttribute('open'); setConfirm(true) }}><Icon name="logout" size={17} />Đăng xuất</button>
    </div>
  </details><ConfirmDialog open={confirm} title="Đăng xuất tài khoản?" description="Bạn có thể đăng nhập lại bất cứ lúc nào để tiếp tục quản lý kỳ nghỉ." confirmLabel="Đăng xuất" onClose={() => setConfirm(false)}
    onConfirm={signOut} /></>
}

export function AppLayout() {
  const { user } = useAuth()
  const [menu, setMenu] = useState(false)
  const location = useLocation()
  useEffect(() => { setMenu(false) }, [location.pathname, location.hash])
  const links = <><NavLink to="/" end>Trang chủ</NavLink><NavLink to="/rooms">Phòng & không gian</NavLink><Link to="/#membership">Đặc quyền thành viên</Link></>
  return <div className="guest-shell"><a href="#main-content" className="skip-link">Đến nội dung chính</a>
    <header className="guest-header"><div className="guest-header-inner"><Brand /><nav className="guest-nav" aria-label="Điều hướng chính">{links}</nav>
      <div className="header-actions"><AccountMenu /><Link className="button button--primary header-book" to="/rooms">Tìm phòng <Icon name="arrow" size={16} /></Link>
        <button className="icon-button mobile-only" aria-label="Mở menu" aria-haspopup="dialog" aria-controls="navigation-sidebar" aria-expanded={menu} onClick={() => setMenu(true)}><Icon name="menu" /></button></div></div></header>
    <Dialog open={menu} onClose={() => setMenu(false)} title="Khám phá Hotel PMS"><nav id="navigation-sidebar" className="mobile-nav" aria-label="Điều hướng trên điện thoại">{links}</nav></Dialog>
    <main id="main-content" className={`guest-main ${location.pathname === '/' ? 'guest-main--home' : ''}`} tabIndex={-1}><Outlet /></main>
    <CustomerSupportWidget />
    <footer className="guest-footer"><div className="footer-main"><div><Brand /><p>Một khoảng nghỉ, thật riêng.<br />Một trải nghiệm, thật trọn vẹn.</p></div>
      <div><h2>KHÁM PHÁ</h2><Link to="/rooms">Phòng & không gian</Link><Link to="/#membership">Đặc quyền thành viên</Link></div>
      <div><h2>TÀI KHOẢN</h2><Link to="/account">Thông tin cá nhân</Link><Link to="/my-bookings">Kỳ nghỉ của tôi</Link><Link to={user ? '/account' : '/register'}>{user ? 'Tài khoản của bạn' : 'Trở thành thành viên'}</Link></div>
      <div className="footer-note"><Icon name="leaf" size={30} /><p>Chậm lại một chút.<br />Tận hưởng nhiều hơn.</p></div></div>
      <div className="footer-bottom"><span>© {new Date().getFullYear()} Hotel PMS Mini · Nhóm 03</span><span>Đồ án khách sạn · Hình ảnh minh họa ý tưởng</span></div></footer>
  </div>
}

type NavItem = { to: string; label: string; icon: IconName; admin?: boolean; care?: boolean }
const workspaceNav: NavItem[] = [
  { to: '/staff', label: 'Tổng quan', icon: 'grid' }, { to: '/staff/bookings', label: 'Đặt phòng', icon: 'calendar' },
  { to: '/staff/calendar', label: 'Lịch phòng', icon: 'clock' }, { to: '/staff/rooms', label: 'Sơ đồ tầng', icon: 'bed' },
  { to: '/staff/stays', label: 'Lịch nhận & trả phòng', icon: 'calendar' },
  { to: '/staff/quick-check-in', label: 'Nhận phòng nhanh', icon: 'qr' },
  { to: '/staff/housekeeping', label: 'Dọn phòng', icon: 'bed' },
  { to: '/staff/services', label: 'Dịch vụ & chi phí', icon: 'wallet' },
  { to: '/staff/check-in-requests', label: 'Yêu cầu nhận phòng', icon: 'key' },
  { to: '/staff/room-blocks', label: 'Chặn và mở phòng', icon: 'settings' },
  { to: '/staff/support', label: 'Hỗ trợ khách hàng', icon: 'users', care: true },
  { to: '/admin', label: 'Quản trị', icon: 'shield', admin: true }, { to: '/admin/rooms', label: 'Danh mục phòng', icon: 'building', admin: true },
  { to: '/admin/rate-calendar', label: 'Lịch giá phòng', icon: 'calendar', admin: true },
  { to: '/admin/service-menu', label: 'Danh mục dịch vụ', icon: 'grid', admin: true },
  { to: '/admin/reviews', label: 'Đánh giá của khách', icon: 'users', care: true },
  { to: '/admin/analytics', label: 'Phân tích doanh thu', icon: 'chart', admin: true },
  { to: '/admin/booking-export', label: 'Xuất lịch đặt phòng', icon: 'download', admin: true },
  { to: '/admin/payment-reconciliation', label: 'Đối soát thanh toán', icon: 'wallet', admin: true },
  { to: '/admin/members', label: 'Thành viên', icon: 'users', admin: true }, { to: '/admin/settings', label: 'Cài đặt', icon: 'settings', admin: true },
  { to: '/admin/support/faq', label: 'FAQ và chính sách', icon: 'settings', admin: true },
]

export function StaffLayout() {
  const { user } = useAuth()
  const { hotel, choose, resolving, unresolved } = useHotelView(user?.roles.includes('ADMIN') ? user.id : undefined)
  const property = hotel ?? (user?.hotelCode ? hotelFor(user.hotelCode) : undefined)
  const [collapsed, setCollapsed] = useState(false)
  const [mobile, setMobile] = useState(false)
  const [searchOpen, setSearchOpen] = useState(false)
  const [query, setQuery] = useState('')
  const location = useLocation()
  const canManage = user?.roles.some((role) => role === 'STAFF' || role === 'ADMIN')
  useEffect(() => {
    if (canManage && window.isSecureContext && 'serviceWorker' in navigator) {
      void navigator.serviceWorker.register('/desk-worker.js', { scope: '/staff/' }).catch(() => {
        // The online pages still work in browsers that disable service workers.
      })
    }
  }, [canManage])
  const home = workspaceHome(user?.roles ?? [])
  const items = workspaceNav.filter(item => user?.roles.includes('ADMIN') ||
    (item.care ? user?.roles.includes('CSKH') : !item.admin && canManage))
  useEffect(() => { setMobile(false); setSearchOpen(false); setQuery('') }, [location.pathname])
  const nav = <nav className="sidebar-nav" aria-label="Quản lý khách sạn">{items.map((item) => <NavLink to={item.to} end key={item.to} title={collapsed ? item.label : undefined}><Icon name={item.icon} /><span>{item.label}</span></NavLink>)}</nav>
  return <div className={`workspace-shell ${collapsed ? 'workspace-shell--collapsed' : ''}`}>{canManage && <>
      <link rel="manifest" href="/staff.webmanifest" />
      <link rel="apple-touch-icon" href="/desk-192.png" />
      <meta name="theme-color" content="#193840" />
    </>}<a href="#main-content" className="skip-link">Đến nội dung chính</a>
    <aside className="sidebar"><Brand workspace home={home} /><div className="property-label"><span className="property-tile"><Icon name="building" /></span><div><strong>{property ? 'SmartHotel ' + property.name : 'SmartHotel'}</strong><small>{property?.city ?? 'Tất cả cơ sở'}</small></div></div><p className="nav-caption">KHÔNG GIAN LÀM VIỆC</p>{nav}
      <div className="sidebar-bottom"><Link to="/" className="sidebar-return"><Icon name="arrow" size={18} /><span>Về website khách sạn</span></Link><button className="collapse-button" onClick={() => setCollapsed(!collapsed)} aria-label={collapsed ? 'Mở rộng thanh điều hướng' : 'Thu gọn thanh điều hướng'} aria-expanded={!collapsed}><Icon name="panel" /><span>Thu gọn</span></button></div></aside>
    <div className="workspace"><header className="workspace-header"><div className="breadcrumb"><button className="icon-button mobile-only" aria-label="Mở menu quản lý" onClick={() => setMobile(true)}><Icon name="menu" /></button><Link to={home ?? '/'} className="breadcrumb-root">{property?.name ?? (home === '/staff/support' ? 'CSKH' : 'Không gian quản lý')}</Link><span className="breadcrumb-slash">/</span><span>{titles[location.pathname] ?? (location.pathname.startsWith('/admin/members/') ? 'Hồ sơ khách hàng' : 'Trang')}</span></div>
      <div className="header-actions"><button className="workspace-search" onClick={() => setSearchOpen(true)} aria-label="Tìm công cụ"><Icon name="search" size={17} /><span>Tìm công cụ…</span></button><AccountMenu /></div></header>
      <main id="main-content" className="main-content" tabIndex={-1}>
        {hotel && !resolving && <div className="hotel-view">
          <label>Cơ sở đang xem
            <select name="hotelCode" value={hotel.code} onChange={event => choose(event.target.value)}>
              {hotels.map(item => <option key={item.code} value={item.code}>{item.city} · {item.name}</option>)}
            </select>
          </label>
          <small>{hotel.address}</small>
        </div>}
        {resolving ? <p role="status">Đang xác định cơ sở…</p> : unresolved && hotel ?
          <p role="alert">Không xác định được cơ sở của hạng phòng. <Button variant="secondary" onClick={() => choose(hotel.code)}>Xem cơ sở đang chọn</Button></p> :
          <HotelView.Provider key={hotel?.code} value={hotel?.code}>
            {canManage && location.pathname !== '/staff/stays' && <OverdueBanner key={user?.id} />}
            <Outlet />
          </HotelView.Provider>}
      </main><footer className="workspace-footer"><span>HOTEL PMS MINI</span><span>Property workspace · Nhóm 03</span></footer></div>
    <Dialog open={mobile} title={user?.hotelCode ? 'SmartHotel ' + hotelFor(user.hotelCode).name : 'Không gian quản lý'} onClose={() => setMobile(false)}><div className="mobile-workspace-nav">{nav}<Link className="text-link" to="/">Về website khách sạn <Icon name="arrow" size={16} /></Link></div></Dialog>
    <Dialog open={searchOpen} title="Tìm công cụ" onClose={() => setSearchOpen(false)}><div className="field"><label htmlFor="tool-search">Tên trang hoặc công cụ</label><input id="tool-search" type="search" value={query} onChange={(event) => setQuery(event.target.value)} autoFocus placeholder="Ví dụ: đặt phòng, lịch phòng…" /></div>
      <nav className="search-results" aria-label="Kết quả tìm công cụ">{items.filter((item) => item.label.toLocaleLowerCase('vi').includes(query.toLocaleLowerCase('vi'))).map((item) => <Link key={item.to} to={item.to} onClick={() => setSearchOpen(false)}><Icon name={item.icon} />{item.label}<Icon name="arrow" size={16} /></Link>)}</nav>
      {!items.some((item) => item.label.toLocaleLowerCase('vi').includes(query.toLocaleLowerCase('vi'))) && <p className="muted">Không tìm thấy công cụ phù hợp.</p>}</Dialog>
  </div>
}
