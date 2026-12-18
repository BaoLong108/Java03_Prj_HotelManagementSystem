import { lazy, Suspense } from 'react'
import { Outlet, Route, Routes } from 'react-router-dom'
import { AuthProvider } from './features/auth/AuthProvider'
import { AuthPage } from './features/auth/AuthPage'
import { RequireAuth } from './features/auth/RequireAuth'
import { AccountPage } from './features/auth/AccountPage'
import { DashboardPage } from './features/dashboard/DashboardPage'
import { RoomDetailPage, RoomsPage } from './features/rooms/RoomsPage'
import { BookingPage } from './features/booking/BookingPage'
import { MyBookingsPage } from './features/booking/MyBookingsPage'
import { AppLayout, RouteEffects, StaffLayout } from './shared/layout/AppLayout'
import { StaffLayout as StaffSectionLayout } from './features/staff/StaffLayout'
import { ForbiddenPage, NotFoundPage, UiKitPage } from './shared/ui/ExamplePages'
import { LoadingState, ToastProvider } from './shared/ui'
import { BookingTimelinePage } from './features/checkin/BookingTimelinePage'
import { PaymentReturnPage } from './features/booking/VnpayPayment'
import { TransactionHistoryPage } from './features/transactions/TransactionHistoryPage'
import { Reviews } from './features/stay/Reviews'

const HousekeepingPage = lazy(() => import('./features/stay/HousekeepingPage'))
const ServiceMenu = lazy(() => import('./features/stay/ServiceMenu').then(m => ({ default: m.ServiceMenu })))
const GuestServicesPage = lazy(() => import('./features/stay/StayServicesPage').then(m => ({ default: m.GuestServicesPage })))
const DeskServicesPage = lazy(() => import('./features/stay/StayServicesPage').then(m => ({ default: m.DeskServicesPage })))

const AdminPage = lazy(() => import('./features/staff/WorkspacePages').then(m => ({ default: m.AdminPage })))
const StaffPage = lazy(() => import('./features/staff/WorkspacePages').then(m => ({ default: m.StaffPage })))
const AdminRoomsPage = lazy(() => import('./features/staff/WorkspacePages').then(m => ({ default: m.AdminRoomsPage })))
const AdminSettingsPage = lazy(() => import('./features/staff/WorkspacePages').then(m => ({ default: m.AdminSettingsPage })))
const RoomOperationsPage = lazy(() => import('./features/staff/WorkspacePages').then(m => ({ default: m.RoomOperationsPage })))
const AdminMembersPage = lazy(() => import('./features/crm/AdminMembersPage').then(m => ({ default: m.AdminMembersPage })))
const CustomerProfilePage = lazy(() => import('./features/crm/CustomerProfilePage').then(m => ({ default: m.CustomerProfilePage })))
const RoomCalendarPage = lazy(() => import('./features/staff/calendar/RoomCalendarPage').then(m => ({ default: m.RoomCalendarPage })))
const FloorMapPage = lazy(() => import('./features/staff/floors/FloorMapPage').then(m => ({ default: m.FloorMapPage })))
const RateCalendarPage = lazy(() => import('./features/pricing/RateCalendarPage').then(m => ({ default: m.RateCalendarPage })))
const AnalyticsPage = lazy(() => import('./features/analytics/AnalyticsPage').then(m => ({ default: m.AnalyticsPage })))
const StaySchedulePage = lazy(() => import('./features/checkin/StaySchedulePage'))
const RoomUsageHistoryPage = lazy(() => import('./features/rooms/RoomUsageHistoryPage'))
const QuickCheckInPage = lazy(() => import('./features/checkin/QuickCheckInPage'))
const StaffCheckInPage = lazy(() => import('./features/checkin/StaffCheckInPage').then(m => ({ default: m.StaffCheckInPage })))
const StaffBookings = lazy(() => import('./features/staff/bookings/DailyBookings').then(m => ({ default: m.StaffBookings })))
const BookingExportPage = lazy(() => import('./features/staff/bookings/BookingExportPage').then(m => ({ default: m.BookingExportPage })))
const StaffSupportPage = lazy(() => import('./features/support/StaffSupportPage').then(m => ({ default: m.StaffSupportPage })))
const AdminFaqPage = lazy(() => import('./features/support/AdminFaqPage').then(m => ({ default: m.AdminFaqPage })))
const PaymentReconciliationPage = lazy(() => import('./features/staff/AdminOperations').then(m => ({ default: m.PaymentReconciliationPage })))

function WorkspaceContent() {
  return <Suspense fallback={<LoadingState message="Đang tải trang…" />}><Outlet /></Suspense>
}

export default function App() {
  return <ToastProvider><AuthProvider><RouteEffects /><Routes><Route element={<AppLayout />}>
    <Route index element={<DashboardPage />} />
    <Route path="rooms" element={<RoomsPage />} />
    <Route path="rooms/:roomTypeId" element={<RoomDetailPage />} />
    <Route path="booking" element={<BookingPage />} />
    <Route path="login" element={<AuthPage mode="login" />} />
    <Route path="register" element={<AuthPage mode="register" />} />
    <Route element={<RequireAuth />}><Route path="account" element={<AccountPage />} /></Route>
    <Route element={<RequireAuth roles={['CUSTOMER']} />}>
      <Route path="payment-return" element={<PaymentReturnPage />} />
      <Route path="account/transactions" element={<TransactionHistoryPage />} />
      <Route path="my-bookings" element={<MyBookingsPage />} />
      <Route path="my-bookings/:bookingCode" element={<BookingTimelinePage />} />
      <Route path="my-bookings/:bookingCode/services" element={<GuestServicesPage />} />
    </Route>
    <Route path="ui-kit" element={<UiKitPage />} />
    <Route path="403" element={<ForbiddenPage />} />
    <Route path="*" element={<NotFoundPage />} />
  </Route><Route element={<StaffLayout />}><Route element={<WorkspaceContent />}>
    <Route element={<RequireAuth roles={['STAFF', 'ADMIN']} />}>
      <Route path="staff" element={<StaffPage />} />
      <Route element={<StaffSectionLayout />}>
        <Route path="staff/bookings" element={<StaffBookings />} />
        <Route path="staff/calendar" element={<RoomCalendarPage />} />
      </Route>
      <Route path="staff/rooms" element={<FloorMapPage />} />
      <Route path="staff/room-blocks" element={<RoomOperationsPage />} />
      <Route path="staff/stays" element={<StaySchedulePage />} />
      <Route path="staff/housekeeping" element={<HousekeepingPage />} />
      <Route path="staff/services" element={<DeskServicesPage />} />
      <Route path="staff/quick-check-in" element={<QuickCheckInPage />} />
      <Route path="staff/check-in-requests" element={<StaffCheckInPage />} />
    </Route>
    <Route element={<RequireAuth roles={['CSKH', 'ADMIN']} />}>
      <Route path="staff/support" element={<StaffSupportPage />} />
      <Route path="admin/reviews" element={<Reviews />} />
    </Route>
    <Route element={<RequireAuth roles={['ADMIN']} />}>
      <Route path="admin" element={<AdminPage />} />
      <Route path="admin/rooms" element={<AdminRoomsPage />} />
      <Route path="admin/rooms/usage-history" element={<RoomUsageHistoryPage />} />
      <Route path="admin/rate-calendar" element={<RateCalendarPage />} />
      <Route path="admin/analytics" element={<AnalyticsPage />} />
      <Route path="admin/payment-reconciliation" element={<PaymentReconciliationPage />} />
      <Route path="admin/booking-export" element={<BookingExportPage />} />
      <Route path="admin/members" element={<AdminMembersPage />} />
      <Route path="admin/service-menu" element={<ServiceMenu />} />
      <Route path="admin/members/:customerId" element={<CustomerProfilePage />} />
      <Route path="admin/settings" element={<AdminSettingsPage />} />
      <Route path="admin/support/faq" element={<AdminFaqPage />} />
    </Route>
  </Route></Route></Routes></AuthProvider></ToastProvider>
}
