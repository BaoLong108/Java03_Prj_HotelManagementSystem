# Frontend Hotel PMS Mini

Frontend dùng React + TypeScript + React Router + Vite với hai bố cục: website khách và workspace Staff/Admin. Đây là nền chung để nhóm phát triển module theo cùng component, design tokens và cách gọi API.

## Chạy

```powershell
# Tại gốc repo, khởi động PostgreSQL theo README gốc trước.
cd backend
.\mvnw.cmd spring-boot:run '-Dspring-boot.run.profiles=dev'

# Terminal khác:
cd frontend
npm ci
npm run dev
```

Mở `http://localhost:5173`. Vite proxy `/api` và `/actuator` sang `http://localhost:8080`; không cần đổi URL ở từng module. Backend ở host khác: sao chép `.env.example` thành `.env.local`, đặt `VITE_API_BASE_URL`, rồi khởi động lại Vite; cấu hình `CORS_ALLOWED_ORIGINS` tương ứng ở backend. Máy chưa có database vẫn mở được giao diện và thấy trạng thái kết nối bị gián đoạn; đăng nhập/đăng ký cần backend + PostgreSQL.

Tài khoản mẫu và mật khẩu mặc định cho database mới ở profile `dev` được ghi tại [README gốc, mục Chạy local](../README.md#chạy-local). Nếu database đã có tài khoản, dùng mật khẩu đã đặt cho tài khoản đó.

## Các màn hình hiện có

| Route | Trạng thái |
| --- | --- |
| `/` | Hero ảnh concept, chọn ngày/số khách, giới thiệu và chính sách thành viên |
| `/login`, `/register` | Gọi API Auth thật; lỗi chung + lỗi từng field; đang gửi; ẩn/hiện mật khẩu |
| `/account` | Cần đăng nhập; Customer xem tier, điểm, chi tiêu và lịch sử điểm phân trang từ API thật; loading/error/retry, tiến độ nâng hạng; Staff/Admin giữ công cụ vận hành |
| `/rooms` | Tìm phòng/quote từ API thật, chọn ngày/số khách, URL chia sẻ được, đăng nhập quay lại lịch đã chọn |
| `/rooms/:roomTypeId` | Xem bộ ảnh, tiện nghi, sức chứa và báo giá theo ngày đã chọn |
| `/booking` | Xem báo giá, giữ phòng 15 phút, áp voucher và thanh toán theo cấu hình môi trường |
| `/my-bookings` | CUSTOMER; danh sách booking thật, tiếp tục thanh toán hold còn hạn, hủy booking chưa trả tiền |
| `/staff` | Số lượt đến/đi trong ngày, lượt giữ chỗ còn hạn, yêu cầu nhận phòng, phòng bị chặn và khách đang chờ hỗ trợ |
| `/staff/bookings` | Tra mã booking/SĐT đầy đủ qua API STAFF/ADMIN, contact đã che, tải PDF |
| `/staff/calendar` | Lịch phòng vật lý 7 ngày, booking + block thật, lọc loại phòng và chi tiết |
| `/staff/rooms` | Sơ đồ tầng và trạng thái phân phòng, giữ chỗ, chặn hoặc ngừng bán |
| `/staff/check-in-requests` | Xử lý yêu cầu nhận phòng online của khách |
| `/admin` | Điều hướng các khu vực quản trị; cần ADMIN |
| `/admin/rooms` | Quản lý phòng vật lý, hạng phòng, giá cơ bản và bộ ảnh theo hạng phòng |
| `/admin/members` | Tra cứu khách hàng, mở hồ sơ và xem chính sách thành viên |
| `/admin/settings` | Xem quy tắc lưu trú, tạo tài khoản nhân viên, khóa/mở khóa và xem nhật ký |
| `/ui-kit` | Tham chiếu component cho lập trình viên, không nằm trong menu sản phẩm |
| Route khác | Trang 404 |

Mặc định các màn hình gọi API thật. `VITE_USE_FIXTURES=true` bật dữ liệu mẫu cho lịch và tra cứu Staff khi phát triển. Khi nghiệm thu, dùng cấu hình mặc định. Frontend điều hướng theo vai trò. Backend xác minh JWT, vai trò và quyền truy cập từng booking. Xem [hợp đồng API](../docs/api-contract.md) và [hướng dẫn tích hợp Sprint 3–4](../docs/sprint34-integration.md).

Membership `/account` dùng `membershipApi.ts` qua HTTP client chung, giữ AuthProvider hiện có và abort request khi chuyển tài khoản/trang. Component `MembershipPanel` được gắn key theo user id; không lưu tier hoặc điểm tự tính trong session. Contract và các bước nghiệm thu M1-06/M1-07: [bàn giao của Long](../docs/sprint34-long-handover.md). Mở toàn bộ DB/API/FE bằng Compose theo README gốc.

Đổi điểm `/account` dùng `VoucherWallet`/`voucherApi`: gói 50/100/200 điểm tương ứng 400.000/1.000.000/2.200.000 VND. `VoucherInput` tại bước giữ chỗ gọi API áp/gỡ mã, lấy tổng cuối từ server rồi Payment mới chạy. [Contract mã và migration V3](../docs/loyalty-vouchers.md). Cập nhật backend trước để có các endpoint mới.

## Cấu trúc và người tiếp tục

```text
src/
  App.tsx                    Khai báo route, bọc AuthProvider
  styles.css                 Design tokens + style chung/responsive
  shared/
    api/client.ts            HTTP, Bearer token, ApiError, details, AbortSignal
    auth/session.ts          Lưu token trong sessionStorage của tab
    layout/AppLayout.tsx     Guest navbar/footer, Staff sidebar/header,
                             AccountMenu, tìm công cụ, RouteEffects
    ui/index.tsx             Button, LinkButton, Badge, Card, Field,
                             Alert, PageHeader, EmptyState, LoadingState
    ui/Icon.tsx              Bộ icon SVG dùng chung
    ui/ExamplePages.tsx      UI kit, trang 404
    ui/primitives.tsx        Select, Tabs, Skeleton, PriceDisplay, DataTable,
                             Pagination
    ui/Feedback.tsx          Dialog, ConfirmDialog, ToastProvider/useToast
    api/health.ts            Hook health thật, AbortController và retry
  features/
    auth/                    Thông Đạt: form, provider, guard, account
    dashboard/               Thông Đạt: tổng quan
    rooms/                   Sang: danh mục loại phòng
    booking/                 Binh: tìm và đặt phòng
    staff/                   Thông Đạt: màn hình vận hành/quản trị
```

Đình Đạt tích hợp quote/payment với `booking`, bổ sung `features/payment` khi bắt đầu phần giao diện đó. Bảo Long duy trì hợp đồng Auth/loyalty và nền dùng chung. Cấu trúc này không thay đổi phân công trong kế hoạch gốc.

## Thêm một module

1. Chốt DTO/endpoint với backend trong `docs/api-contract.md`. Giữ tên camelCase, trạng thái booking và role khớp schema; không tự đặt tên object khác.
2. Tạo `types.ts`, `api.ts`, `XxxPage.tsx` trong `features/<module>`. Đặt HTTP call trong `api.ts`; dùng `apiRequest`, không `fetch` rải rác.
3. Bọc trang bằng `PageHeader` và `Card`. Dùng component trong `shared/ui`; tham khảo `/ui-kit`. Màu, border, radius lấy từ tokens trong `styles.css`.
4. Dữ liệu có đủ loading / error + retry / empty / success. Hủy GET khi unmount bằng `AbortController`. Không hiển thị dữ liệu giả khi API lỗi. Disable submit khi đang gửi để tránh thao tác lặp.
5. Thêm route vào `App.tsx`, thêm menu nếu cần trong `AppLayout.tsx`. Route riêng tư nằm dưới `RequireAuth`; có thể dùng `roles={['ADMIN']}`. Guest xem phòng/tìm phòng/quote được; tạo hold và thanh toán yêu cầu CUSTOMER theo quyền backend.
6. Chạy `npm run lint`, `npm test`, `npm run build`; kiểm tra desktop/mobile và quyền truy cập trước khi tự commit.

Ví dụ GET (thay `<endpoint-da-chot>` bằng endpoint thật, không đưa đường dẫn mẫu vào sản phẩm):

```ts
import { apiRequest } from '../../shared/api/client'
import type { RoomType } from './types'

export function getRoomTypes(signal?: AbortSignal) {
  return apiRequest<RoomType[]>('/api/v1/<endpoint-da-chot>', { signal, auth: false })
}
```

API công khai dùng `auth: false`; API riêng tư tự nhận token từ phiên. `ApiError` có `status`, `code`, `details`; map `details` vào `Field.error`, hiện lỗi chung bằng `Alert`. Tiền VND, lịch theo `Asia/Ho_Chi_Minh`; giữ offset khi gửi API. Availability, quote, discount và quyền quyết định cuối cùng đều ở backend.

## Phiên đăng nhập

- Giữ token và thời điểm hết hạn trong `sessionStorage`, không lưu mật khẩu. Phiên chỉ tồn tại trong tab hiện tại; chưa có refresh token.
- Tải lại trang gọi `/api/v1/auth/me` để lấy user/role hiện tại; không tin role từ storage hoặc tự giải mã JWT để cấp quyền.
- Hết hạn hoặc API trả 401 với token hiện tại: xóa phiên và yêu cầu đăng nhập lại. Mất mạng khi khôi phục phiên: giữ token và cung cấp nút thử lại.
- Logout xóa phiên ở client. Backend hiện chưa có thu hồi token theo thiết bị; xem `docs/auth.md`.

## Checklist kiểm tra

- `npm run build` không lỗi TypeScript.
- Guest vào `/account` hoặc `/staff` được chuyển về login; đăng nhập xong quay về route đã yêu cầu.
- Đăng nhập sai, email trùng, xác nhận mật khẩu sai: có lỗi, không mất dữ liệu form.
- Đăng ký thành công: role CUSTOMER, đến trang tài khoản; tải lại vẫn lấy đúng `/auth/me`.
- CUSTOMER không thấy menu quản lý và không mở được `/staff`/`/admin`; STAFF mở được `/staff` nhưng không `/admin`; ADMIN mở được cả hai.
- Logout / phiên hết hạn / token sai: không còn xem tài khoản riêng tư.
- Mất backend: thông báo kết nối rõ ràng, không giả báo đăng nhập thành công.
- Mobile 390px: menu mở/đóng được, form và trang không tràn ngang.

## Design system và component nghiệp vụ

- Tokens navy, off-white, champagne ở `styles.css`; không định nghĩa lại màu/spacing theo từng module. Tiêu đề trải nghiệm dùng Noto Serif có đủ ký tự tiếng Việt (cả chữ nghiêng), controls/workspace dùng Segoe UI/system. Font WOFF2 nằm trong `src/assets/fonts`, khai báo trong `src/fonts.css`; không tải font hoặc ảnh từ bên thứ ba khi mở web. Giữ các subset Vietnamese/Latin Extended/Latin và giấy phép OFL đi kèm khi đổi font.
- `Dialog` dùng HTML dialog, focus trong modal, Escape, backdrop, trả focus về nút mở và khóa cuộn. `ConfirmDialog` dùng lại Dialog. Toast tự tắt sau 5 giây, có nút đóng và cleanup timer.
- `Field type="date"` là date picker gốc của trình duyệt. `StaySearchForm` kiểm tra ngày Việt Nam, ngày đi > ngày đến, điều chỉnh ngày đi khi đến thay đổi, người lớn/trẻ em, giữ tiêu chí trong URL. Sức chứa/chính sách trẻ em phải lấy từ API; giới hạn chọn hiện tại chỉ là giới hạn UI (1–10 người lớn, 0–10 trẻ em).
- Trang tìm phòng dùng `RoomPhoto` để hiển thị ảnh bìa. Trang chi tiết dùng `ImageGallery` với ảnh trả về từ API. Cả hai component nằm trong `features/rooms/RoomCard.tsx`.
- `features/booking/BookingComponents.tsx`: BookingCard, BookingStatusBadge, BookingPriceSummary, HoldCountdown. Tất cả giá nhận từ API, `discountRate` theo tỷ lệ thập phân V1 (0.1 = 10%); không tự tính `payableAmount`.
- Trong luồng đặt phòng, `BookingPage` tính thời gian còn lại từ `holdExpiresAt`, khóa nút thanh toán khi hết giờ và tải lại trạng thái từ backend. Thành phần `HoldCountdown` minh họa cách hiển thị bộ đếm tại `/ui-kit`.
- Ví dụ room, booking, báo giá và bộ đếm chỉ có ở `/ui-kit`, có nhãn minh họa rõ; không xuất hiện như dữ liệu thật trên portal.
- Chưa thêm dark mode hoặc chart library vì chưa có dữ liệu/nhu cầu triển khai tương ứng. Icon SVG dùng một kiểu nét thống nhất.

## Kiểm tra tự động

Yêu cầu Node 22.13+ (khuyến nghị bản Node 22 LTS mới nhất; cùng dòng với CI).

```powershell
npm ci
npm run lint
npm test
npm run build
```

ESLint kiểm tra TypeScript và unused imports. Test dùng Node test runner, không thêm runtime dependency: ngày Việt Nam, lịch lỗi, rollover, khoảng đêm, URL nhập tay, guest bounds, round-trip tiêu chí, deadline có offset và hold hết hạn sau khi tab nghỉ. Node 22 cũ có thể in cảnh báo experimental type stripping; test vẫn chạy. CI frontend chạy cả build, lint và test.

Nhật ký audit, file thay đổi, kiểm tra trình duyệt và những API còn thiếu: [docs/frontend-redesign.md](../docs/frontend-redesign.md).
